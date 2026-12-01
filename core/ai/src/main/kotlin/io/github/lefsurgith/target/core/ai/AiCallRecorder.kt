package io.github.lefsurgith.target.core.ai

import io.github.lefsurgith.target.core.model.ai.AiProviderId
import io.github.lefsurgith.target.core.model.ai.LlmTask

/** One finished provider call, for the cost and usage journal (spec 9.2). No prompt, no answer. */
data class AiCallRecord(
    val task: LlmTask,
    val provider: AiProviderId,
    val model: String,
    val usage: TokenUsage,
    val costUsd: Double?,
    val durationMs: Long,
    val errorKind: String?,
    val campaignId: Long?,
)

fun interface AiCallRecorder {
    suspend fun record(call: AiCallRecord)
}
