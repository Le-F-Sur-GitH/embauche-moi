package io.github.lefsurgith.target.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import io.github.lefsurgith.target.core.database.entity.ApplicationEntity
import io.github.lefsurgith.target.core.database.entity.MailAccountEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface MailDao {
    @Query("SELECT * FROM mail_account ORDER BY id")
    fun observeAccounts(): Flow<List<MailAccountEntity>>

    @Query("SELECT * FROM mail_account ORDER BY id")
    suspend fun accounts(): List<MailAccountEntity>

    @Query("SELECT * FROM mail_account WHERE id = :id")
    suspend fun account(id: Long): MailAccountEntity?

    @Upsert
    suspend fun upsertAccount(account: MailAccountEntity): Long

    @Query("DELETE FROM mail_account WHERE id = :id")
    suspend fun deleteAccount(id: Long)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertApplication(application: ApplicationEntity): Long

    @Update
    suspend fun updateApplication(application: ApplicationEntity)

    @Query("SELECT * FROM application WHERE campaign_id = :campaignId AND siren = :siren")
    suspend fun application(campaignId: Long, siren: String): ApplicationEntity?

    @Query("SELECT * FROM application WHERE id = :id")
    suspend fun applicationById(id: Long): ApplicationEntity?

    @Query("SELECT * FROM application ORDER BY created_at DESC")
    fun observeApplications(): Flow<List<ApplicationEntity>>

    /** Next mail due (spec 7.2), earliest first. */
    @Query("SELECT * FROM application WHERE status = 'QUEUED' AND scheduled_at <= :now ORDER BY scheduled_at LIMIT 1")
    suspend fun nextDue(now: Long): ApplicationEntity?

    @Query("SELECT MIN(scheduled_at) FROM application WHERE status = 'QUEUED'")
    suspend fun nextScheduledAt(): Long?

    @Query(
        "SELECT MAX(scheduled_at) FROM application WHERE status = 'QUEUED' OR (status = 'SENT' AND sent_at >= :since)",
    )
    suspend fun lastPlannedSince(since: Long): Long?

    /** Sent or planned on one mailbox for a day, for the daily quota (spec 7.2). */
    @Query(
        """
        SELECT COUNT(*) FROM application WHERE account_id = :accountId AND
        ((status = 'SENT' AND sent_at >= :dayStart AND sent_at < :dayEnd) OR
         (status = 'QUEUED' AND scheduled_at >= :dayStart AND scheduled_at < :dayEnd))
        """,
    )
    suspend fun usedOnDay(accountId: Long, dayStart: Long, dayEnd: Long): Int
}
