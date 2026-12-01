package io.github.lefsurgith.target.core.model.mail

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import kotlin.random.Random

enum class Security {
    SSL,
    STARTTLS,

    /** Plain text: local test servers only, never offered in the app. */
    NONE,
}

/** Mail provider presets (spec 7.1). Yahoo first: it is the reference account. */
enum class MailProvider(
    val label: String,
    val smtpHost: String,
    val smtpPort: Int,
    val smtpSecurity: Security,
    val imapHost: String,
    val imapPort: Int,
    /** Whether the provider files SMTP-sent mail in "Sent" by itself; otherwise we IMAP APPEND. */
    val savesSentItself: Boolean,
    val needsAppPassword: Boolean,
    val supported: Boolean = true,
) {
    YAHOO(
        "Yahoo",
        "smtp.mail.yahoo.com",
        465,
        Security.SSL,
        "imap.mail.yahoo.com",
        993,
        savesSentItself = false,
        needsAppPassword = true,
    ),
    GMAIL(
        "Gmail",
        "smtp.gmail.com",
        465,
        Security.SSL,
        "imap.gmail.com",
        993,
        savesSentItself = true,
        needsAppPassword = true,
    ),
    ICLOUD(
        "iCloud",
        "smtp.mail.me.com",
        587,
        Security.STARTTLS,
        "imap.mail.me.com",
        993,
        savesSentItself = false,
        needsAppPassword = true,
    ),
    ORANGE(
        "Orange",
        "smtp.orange.fr",
        465,
        Security.SSL,
        "imap.orange.fr",
        993,
        savesSentItself = false,
        needsAppPassword = false,
    ),
    FREE(
        "Free",
        "smtp.free.fr",
        465,
        Security.SSL,
        "imap.free.fr",
        993,
        savesSentItself = false,
        needsAppPassword = false,
    ),
    SFR("SFR", "smtp.sfr.fr", 465, Security.SSL, "imap.sfr.fr", 993, savesSentItself = false, needsAppPassword = false),
    LAPOSTE(
        "La Poste",
        "smtp.laposte.net",
        465,
        Security.SSL,
        "imap.laposte.net",
        993,
        savesSentItself = false,
        needsAppPassword = false,
    ),

    /** OAuth2 (MSAL) needs an Azure app registration: not available yet (DECISIONS.md D-055). */
    OUTLOOK(
        "Outlook / Hotmail", "smtp-mail.outlook.com", 587, Security.STARTTLS, "outlook.office365.com", 993,
        savesSentItself = true, needsAppPassword = false, supported = false,
    ),
    CUSTOM(
        "Autre (réglages manuels)",
        "",
        465,
        Security.SSL,
        "",
        993,
        savesSentItself = false,
        needsAppPassword = false,
    ),
}

/** A sending mailbox (spec 7.1, 9.3 `MailAccount`). The password lives in the encrypted secret store. */
data class MailAccount(
    val id: Long = 0,
    val provider: MailProvider,
    val email: String,
    val displayName: String,
    val smtpHost: String,
    val smtpPort: Int,
    val smtpSecurity: Security,
    val imapHost: String,
    val imapPort: Int,
    val dailyQuota: Int = DEFAULT_DAILY_QUOTA,
    val enabled: Boolean = true,
    val verifiedAtEpochMillis: Long? = null,
) {
    companion object {
        const val DEFAULT_DAILY_QUOTA = 30
        const val MAX_DAILY_QUOTA = 80

        fun from(provider: MailProvider, email: String, displayName: String) = MailAccount(
            provider = provider,
            email = email.trim().lowercase(),
            displayName = displayName.trim(),
            smtpHost = provider.smtpHost,
            smtpPort = provider.smtpPort,
            smtpSecurity = provider.smtpSecurity,
            imapHost = provider.imapHost,
            imapPort = provider.imapPort,
        )
    }
}

/**
 * When the next mail may leave (spec 7.2): weekdays 8:30 to 18:00 (Paris time), 3 to 9 minutes after
 * the previous one, within each mailbox's daily quota.
 */
object SendSchedule {
    val ZONE: ZoneId = ZoneId.of("Europe/Paris")
    val OPEN: LocalTime = LocalTime.of(8, 30)
    val CLOSE: LocalTime = LocalTime.of(18, 0)
    const val MIN_GAP_MINUTES = 3
    const val MAX_GAP_MINUTES = 9

    /** First allowed instant at or after [candidate], inside the sending window. */
    fun nextOpenSlot(candidate: Instant): Instant {
        var t = candidate.atZone(ZONE)
        repeat(DAYS_TO_SCAN) {
            val day = t.dayOfWeek
            val weekend = day == DayOfWeek.SATURDAY || day == DayOfWeek.SUNDAY
            when {
                weekend -> t = t.plusDays(1).with(OPEN)
                t.toLocalTime().isBefore(OPEN) -> t = t.with(OPEN)
                !t.toLocalTime().isBefore(CLOSE) -> t = t.plusDays(1).with(OPEN)
                else -> return t.toInstant()
            }
        }
        return t.toInstant()
    }

    /** The slot after [previous]: random spacing, then the window. */
    fun after(previous: Instant?, now: Instant, random: Random = Random.Default): Instant {
        val gap = random.nextLong(MIN_GAP_MINUTES * 60L, MAX_GAP_MINUTES * 60L + 1)
        val base = if (previous == null || previous.isBefore(now)) now else previous.plusSeconds(gap)
        return nextOpenSlot(maxOf(base, now))
    }

    /** Start of the Paris day containing [instant], for daily quotas. */
    fun dayStart(instant: Instant): Instant = instant.atZone(ZONE).toLocalDate().atStartOfDay(ZONE).toInstant()

    fun isOpen(instant: Instant): Boolean = nextOpenSlot(instant) == instant

    private const val DAYS_TO_SCAN = 10
}

/** Mandatory opt-out footer of every mail (spec 10). */
const val STOP_FOOTER = "Si vous ne souhaitez plus recevoir de message de ma part, répondez simplement STOP."
