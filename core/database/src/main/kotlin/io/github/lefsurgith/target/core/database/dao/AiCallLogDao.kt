package io.github.lefsurgith.target.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import io.github.lefsurgith.target.core.database.entity.AiCallLogEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface AiCallLogDao {
    @Insert
    suspend fun insert(entry: AiCallLogEntity): Long

    @Query("SELECT * FROM ai_call_log ORDER BY created_at DESC LIMIT :limit")
    fun observeRecent(limit: Int = 100): Flow<List<AiCallLogEntity>>

    /** Known spend since [since]; calls with an unknown price are excluded (see [countUnpricedSince]). */
    @Query("SELECT COALESCE(SUM(cost_usd), 0) FROM ai_call_log WHERE created_at >= :since")
    fun observeCostSince(since: Long): Flow<Double>

    @Query("SELECT COUNT(*) FROM ai_call_log WHERE created_at >= :since AND cost_usd IS NULL")
    fun countUnpricedSince(since: Long): Flow<Int>

    @Query("SELECT COALESCE(SUM(cost_usd), 0) FROM ai_call_log WHERE campaign_id = :campaignId")
    suspend fun costForCampaign(campaignId: Long): Double
}
