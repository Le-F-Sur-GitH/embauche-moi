package io.github.lefsurgith.target.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import io.github.lefsurgith.target.core.model.ai.AiProviderId
import io.github.lefsurgith.target.core.model.ai.LlmTask

/** One AI call: tokens, cost, duration (spec 9.2). Never stores prompts or answers (personal data). */
@Entity(
    tableName = "ai_call_log",
    indices = [Index("created_at"), Index("campaign_id")],
)
data class AiCallLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val task: LlmTask,
    val provider: AiProviderId,
    val model: String,
    @ColumnInfo(name = "input_tokens") val inputTokens: Long,
    @ColumnInfo(name = "output_tokens") val outputTokens: Long,
    /** `null` when the price of the model is unknown. */
    @ColumnInfo(name = "cost_usd") val costUsd: Double?,
    @ColumnInfo(name = "duration_ms") val durationMs: Long,
    val success: Boolean,
    /** Error category only (e.g. RATE_LIMITED), never the provider message. */
    @ColumnInfo(name = "error_kind") val errorKind: String?,
    @ColumnInfo(name = "campaign_id") val campaignId: Long?,
    @ColumnInfo(name = "created_at") val createdAt: Long,
)
