package io.github.lefsurgith.target.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** Sending mailbox (spec 9.3 `MailAccount`). The password is in the encrypted secret store, not here. */
@Entity(tableName = "mail_account", indices = [Index(value = ["email"], unique = true)])
data class MailAccountEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val provider: String,
    val email: String,
    @ColumnInfo(name = "display_name") val displayName: String,
    @ColumnInfo(name = "smtp_host") val smtpHost: String,
    @ColumnInfo(name = "smtp_port") val smtpPort: Int,
    @ColumnInfo(name = "smtp_security") val smtpSecurity: String,
    @ColumnInfo(name = "imap_host") val imapHost: String,
    @ColumnInfo(name = "imap_port") val imapPort: Int,
    @ColumnInfo(name = "daily_quota") val dailyQuota: Int,
    val enabled: Boolean,
    @ColumnInfo(name = "verified_at") val verifiedAt: Long?,
)

/**
 * One application to one company for one campaign (spec 9.3 `Application`, statuses 7.6). Unique per
 * campaign and SIREN; the cross-campaign anti-duplicate rule uses `application_history`.
 */
@Entity(
    tableName = "application",
    foreignKeys = [
        ForeignKey(
            entity = CampaignEntity::class,
            parentColumns = ["id"],
            childColumns = ["campaign_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = CompanyEntity::class,
            parentColumns = ["siren"],
            childColumns = ["siren"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(
            value = ["campaign_id", "siren"],
            unique = true,
        ), Index("siren"), Index(value = ["status", "scheduled_at"]),
    ],
)
data class ApplicationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "campaign_id") val campaignId: Long,
    val siren: String,
    val tone: String,
    @ColumnInfo(name = "account_id") val accountId: Long?,
    @ColumnInfo(name = "to_email") val toEmail: String?,
    @ColumnInfo(name = "contact_level") val contactLevel: String,
    val subject: String,
    /** QUEUED, SENT, FAILED, CANCELLED, REJECTED, FOLDER_ONLY, FORM_SUBMITTED, FOLLOWED_UP, REPLIED_*. */
    val status: String,
    @ColumnInfo(name = "scheduled_at") val scheduledAt: Long?,
    @ColumnInfo(name = "sent_at") val sentAt: Long?,
    @ColumnInfo(name = "message_id") val messageId: String?,
    val attempts: Int,
    val error: String?,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "follow_up_message_id") val followUpMessageId: String? = null,
    @ColumnInfo(name = "followed_up_at") val followedUpAt: Long? = null,
)
