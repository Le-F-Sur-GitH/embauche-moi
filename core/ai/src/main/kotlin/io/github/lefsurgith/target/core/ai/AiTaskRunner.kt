package io.github.lefsurgith.target.core.ai

import io.github.lefsurgith.target.core.ai.prompt.RenderedPrompt
import io.github.lefsurgith.target.core.datastore.AiSettingsRepository
import io.github.lefsurgith.target.core.model.ai.LlmTask
import io.github.lefsurgith.target.core.model.ai.ModelRef
import javax.inject.Inject
import kotlin.math.min
import kotlinx.coroutines.delay

/** Result of a structured AI task. */
sealed interface AiOutcome<out T> {
    data class Success<T>(val value: T, val model: ModelRef) : AiOutcome<T>

    data class Failure(val reason: AiFailure) : AiOutcome<Nothing>
}

sealed interface AiFailure {
    data class NotConfigured(val message: String) : AiFailure

    data class Provider(val model: ModelRef, val error: LlmError) : AiFailure

    /** The answer was not valid JSON or broke a rule, twice in a row. */
    data class InvalidOutput(val model: ModelRef, val detail: String) : AiFailure
}

/** Thrown by output decoders when the answer is unusable; the message is sent back to the model. */
class InvalidAiOutput(message: String) : Exception(message)

/**
 * Runs one AI task with the model assigned in Settings:
 * - transient errors (429, 5xx, network): exponential backoff, [MAX_ATTEMPTS] tries;
 * - still failing, or refused: switches to the fallback model if one is configured;
 * - invalid JSON: one corrective retry, then rejection. Never "fixes" an answer itself.
 * Every call is journaled through [recorder].
 */
class AiTaskRunner @Inject constructor(
    private val settings: AiSettingsRepository,
    private val providers: LlmProviderFactory,
    private val recorder: AiCallRecorder,
) {
    internal var sleep: suspend (Long) -> Unit = { delay(it) }

    suspend fun <T> run(
        task: LlmTask,
        prompt: RenderedPrompt,
        campaignId: Long? = null,
        decode: (String) -> T,
    ): AiOutcome<T> {
        val assignment = settings.assignment(task)
            ?: return AiOutcome.Failure(AiFailure.NotConfigured("Aucun modèle n'est choisi pour « ${task.label} »."))
        val targets = listOfNotNull(ModelRef(assignment.provider, assignment.model), assignment.fallback)

        var lastFailure: AiFailure? = null
        for (target in targets) {
            val provider = try {
                providers.create(target.provider)
            } catch (e: ProviderNotConfigured) {
                lastFailure = AiFailure.NotConfigured(e.message.orEmpty())
                continue
            }
            var outcome = runOnModel(task, target, provider, prompt, campaignId, decode)
            // A retired model (404): switch to the provider's newest suitable one, save it, try again.
            val gone = (outcome as? AiOutcome.Failure)?.reason.let {
                it is AiFailure.Provider && (it.error as? LlmError.InvalidRequest)?.status == 404
            }
            if (gone) {
                val replacement = provider.listModels().getOrNull()
                    ?.let { ModelChooser.replacement(target.provider, it, task) }
                    ?.takeIf { it != target.model }
                if (replacement != null) {
                    if (target.model == assignment.model) {
                        settings.setAssignment(assignment.copy(model = replacement))
                    }
                    outcome = runOnModel(task, target.copy(model = replacement), provider, prompt, campaignId, decode)
                }
            }
            when (outcome) {
                is AiOutcome.Success -> return outcome

                is AiOutcome.Failure -> {
                    lastFailure = outcome.reason
                    if (!outcome.reason.allowsFallback()) return outcome
                }
            }
        }
        return AiOutcome.Failure(checkNotNull(lastFailure))
    }

    private suspend fun <T> runOnModel(
        task: LlmTask,
        target: ModelRef,
        provider: LlmProvider,
        prompt: RenderedPrompt,
        campaignId: Long?,
        decode: (String) -> T,
    ): AiOutcome<T> {
        var request = prompt.toRequest(target.model)
        var correctionSent = false
        var attempt = 0
        while (true) {
            attempt++
            val result = provider.complete(request)
            record(task, target, result, campaignId)
            when (result) {
                is LlmResult.Failure -> {
                    val error = result.error
                    if (!error.retryable || attempt >= MAX_ATTEMPTS) {
                        return AiOutcome.Failure(AiFailure.Provider(target, error))
                    }
                    sleep(backoff(attempt, error))
                }

                is LlmResult.Success -> {
                    val decoded = runCatching { decode(stripCodeFence(result.text)) }
                    decoded.getOrNull()?.let { return AiOutcome.Success(it, target) }
                    val detail = decoded.exceptionOrNull()?.message ?: "réponse inexploitable"
                    if (correctionSent) return AiOutcome.Failure(AiFailure.InvalidOutput(target, detail))
                    correctionSent = true
                    request = request.copy(
                        user = request.user + "\n\n" + CORRECTION.replace("{{error}}", detail.take(500)),
                    )
                }
            }
        }
    }

    private suspend fun record(task: LlmTask, target: ModelRef, result: LlmResult, campaignId: Long?) {
        val (usage, duration, errorKind) = when (result) {
            is LlmResult.Success -> Triple(result.usage, result.durationMs, null)
            is LlmResult.Failure -> Triple(result.usage ?: TokenUsage(0, 0), result.durationMs, result.error.kind)
        }
        recorder.record(
            AiCallRecord(
                task = task,
                provider = target.provider,
                model = target.model,
                usage = usage,
                costUsd = ModelPricing.find(target.provider, target.model)?.cost(usage),
                durationMs = duration,
                errorKind = errorKind,
                campaignId = campaignId,
            ),
        )
    }

    private fun AiFailure.allowsFallback(): Boolean = when (this) {
        is AiFailure.NotConfigured -> true
        is AiFailure.Provider -> error.retryable || error == LlmError.Refused
        is AiFailure.InvalidOutput -> false
    }

    private fun backoff(attempt: Int, error: LlmError): Long {
        val hinted = (error as? LlmError.RateLimited)?.retryAfterMs
        val exponential = BASE_BACKOFF_MS shl (attempt - 1)
        return min(hinted ?: exponential, MAX_BACKOFF_MS)
    }

    companion object {
        const val MAX_ATTEMPTS = 3
        private const val BASE_BACKOFF_MS = 2_000L
        private const val MAX_BACKOFF_MS = 60_000L

        private const val CORRECTION =
            "Ta réponse précédente était invalide : {{error}}. Renvoie uniquement l'objet JSON demandé, " +
                "conforme au schéma, sans texte autour."

        /** Some models wrap JSON in a Markdown code fence despite instructions. */
        internal fun stripCodeFence(text: String): String {
            val trimmed = text.trim()
            if (!trimmed.startsWith("```")) return trimmed
            return trimmed.removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        }
    }
}
