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
    /** Reception time of the last inbox mail read (spec 7.5). */
    @ColumnInfo(name = "last_polled_at") val lastPolledAt: Long? = null,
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

/** A mail received in answer to an application (spec 9.3 `Reply`, 7.5, 7.10). */
@Entity(
    tableName = "reply",
    foreignKeys = [
        ForeignKey(
            entity = ApplicationEntity::class,
            parentColumns = ["id"],
            childColumns = ["application_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("application_id"), Index(value = ["message_key"], unique = true)],
)
data class ReplyEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "application_id") val applicationId: Long,
    /** Message-ID, or sender and time when there is none: the same mail is never stored twice. */
    @ColumnInfo(name = "message_key") val messageKey: String,
    @ColumnInfo(name = "message_id") val messageId: String?,
    @ColumnInfo(name = "received_at") val receivedAt: Long,
    @ColumnInfo(name = "from_address") val fromAddress: String,
    val subject: String,
    val excerpt: String,
    val classification: String,
    val summary: String,
    @ColumnInfo(name = "interview_at") val interviewAt: Long?,
    @ColumnInfo(name = "interview_place") val interviewPlace: String?,
    @ColumnInfo(name = "interview_link") val interviewLink: String?,
    @ColumnInfo(name = "interview_contact") val interviewContact: String?,
    @ColumnInfo(name = "draft_reply") val draftReply: String,
    /** The user marked it as dealt with (call-back list). */
    val handled: Boolean = false,
)

/** Phone numbers published on the official site (spec 7.9), for incoming call matching only. */
@Entity(
    tableName = "company_phone",
    primaryKeys = ["siren", "number"],
    foreignKeys = [
        ForeignKey(
            entity = CompanyEntity::class,
            parentColumns = ["siren"],
            childColumns = ["siren"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("number")],
)
data class CompanyPhoneEntity(
    val siren: String,
    val number: String,
    @ColumnInfo(name = "source_url") val sourceUrl: String,
)
