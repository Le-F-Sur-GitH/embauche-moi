package io.github.lefsurgith.target.core.data.mail

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.lefsurgith.target.core.data.contact.ContactFinder
import io.github.lefsurgith.target.core.data.contact.ContactSettingsRepository
import io.github.lefsurgith.target.core.data.letter.FolderExporter
import io.github.lefsurgith.target.core.data.mail.MailAccountRepository.Companion.toModel
import io.github.lefsurgith.target.core.data.repository.CampaignRepository
import io.github.lefsurgith.target.core.database.dao.CompanyDao
import io.github.lefsurgith.target.core.database.dao.ExclusionDao
import io.github.lefsurgith.target.core.database.dao.MailDao
import io.github.lefsurgith.target.core.database.dao.ProfileDao
import io.github.lefsurgith.target.core.database.entity.ApplicationEntity
import io.github.lefsurgith.target.core.database.entity.ApplicationHistoryEntity
import io.github.lefsurgith.target.core.database.entity.asModel
import io.github.lefsurgith.target.core.mail.Attachment
import io.github.lefsurgith.target.core.mail.MailClient
import io.github.lefsurgith.target.core.mail.MailFailure
import io.github.lefsurgith.target.core.mail.OutgoingMail
import io.github.lefsurgith.target.core.model.ExclusionType
import io.github.lefsurgith.target.core.model.company.SiteStatus
import io.github.lefsurgith.target.core.model.contact.ContactLevel
import io.github.lefsurgith.target.core.model.letter.LetterStatus
import io.github.lefsurgith.target.core.model.mail.STOP_FOOTER
import io.github.lefsurgith.target.core.model.mail.SendSchedule
import java.time.Duration
import java.time.Instant
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** Application statuses handled by the outbox. */
object AppStatus {
    const val QUEUED = "QUEUED"
    const val SENT = "SENT"
    const val FAILED = "FAILED"
    const val CANCELLED = "CANCELLED"
    const val REJECTED = "REJECTED"
    const val FOLDER_ONLY = "FOLDER_ONLY"
    const val FORM_SUBMITTED = "FORM_SUBMITTED"
}

/** Global "pause", one tap. */
@Singleton
class OutboxSettings @Inject constructor(@ApplicationContext context: Context) {
    private val store = PreferenceDataStoreFactory.create { context.preferencesDataStoreFile("outbox_settings") }
    val paused: Flow<Boolean> = store.data.map { it[PAUSED] ?: false }

    suspend fun setPaused(value: Boolean) {
        store.edit { it[PAUSED] = value }
    }

    private companion object {
        val PAUSED = booleanPreferencesKey("paused")
    }
}

/** A mail ready to be sent from the user's own mail app. */
data class ManualMail(val to: String, val subject: String, val body: String, val files: List<java.io.File>)

sealed interface ManualPrep {
    data class Ready(val mail: ManualMail) : ManualPrep

    data class Problem(val reason: String) : ManualPrep
}

/**
 * The send queue. A mail leaves only after an explicit right swipe, in the sending
 * window, spaced, within quotas, and after every check has been run again.
 */
@Singleton
class Outbox @Inject constructor(
    @ApplicationContext private val context: Context,
    private val mail: MailDao,
    private val companies: CompanyDao,
    private val exclusions: ExclusionDao,
    private val campaigns: CampaignRepository,
    private val profiles: ProfileDao,
    private val accounts: MailAccountRepository,
    private val client: MailClient,
    private val folders: FolderExporter,
    private val contactSettings: ContactSettingsRepository,
    private val settings: OutboxSettings,
) {
    var clock: () -> Long = System::currentTimeMillis
    var scheduleWork: (delayMs: Long) -> Unit = { delay -> enqueueWorker(delay) }

    /** The letter PDF attachment; `PdfDocument` needs a device, so tests replace it. */
    var letterPdf: suspend (
        io.github.lefsurgith.target.core.database.entity.LetterEntity,
    ) -> Pair<String, ByteArray> = {
        folders.letterPdf(it)
    }

    /** Right swipe on a letter. @return null when queued, else why not. */
    suspend fun queue(campaignId: Long, siren: String, tone: String): String? {
        val letter = companies.getLetter(campaignId, siren, tone) ?: return "Lettre introuvable."
        if (letter.status != LetterStatus.READY.name) return "Seule une lettre prête peut être envoyée."
        problemsBeforeSend(campaignId, siren)?.let { return it }
        val contact =
            bestSendable(siren) ?: return "Aucune adresse utilisable : créez le dossier et postulez par le site."
        val account =
            pickAccount()
                ?: return "Aucune boîte mail active avec du quota disponible. Ajoute une boîte dans Candidatures."
        val now = Instant.ofEpochMilli(clock())
        val slot = slotFor(account.first, now)
        val inserted = mail.insertApplication(
            ApplicationEntity(
                campaignId = campaignId,
                siren = siren,
                tone = tone,
                accountId = account.first,
                toEmail = contact.email,
                contactLevel = contact.level.name,
                subject = letter.subject,
                status = AppStatus.QUEUED,
                scheduledAt = slot.toEpochMilli(),
                sentAt = null,
                messageId = null,
                attempts = 0,
                error = null,
                createdAt = clock(),
            ),
        )
        if (inserted <= 0) return "Une candidature existe déjà pour cette entreprise dans cette campagne."
        scheduleWork(maxOf(0, slot.toEpochMilli() - clock()))
        return null
    }

    /**
     * Sending from the user's own mail app (Yahoo Mail when the provider refuses other apps): the
     * same checks as a queued mail, the same text and attachments, written to [dir] for sharing.
     */
    suspend fun manualMail(campaignId: Long, siren: String, tone: String, dir: java.io.File): ManualPrep {
        val letter = companies.getLetter(campaignId, siren, tone) ?: return ManualPrep.Problem("Lettre introuvable.")
        if (letter.status != LetterStatus.READY.name) return ManualPrep.Problem("Seule une lettre prête peut partir.")
        problemsBeforeSend(campaignId, siren)?.let { return ManualPrep.Problem(it) }
        val contact = bestSendable(siren)?.email
            ?: return ManualPrep.Problem("Aucune adresse utilisable : postule par le site de l'entreprise.")
        val campaign = campaigns.get(campaignId) ?: return ManualPrep.Problem("Recherche supprimée.")
        val profile = profiles.get()?.asModel() ?: return ManualPrep.Problem("Profil incomplet.")
        val cv = folders.cvPdf(campaign) ?: return ManualPrep.Problem("CV introuvable : pièce jointe manquante.")
        val pdf = letterPdf(letter)
        val folder = java.io.File(dir, siren).apply {
            deleteRecursively()
            mkdirs()
        }
        val files = listOf(pdf, cv).map { (name, bytes) -> java.io.File(folder, name).apply { writeBytes(bytes) } }
        val body = buildString {
            appendLine(letter.salutation)
            appendLine()
            appendLine(letter.emailBody.trim())
            appendLine()
            appendLine(profile.signature.ifBlank { profile.fullName })
            listOf(profile.phone, profile.displayEmail).filter(String::isNotBlank).forEach { appendLine(it) }
            appendLine()
            append(STOP_FOOTER)
        }
        return ManualPrep.Ready(ManualMail(contact, letter.subject, body, files))
    }

    /** Same, with the attachments in the app cache shared through the file provider. */
    suspend fun manualMail(campaignId: Long, siren: String, tone: String): ManualPrep =
        manualMail(campaignId, siren, tone, java.io.File(context.cacheDir, MANUAL_DIR))

    /** The user sent [mail] from their mail app: recorded as sent, with the anti-duplicate history. */
    suspend fun manualSent(campaignId: Long, siren: String, tone: String, mail: ManualMail) {
        val now = clock()
        val existing = this.mail.application(campaignId, siren)
        if (existing == null) {
            this.mail.insertApplication(
                ApplicationEntity(
                    campaignId = campaignId,
                    siren = siren,
                    tone = tone,
                    accountId = null,
                    toEmail = mail.to,
                    contactLevel = bestSendable(siren)?.level?.name ?: "B",
                    subject = mail.subject,
                    status = AppStatus.SENT,
                    scheduledAt = null,
                    sentAt = now,
                    messageId = null,
                    attempts = 1,
                    error = null,
                    createdAt = now,
                ),
            )
        } else {
            this.mail.updateApplication(existing.copy(status = AppStatus.SENT, sentAt = now, error = null))
        }
        companies.recordApplication(ApplicationHistoryEntity(siren, now, campaignId))
    }

    /** Left swipe: the letter is not sent. */
    suspend fun reject(campaignId: Long, siren: String, tone: String) =
        record(campaignId, siren, tone, AppStatus.REJECTED)

    /** No usable address: the application folder is the deliverable. */
    suspend fun folderOnly(campaignId: Long, siren: String, tone: String) =
        record(campaignId, siren, tone, AppStatus.FOLDER_ONLY)

    /**
     * The user sent the site's form themselves and says so. Recorded with the anti-duplicate
     * history. @return null when recorded, else why not.
     */
    suspend fun formSubmitted(campaignId: Long, siren: String, tone: String): String? {
        problemsBeforeSend(campaignId, siren, requireSirenSite = false)?.let { return it }
        record(campaignId, siren, tone, AppStatus.FORM_SUBMITTED)
        val app = mail.application(campaignId, siren) ?: return "Candidature déjà enregistrée."
        if (app.status != AppStatus.FORM_SUBMITTED) return "Candidature déjà enregistrée."
        mail.updateApplication(app.copy(sentAt = clock()))
        companies.recordApplication(ApplicationHistoryEntity(siren, clock(), campaignId))
        return null
    }

    suspend fun cancel(applicationId: Long) {
        val app = mail.applicationById(applicationId) ?: return
        if (app.status == AppStatus.QUEUED) mail.updateApplication(app.copy(status = AppStatus.CANCELLED))
    }

    /** Sends every mail that is due. Called by the send worker. @return the next planned time, if any. */
    suspend fun sendDue(): Long? {
        if (settings.paused.first()) return null
        while (true) {
            val app = mail.nextDue(clock()) ?: break
            if (!SendSchedule.isOpen(Instant.ofEpochMilli(clock()))) break
            sendOne(app)
        }
        return mail.nextScheduledAt()
    }

    private suspend fun sendOne(app: ApplicationEntity) {
        // Final checks just before sending.
        problemsBeforeSend(app.campaignId, app.siren, ignoreOwnApplication = true)?.let {
            mail.updateApplication(app.copy(status = AppStatus.CANCELLED, error = it))
            return
        }
        val letter = companies.getLetter(app.campaignId, app.siren, app.tone)
        val campaign = campaigns.get(app.campaignId)
        val account = app.accountId?.let { mail.account(it) }?.toModel()
        val password = account?.let { accounts.password(it.id) }
        val profile = profiles.get()?.asModel()
        val cv = campaign?.let { folders.cvPdf(it) }
        val problem = when {
            letter == null || letter.status != LetterStatus.READY.name -> "La lettre n'est plus prête."
            campaign == null -> "Campagne supprimée."
            account == null || !account.enabled || password == null -> "Boîte mail indisponible."
            profile == null -> "Profil incomplet."
            cv == null -> "CV introuvable : pièce jointe manquante."
            app.toEmail == null -> "Pas d'adresse."
            else -> null
        }
        if (problem != null) {
            mail.updateApplication(app.copy(status = AppStatus.FAILED, error = problem))
            return
        }
        val pdf = letterPdf(letter!!)
        val body = buildString {
            appendLine(letter.salutation)
            appendLine()
            appendLine(letter.emailBody.trim())
            appendLine()
            appendLine(profile!!.signature.ifBlank { profile.fullName })
            listOf(profile.phone, profile.displayEmail).filter(String::isNotBlank).forEach { appendLine(it) }
            appendLine()
            append(STOP_FOOTER)
        }
        try {
            val sent = client.send(
                account!!,
                password!!,
                OutgoingMail(
                    to = app.toEmail!!,
                    subject = letter.subject,
                    body = body,
                    attachments = listOf(
                        Attachment(pdf.first, "application/pdf", pdf.second),
                        Attachment(cv!!.first, "application/pdf", cv.second),
                    ),
                ),
            )
            val now = clock()
            mail.updateApplication(
                app.copy(status = AppStatus.SENT, sentAt = now, messageId = sent.messageId, error = null),
            )
            companies.recordApplication(ApplicationHistoryEntity(app.siren, now, app.campaignId))
            if (!account.provider.savesSentItself) runCatching { client.appendToSent(account, password, sent.eml) }
            folders.writeSentMail(letter.folderUri, sent.eml)
        } catch (e: MailFailure) {
            val attempts = app.attempts + 1
            val failed = e is MailFailure.Auth || attempts >= MAX_ATTEMPTS
            mail.updateApplication(
                app.copy(
                    attempts = attempts,
                    status = if (failed) AppStatus.FAILED else AppStatus.QUEUED,
                    error = e.message,
                    // Exponential retry: 5, 10, 20 minutes, inside the window.
                    scheduledAt = if (failed) {
                        app.scheduledAt
                    } else {
                        SendSchedule.nextOpenSlot(
                            Instant.ofEpochMilli(
                                clock(),
                            ).plus(Duration.ofMinutes(RETRY_BASE_MINUTES shl (attempts - 1))),
                        ).toEpochMilli()
                    },
                ),
            )
        }
    }

    /** Rules that forbid an application, checked at queueing and again just before sending. */
    private suspend fun problemsBeforeSend(
        campaignId: Long,
        siren: String,
        ignoreOwnApplication: Boolean = false,
        requireSirenSite: Boolean = true,
    ): String? {
        val campaign = campaigns.get(campaignId) ?: return "Campagne supprimée."
        val company = companies.get(siren) ?: return "Entreprise inconnue."
        // O2: SIREN, domain and legal name must agree: only sites validated by SIREN are sent to.
        if (requireSirenSite && company.siteStatus != SiteStatus.VALIDATED_SIREN.name) {
            return "Site officiel non validé par le SIREN : envoi automatique impossible."
        }
        val since = clock() - campaign.reapplyAfterMonths * MONTH_MS
        if (siren in companies.appliedSince(since)) return "Déjà candidaté à cette entreprise sur la période."
        if (!ignoreOwnApplication &&
            mail.application(campaignId, siren)?.status == AppStatus.SENT
        ) {
            return "Déjà envoyée."
        }
        if (exclusions.exists(ExclusionType.COMPANY, siren) ||
            campaign.criteria.exclusions.any { it.type == ExclusionType.COMPANY && it.value == siren }
        ) {
            return "Entreprise exclue."
        }
        return null
    }

    private suspend fun bestSendable(siren: String) = with(ContactFinder) {
        val allowC = contactSettings.allowDeduced.first()
        companies.contacts(siren).map { it.toModel() }.firstOrNull { c ->
            c.email != null && (c.level.sendable || (c.level == ContactLevel.C && allowC))
        }
    }

    /** Rotation: the enabled mailbox with the most quota left today. */
    private suspend fun pickAccount(): Pair<Long, Int>? {
        val now = Instant.ofEpochMilli(clock())
        val dayStart = SendSchedule.dayStart(SendSchedule.nextOpenSlot(now))
        val dayEnd = dayStart.plus(Duration.ofDays(1))
        return mail.accounts().filter { it.enabled && it.verifiedAt != null }
            .map { it.id to (it.dailyQuota - mail.usedOnDay(it.id, dayStart.toEpochMilli(), dayEnd.toEpochMilli())) }
            .maxByOrNull { it.second }
            ?.takeIf { it.second > 0 }
            ?: mail.accounts().firstOrNull { it.enabled && it.verifiedAt != null }?.let { it.id to 0 }
    }

    /** Next slot after the last planned mail, moved to the next day while the mailbox quota is used up. */
    private suspend fun slotFor(accountId: Long, now: Instant): Instant {
        val account = requireNotNull(mail.account(accountId))
        var slot = SendSchedule.after(mail.lastPlannedSince(clock() - DAY_MS)?.let(Instant::ofEpochMilli), now)
        repeat(MAX_DAYS_AHEAD) {
            val dayStart = SendSchedule.dayStart(slot)
            val used = mail.usedOnDay(
                accountId,
                dayStart.toEpochMilli(),
                dayStart.plus(Duration.ofDays(1)).toEpochMilli(),
            )
            if (used < account.dailyQuota) return slot
            slot = SendSchedule.nextOpenSlot(dayStart.plus(Duration.ofDays(1)))
        }
        return slot
    }

    private suspend fun record(campaignId: Long, siren: String, tone: String, status: String) {
        val letter = companies.getLetter(campaignId, siren, tone)
        mail.insertApplication(
            ApplicationEntity(
                campaignId = campaignId,
                siren = siren,
                tone = tone,
                accountId = null,
                toEmail = null,
                contactLevel = ContactLevel.D.name,
                subject = letter?.subject.orEmpty(),
                status = status,
                scheduledAt = null,
                sentAt = null,
                messageId = null,
                attempts = 0,
                error = null,
                createdAt = clock(),
            ),
        )
    }

    private fun enqueueWorker(delayMs: Long) {
        val request = OneTimeWorkRequestBuilder<SendWorker>()
            .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(SendWorker.NAME, ExistingWorkPolicy.REPLACE, request)
    }

    companion object {
        /** Cache folder shared with the user's mail app (see res/xml/file_paths.xml). */
        const val MANUAL_DIR = "manual"

        const val MAX_ATTEMPTS = 3
        private const val RETRY_BASE_MINUTES = 5L
        private const val MONTH_MS = 30L * 24 * 3600 * 1000
        private const val DAY_MS = 24L * 3600 * 1000
        private const val MAX_DAYS_AHEAD = 30
    }
}
