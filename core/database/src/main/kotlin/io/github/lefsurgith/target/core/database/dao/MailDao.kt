package io.github.lefsurgith.target.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import io.github.lefsurgith.target.core.database.entity.ApplicationEntity
import io.github.lefsurgith.target.core.database.entity.CompanyPhoneEntity
import io.github.lefsurgith.target.core.database.entity.MailAccountEntity
import io.github.lefsurgith.target.core.database.entity.ReplyEntity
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

    @Query("SELECT * FROM application WHERE account_id = :accountId AND message_id IS NOT NULL")
    suspend fun sentWithMessageId(accountId: Long): List<ApplicationEntity>

    @Query("UPDATE mail_account SET last_polled_at = :at WHERE id = :id")
    suspend fun setLastPolled(id: Long, at: Long)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertReply(reply: ReplyEntity): Long

    @Query("SELECT EXISTS(SELECT 1 FROM reply WHERE message_key = :key)")
    suspend fun replyExists(key: String): Boolean

    @Query("SELECT * FROM reply WHERE application_id = :applicationId ORDER BY received_at")
    suspend fun replies(applicationId: Long): List<ReplyEntity>

    @Query("SELECT * FROM reply ORDER BY received_at DESC")
    fun observeReplies(): Flow<List<ReplyEntity>>

    @Query("UPDATE reply SET handled = :handled WHERE id = :id")
    suspend fun setHandled(id: Long, handled: Boolean)

    /** Sent, never followed up, no reply that stops the follow-up (spec 7.3). */
    @Query(
        """
        SELECT * FROM application a WHERE a.status = 'SENT' AND a.followed_up_at IS NULL AND a.message_id IS NOT NULL
        AND a.sent_at <= :sentBefore
        AND NOT EXISTS (SELECT 1 FROM reply r WHERE r.application_id = a.id AND r.classification != 'AUTO_REPLY')
        ORDER BY a.sent_at
        """,
    )
    suspend fun followUpCandidates(sentBefore: Long): List<ApplicationEntity>

    /** Bounce (spec 7.5): the address is never used again for this company. */
    @Query("UPDATE contact SET level = 'D', note = :note WHERE siren = :siren AND email = :email")
    suspend fun invalidateContact(siren: String, email: String, note: String)

    @Query(
        "SELECT COUNT(*) FROM application WHERE account_id = :accountId AND followed_up_at >= :dayStart AND followed_up_at < :dayEnd",
    )
    suspend fun followUpsOnDay(accountId: Long, dayStart: Long, dayEnd: Long): Int

    @Query("SELECT * FROM reply WHERE id = :id")
    suspend fun reply(id: Long): ReplyEntity?

    @Query("SELECT * FROM company_phone")
    fun observePhones(): Flow<List<CompanyPhoneEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertPhones(phones: List<CompanyPhoneEntity>)

    /** Companies applied to (sent or folder) that publish this number, or share its 8-digit prefix (spec 7.9). */
    @Query(
        """
        SELECT p.siren AS siren, p.number AS number, MAX(COALESCE(a.sent_at, a.created_at)) AS appliedAt
        FROM company_phone p JOIN application a ON a.siren = p.siren
        WHERE a.status NOT IN ('REJECTED', 'CANCELLED') AND (p.number = :number OR substr(p.number, 1, 8) = substr(:number, 1, 8))
        GROUP BY p.siren, p.number
        """,
    )
    suspend fun phoneMatches(number: String): List<PhoneMatch>
}

data class PhoneMatch(val siren: String, val number: String, val appliedAt: Long)
