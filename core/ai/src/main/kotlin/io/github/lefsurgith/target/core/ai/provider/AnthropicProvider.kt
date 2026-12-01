package io.github.lefsurgith.target.core.ai.provider

import com.anthropic.client.AnthropicClient
import com.anthropic.client.okhttp.AnthropicOkHttpClient
import com.anthropic.core.JsonValue
import com.anthropic.errors.AnthropicIoException
import com.anthropic.errors.AnthropicServiceException
import com.anthropic.errors.PermissionDeniedException
import com.anthropic.errors.RateLimitException
import com.anthropic.errors.UnauthorizedException
import com.anthropic.models.messages.JsonOutputFormat
import com.anthropic.models.messages.MessageCreateParams
import com.anthropic.models.messages.OutputConfig
import com.anthropic.models.messages.StopReason
import io.github.lefsurgith.target.core.ai.CostEstimate
import io.github.lefsurgith.target.core.ai.Effort
import io.github.lefsurgith.target.core.ai.LlmError
import io.github.lefsurgith.target.core.ai.LlmProvider
import io.github.lefsurgith.target.core.ai.LlmRequest
import io.github.lefsurgith.target.core.ai.LlmResult
import io.github.lefsurgith.target.core.ai.TokenUsage
import io.github.lefsurgith.target.core.ai.estimate
import io.github.lefsurgith.target.core.model.ai.AiProviderId
import java.time.Duration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull

/**
 * Anthropic models through the official Java SDK (DECISIONS.md D-013).
 *
 * - Structured output: `output_config.format` with the request JSON schema.
 * - Depth: `output_config.effort`. No temperature: recent Anthropic models reject sampling parameters.
 * - Retries are disabled in the SDK: the task runner owns retry, backoff and fallback.
 */
class AnthropicProvider(
    apiKey: String,
    baseUrl: String? = null,
    private val clock: () -> Long = System::currentTimeMillis,
) : LlmProvider {

    override val id: String = AiProviderId.ANTHROPIC.name

    private val client: AnthropicClient by lazy {
        AnthropicOkHttpClient.builder()
            .apiKey(apiKey)
            .apply { if (baseUrl != null) baseUrl(baseUrl) }
            .maxRetries(0)
            .timeout(Duration.ofSeconds(TIMEOUT_SECONDS))
            .build()
    }

    override suspend fun complete(request: LlmRequest): LlmResult = withContext(Dispatchers.IO) {
        val start = clock()
        try {
            val message = client.messages().create(request.toParams())
            val duration = clock() - start
            val usage = TokenUsage(message.usage().inputTokens(), message.usage().outputTokens())
            when (message.stopReason().orElse(null)) {
                StopReason.REFUSAL -> LlmResult.Failure(LlmError.Refused, duration, usage)

                StopReason.MAX_TOKENS, StopReason.MODEL_CONTEXT_WINDOW_EXCEEDED ->
                    LlmResult.Failure(LlmError.Truncated, duration, usage)

                else -> {
                    val text = message.content().mapNotNull { it.text().orElse(null)?.text() }.joinToString("")
                    if (text.isBlank()) {
                        LlmResult.Failure(LlmError.EmptyResponse, duration, usage)
                    } else {
                        LlmResult.Success(text, usage, duration)
                    }
                }
            }
        } catch (e: AnthropicServiceException) {
            LlmResult.Failure(e.toLlmError(), clock() - start)
        } catch (e: AnthropicIoException) {
            LlmResult.Failure(LlmError.Network(e.javaClass.simpleName), clock() - start)
        }
    }

    override suspend fun estimateCost(request: LlmRequest): CostEstimate = estimate(AiProviderId.ANTHROPIC, request)

    override suspend fun listModels(): Result<List<String>> = withContext(Dispatchers.IO) {
        runCatching { client.models().list().data().map { it.id() }.sorted() }
    }

    private fun LlmRequest.toParams(): MessageCreateParams {
        val output = OutputConfig.builder().effort(
            when (if (deterministic) Effort.LOW else effort) {
                Effort.LOW -> OutputConfig.Effort.LOW
                Effort.MEDIUM -> OutputConfig.Effort.MEDIUM
                Effort.HIGH -> OutputConfig.Effort.HIGH
            },
        )
        jsonSchema?.let { schema ->
            output.format(
                JsonOutputFormat.builder()
                    .schema(
                        JsonOutputFormat.Schema.builder()
                            .additionalProperties(schema.mapValues { (_, v) -> JsonValue.from(v.toPlain()) })
                            .build(),
                    )
                    .build(),
            )
        }
        return MessageCreateParams.builder()
            .model(model)
            .maxTokens(maxOutputTokens.toLong())
            .system(system)
            .addUserMessage(user)
            .outputConfig(output.build())
            .apply {
                if (model in SERVER_FALLBACK_MODELS) {
                    // Server-side refusal fallback: Anthropic reroutes a refused request by category.
                    putAdditionalHeader("anthropic-beta", "server-side-fallback-2026-07-01")
                    putAdditionalBodyProperty("fallbacks", JsonValue.from("default"))
                }
            }
            .build()
    }

    private fun AnthropicServiceException.toLlmError(): LlmError = when (this) {
        is UnauthorizedException, is PermissionDeniedException -> LlmError.Unauthorized

        is RateLimitException -> LlmError.RateLimited(
            headers().values("retry-after").firstOrNull()?.toDoubleOrNull()?.let { (it * 1000).toLong() },
        )

        else -> when (val status = statusCode()) {
            // 529 = overloaded.
            in 500..599 -> LlmError.ServerError(status)

            408, 409 -> LlmError.ServerError(status)

            else -> LlmError.InvalidRequest(status, apiMessage().orElse(null))
        }
    }

    internal companion object {
        const val TIMEOUT_SECONDS = 180L

        /** Models that accept the `fallbacks: "default"` server-side refusal fallback. */
        val SERVER_FALLBACK_MODELS = setOf(
            "claude-fable-5-2",
            "claude-fable-5-1",
            "claude-opus-5-5",
            "claude-opus-5",
            "claude-sonnet-5-5",
        )
    }
}

/** kotlinx JSON -> plain Kotlin values that the SDK's Jackson layer accepts. */
internal fun JsonElement.toPlain(): Any? = when (this) {
    is JsonNull -> null

    is JsonObject -> mapValues { (_, v) -> v.toPlain() }

    is JsonArray -> map { it.toPlain() }

    is JsonPrimitive -> when {
        isString -> content
        booleanOrNull != null -> booleanOrNull
        longOrNull != null -> longOrNull
        else -> doubleOrNull
    }
}
