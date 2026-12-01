package io.github.lefsurgith.target.core.ai.score

import io.github.lefsurgith.target.core.ai.AiOutcome
import io.github.lefsurgith.target.core.ai.AiTaskRunner
import io.github.lefsurgith.target.core.ai.CostEstimate
import io.github.lefsurgith.target.core.ai.Effort
import io.github.lefsurgith.target.core.ai.InvalidAiOutput
import io.github.lefsurgith.target.core.ai.LlmProviderFactory
import io.github.lefsurgith.target.core.ai.ProviderNotConfigured
import io.github.lefsurgith.target.core.ai.prompt.PromptId
import io.github.lefsurgith.target.core.ai.prompt.PromptRepository
import io.github.lefsurgith.target.core.ai.prompt.RenderedPrompt
import io.github.lefsurgith.target.core.datastore.AiSettingsRepository
import io.github.lefsurgith.target.core.model.ai.LlmTask
import io.github.lefsurgith.target.core.model.company.ScoreVerdict
import io.github.lefsurgith.target.core.model.company.SourcedReason
import javax.inject.Inject
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** A source the model may cite: one excerpt of the validated site or the register record. */
data class ScoringSource(val url: String, val label: String, val text: String)

/** Everything the scorer sees about one company. */
data class ScoringInput(
    val siren: String,
    val candidate: String,
    val company: String,
    val weights: String,
    val sources: List<ScoringSource>,
)

data class ScoreResult(
    val score: Int,
    val verdict: ScoreVerdict,
    val reasons: List<SourcedReason>,
    val redFlags: List<String>,
    val targetService: String,
)

data class ReviewResult(val agrees: Boolean, val issues: List<String>)

/**
 * Scores a company ([LlmTask.SCORING]) then has the score checked ([LlmTask.SCORING_REVIEW],
 * steps 5 and 6). Every reason must cite one of the provided source URLs.
 */
class ScoringService @Inject constructor(
    private val runner: AiTaskRunner,
    private val prompts: PromptRepository,
    private val settings: AiSettingsRepository,
    private val providers: LlmProviderFactory,
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun score(input: ScoringInput, campaignId: Long): AiOutcome<ScoreResult> =
        runner.run(LlmTask.SCORING, scorePrompt(input), campaignId) { decodeScore(it, input) }

    suspend fun review(input: ScoringInput, proposal: ScoreResult, campaignId: Long): AiOutcome<ReviewResult> {
        val proposalText = json.encodeToString(
            ScoreDto.serializer(),
            ScoreDto(
                siren = input.siren,
                score = proposal.score,
                verdict = proposal.verdict.name,
                reasons = proposal.reasons.map { ReasonDto(it.text, it.sourceUrl) },
                redFlags = proposal.redFlags,
                targetService = proposal.targetService,
            ),
        )
        val prompt = prompts.render(
            id = REVIEW_PROMPT,
            variables = mapOf(
                "candidate" to input.candidate,
                "company" to input.company,
                "sources" to sourcesText(input.sources),
                "proposal" to proposalText,
            ),
            maxOutputTokens = 1_000,
            effort = Effort.MEDIUM,
            deterministic = true,
        )
        return runner.run(LlmTask.SCORING_REVIEW, prompt, campaignId) { answer ->
            val dto = try {
                json.decodeFromString(ReviewDto.serializer(), answer)
            } catch (e: SerializationException) {
                throw InvalidAiOutput("JSON invalide (${e.message?.take(120)})")
            } catch (e: IllegalArgumentException) {
                throw InvalidAiOutput("JSON invalide (${e.message?.take(120)})")
            }
            ReviewResult(dto.agrees, dto.issues.map(String::trim).filter(String::isNotEmpty).take(MAX_ITEMS))
        }
    }

    /** Both tasks must have a model: the cross-check is not optional. */
    suspend fun missingConfiguration(): String? {
        val scoring =
            settings.assignment(LlmTask.SCORING) ?: return "Choisissez un modèle pour « ${LlmTask.SCORING.label} »."
        settings.assignment(LlmTask.SCORING_REVIEW)
            ?: return "Choisissez un modèle pour « ${LlmTask.SCORING_REVIEW.label} »."
        return try {
            providers.create(scoring.provider)
            null
        } catch (e: ProviderNotConfigured) {
            e.message
        }
    }

    /** Rough cost of scoring then reviewing one company like [sample]. */
    suspend fun estimateCostPerCompany(sample: ScoringInput): CostEstimate? {
        val scoring = settings.assignment(LlmTask.SCORING) ?: return null
        val review = settings.assignment(LlmTask.SCORING_REVIEW) ?: return null
        val a =
            runCatching {
                providers.create(scoring.provider).estimateCost(scorePrompt(sample).toRequest(scoring.model))
            }
                .getOrNull() ?: return null
        val b =
            runCatching { providers.create(review.provider).estimateCost(scorePrompt(sample).toRequest(review.model)) }
                .getOrNull() ?: return null
        return CostEstimate(
            inputTokens = a.inputTokens + b.inputTokens,
            maxOutputTokens = a.maxOutputTokens + b.maxOutputTokens,
            minUsd = if (a.minUsd != null && b.minUsd != null) a.minUsd + b.minUsd else null,
            maxUsd = if (a.maxUsd != null && b.maxUsd != null) a.maxUsd + b.maxUsd else null,
        )
    }

    private fun scorePrompt(input: ScoringInput): RenderedPrompt = prompts.render(
        id = SCORE_PROMPT,
        variables = mapOf(
            "candidate" to input.candidate,
            "company" to input.company,
            "weights" to input.weights,
            "sources" to sourcesText(input.sources),
            "siren" to input.siren,
        ),
        maxOutputTokens = 1_500,
        effort = Effort.MEDIUM,
        deterministic = true,
    )

    internal fun decodeScore(answer: String, input: ScoringInput): ScoreResult {
        val dto = try {
            json.decodeFromString(ScoreDto.serializer(), answer)
        } catch (e: SerializationException) {
            throw InvalidAiOutput("JSON invalide (${e.message?.take(120)})")
        } catch (e: IllegalArgumentException) {
            throw InvalidAiOutput("JSON invalide (${e.message?.take(120)})")
        }
        if (dto.siren.filter(Char::isDigit) != input.siren) throw InvalidAiOutput("SIREN différent de celui fourni")
        if (dto.score !in 0..100) throw InvalidAiOutput("note hors de 0 à 100")
        val verdict = runCatching { ScoreVerdict.valueOf(dto.verdict) }.getOrNull()
            ?: throw InvalidAiOutput("verdict inconnu ${dto.verdict}")
        // Models copy URLs with small differences (trailing slash, www, http/https): matched to the
        // provided source. A reason citing no provided source is dropped; with none left, the answer fails.
        val allowed = input.sources.associateBy({ urlKey(it.url) }, { it.url })
        val given = dto.reasons.map {
            SourcedReason(it.text.trim(), it.sourceUrl.trim())
        }.filter { it.text.isNotEmpty() }
        val reasons = given.mapNotNull { r -> allowed[urlKey(r.sourceUrl)]?.let { r.copy(sourceUrl = it) } }
        if (given.isEmpty()) throw InvalidAiOutput("aucune raison donnée")
        if (reasons.isEmpty()) {
            throw InvalidAiOutput("raisons sans source fournie : ${given.joinToString { it.sourceUrl }.take(200)}")
        }
        if (reasons.size > MAX_ITEMS) throw InvalidAiOutput("plus de $MAX_ITEMS raisons")
        return ScoreResult(
            score = dto.score,
            verdict = verdict,
            reasons = reasons,
            redFlags = dto.redFlags.map(String::trim).filter(String::isNotEmpty).take(MAX_ITEMS),
            targetService = dto.targetService.trim().ifEmpty { "Ressources humaines" },
        )
    }

    private fun urlKey(url: String): String = url.trim().lowercase()
        .removePrefix("https://").removePrefix("http://").removePrefix("www.").trimEnd('/')

    private fun sourcesText(sources: List<ScoringSource>): String {
        val budget = MAX_SOURCES_CHARS / maxOf(sources.size, 1)
        return sources.joinToString("\n\n") { s -> "[${s.label}] ${s.url}\n${s.text.take(budget)}" }
    }

    @Serializable
    private data class ScoreDto(
        val siren: String,
        val score: Int,
        val verdict: String,
        val reasons: List<ReasonDto> = emptyList(),
        @SerialName("red_flags") val redFlags: List<String> = emptyList(),
        @SerialName("target_service") val targetService: String = "",
    )

    @Serializable
    private data class ReasonDto(val text: String, @SerialName("source_url") val sourceUrl: String)

    @Serializable
    private data class ReviewDto(val agrees: Boolean, val issues: List<String> = emptyList())

    companion object {
        val SCORE_PROMPT = PromptId("score_company", 4)
        val REVIEW_PROMPT = PromptId("score_review", 3)
        const val MAX_ITEMS = 5

        /** Total text of the sources sent per company (about 4,000 tokens). */
        const val MAX_SOURCES_CHARS = 14_000
    }
}
