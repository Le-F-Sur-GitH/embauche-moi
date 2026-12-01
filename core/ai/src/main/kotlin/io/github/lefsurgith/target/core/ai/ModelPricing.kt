package io.github.lefsurgith.target.core.ai

import io.github.lefsurgith.target.core.model.ai.AiProviderId

/** USD per million tokens. */
data class Price(val inputPerMillion: Double, val outputPerMillion: Double) {
    fun cost(usage: TokenUsage): Double =
        usage.inputTokens * inputPerMillion / 1_000_000 + usage.outputTokens * outputPerMillion / 1_000_000
}

/**
 * Known public prices. Only Anthropic list prices (as of 2026-11) are bundled; other providers
 * change prices and model names often, so their cost is reported as unknown rather than guessed.
 * See DECISIONS.md (D-015).
 */
object ModelPricing {
    private val anthropic = mapOf(
        "claude-fable-5-2" to Price(8.0, 40.0),
        "claude-fable-5-1" to Price(10.0, 50.0),
        "claude-fable-5" to Price(10.0, 50.0),
        "claude-opus-5-5" to Price(4.0, 20.0),
        "claude-opus-5" to Price(5.0, 25.0),
        "claude-opus-4-8" to Price(5.0, 25.0),
        "claude-opus-4-7" to Price(5.0, 25.0),
        "claude-opus-4-6" to Price(5.0, 25.0),
        "claude-sonnet-5-5" to Price(2.0, 10.0),
        "claude-sonnet-5" to Price(2.0, 10.0),
        "claude-sonnet-4-6" to Price(3.0, 15.0),
        "claude-haiku-5-5" to Price(0.10, 0.50),
        "claude-haiku-4-5" to Price(1.0, 5.0),
    )

    /** Model identifiers with a bundled price. */
    fun pricedModels(provider: AiProviderId): Set<String> =
        if (provider == AiProviderId.ANTHROPIC) anthropic.keys else emptySet()

    fun find(provider: AiProviderId, model: String): Price? = when (provider) {
        AiProviderId.ANTHROPIC -> anthropic[model.trim()]

        // Local model: no per-token cost.
        AiProviderId.OLLAMA -> Price(0.0, 0.0)

        else -> null
    }
}
