package io.github.lefsurgith.target.core.ai

import io.github.lefsurgith.target.core.model.ai.AiProviderId
import kotlinx.serialization.json.JsonObject

/** Single entry point for every AI provider. */
interface LlmProvider {
    val id: String

    suspend fun complete(request: LlmRequest): LlmResult

    suspend fun estimateCost(request: LlmRequest): CostEstimate

    /** Lists the models the key gives access to. Doubles as the connection test of Settings. */
    suspend fun listModels(): Result<List<String>>
}

/** How hard the model should think. Mapped to effort or temperature depending on the provider. */
enum class Effort { LOW, MEDIUM, HIGH }

/**
 * @property jsonSchema when set, the answer must be a single JSON object matching it.
 *   Schemas must be strict-compatible: every property listed in `required`, `additionalProperties: false`.
 * @property deterministic controls and extraction: lowest randomness the provider allows.
 */
data class LlmRequest(
    val model: String,
    val system: String,
    val user: String,
    val jsonSchema: JsonObject? = null,
    val maxOutputTokens: Int = 8_000,
    val effort: Effort = Effort.MEDIUM,
    val deterministic: Boolean = false,
)

data class TokenUsage(val inputTokens: Long, val outputTokens: Long)

sealed interface LlmResult {
    data class Success(val text: String, val usage: TokenUsage, val durationMs: Long) : LlmResult

    data class Failure(val error: LlmError, val durationMs: Long, val usage: TokenUsage? = null) : LlmResult
}

/** Provider-neutral error categories. Messages from providers are kept out of logs. */
sealed class LlmError(val kind: String, val retryable: Boolean) {
    data object Unauthorized : LlmError("UNAUTHORIZED", retryable = false)

    data class RateLimited(val retryAfterMs: Long?) : LlmError("RATE_LIMITED", retryable = true)

    /**
     * No credit left, or billing not enabled on the account: waiting does not help, so it is not
     * retried and the user is told what to check.
     */
    data object QuotaExhausted : LlmError("QUOTA_EXHAUSTED", retryable = false)

    data class ServerError(val status: Int) : LlmError("SERVER_ERROR", retryable = true)

    data class Network(val detail: String?) : LlmError("NETWORK", retryable = true)

    data class InvalidRequest(val status: Int, val detail: String?) : LlmError("INVALID_REQUEST", retryable = false)

    /** The model declined (safety). Another provider may answer. */
    data object Refused : LlmError("REFUSED", retryable = false)

    /** Output hit the token limit: a cut JSON is never usable. */
    data object Truncated : LlmError("TRUNCATED", retryable = false)

    data object EmptyResponse : LlmError("EMPTY_RESPONSE", retryable = true)
}

/**
 * Rough pre-call estimate: input tokens are approximated from the text length,
 * output is bounded by [LlmRequest.maxOutputTokens]. [maxUsd] is `null` when the price is unknown.
 */
data class CostEstimate(val inputTokens: Long, val maxOutputTokens: Long, val minUsd: Double?, val maxUsd: Double?)

internal fun LlmRequest.estimatedInputTokens(): Long {
    val chars = system.length + user.length + (jsonSchema?.toString()?.length ?: 0)
    // ~3.5 characters per token for French text; rounded up to stay conservative.
    return (chars / 3.5).toLong() + 1
}

internal fun estimate(provider: AiProviderId, request: LlmRequest): CostEstimate {
    val input = request.estimatedInputTokens()
    val output = request.maxOutputTokens.toLong()
    val price = ModelPricing.find(provider, request.model)
    return CostEstimate(
        inputTokens = input,
        maxOutputTokens = output,
        minUsd = price?.cost(TokenUsage(input, 0)),
        maxUsd = price?.cost(TokenUsage(input, output)),
    )
}
