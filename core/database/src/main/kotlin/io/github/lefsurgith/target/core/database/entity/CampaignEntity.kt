package io.github.lefsurgith.target.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import io.github.lefsurgith.target.core.model.campaign.CampaignStatus

/**
 * A campaign. Criteria, weights and tones are JSON (serialized `CampaignCriteria`, `ScoreWeights`,
 * tones list): they are read and written as a whole, and evolve without schema migrations.
 */
@Entity(tableName = "campaign")
data class CampaignEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val status: CampaignStatus,
    @ColumnInfo(name = "criteria_json") val criteriaJson: String,
    @ColumnInfo(name = "weights_json") val weightsJson: String,
    val threshold: Int,
    @ColumnInfo(name = "tones_json") val tonesJson: String,
    @ColumnInfo(name = "cv_id") val cvId: Long?,
    @ColumnInfo(name = "reapply_after_months") val reapplyAfterMonths: Int,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "ai_budget_usd", defaultValue = "5.0") val aiBudgetUsd: Double = 5.0,
)
