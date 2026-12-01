package io.github.lefsurgith.target.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import io.github.lefsurgith.target.core.database.entity.CampaignEntity
import io.github.lefsurgith.target.core.model.campaign.CampaignStatus
import kotlinx.coroutines.flow.Flow

@Dao
interface CampaignDao {
    @Query("SELECT * FROM campaign WHERE status != 'ARCHIVED' ORDER BY updated_at DESC")
    fun observeActive(): Flow<List<CampaignEntity>>

    @Query("SELECT * FROM campaign WHERE id = :id")
    fun observe(id: Long): Flow<CampaignEntity?>

    @Query("SELECT * FROM campaign WHERE id = :id")
    suspend fun get(id: Long): CampaignEntity?

    @Insert
    suspend fun insert(campaign: CampaignEntity): Long

    @Update
    suspend fun update(campaign: CampaignEntity)

    @Query("UPDATE campaign SET status = :status, updated_at = :at WHERE id = :id")
    suspend fun setStatus(id: Long, status: CampaignStatus, at: Long)

    @Query("DELETE FROM campaign WHERE id = :id")
    suspend fun delete(id: Long)
}
