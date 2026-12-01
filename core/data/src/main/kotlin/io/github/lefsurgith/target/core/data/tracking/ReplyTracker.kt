package io.github.lefsurgith.target.core.data.tracking

import io.github.lefsurgith.target.core.ai.AiOutcome
import io.github.lefsurgith.target.core.ai.reply.ReplyAnalysis
import io.github.lefsurgith.target.core.ai.reply.ReplyClassifier
import io.github.lefsurgith.target.core.ai.reply.ReplyInput
import io.github.lefsurgith.target.core.data.mail.MailAccountRepository
import io.github.lefsurgith.target.core.data.mail.MailAccountRepository.Companion.toModel
import io.github.lefsurgith.target.core.data.mail.OutboxSettings
import io.github.lefsurgith.target.core.database.dao.CompanyDao
import io.github.lefsurgith.target.core.database.dao.ExclusionDao
import io.github.lefsurgith.target.core.database.dao.MailDao
import io.github.lefsurgith.target.core.database.dao.ProfileDao
import io.github.lefsurgith.target.core.database.entity.ApplicationEntity
import io.github.lefsurgith.target.core.database.entity.ExclusionEntity
import io.github.lefsurgith.target.core.database.entity.ReplyEntity
import io.github.lefsurgith.target.core.database.entity.asModel
import io.github.lefsurgith.target.core.mail.IncomingMail
import io.github.lefsurgith.target.core.mail.MailClient
import io.github.lefsurgith.target.core.mail.MailFailure
import io.github.lefsurgith.target.core.mail.OutgoingMail
import io.github.lefsurgith.target.core.model.ExclusionReason
import io.github.lefsurgith.target.core.model.ExclusionType
import io.github.lefsurgith.target.core.model.mail.MailAccount
import io.github.lefsurgith.target.core.model.mail.ReplyClass
import io.github.lefsurgith.target.core.model.mail.ReplyRules
import io.github.lefsurgith.target.core.model.mail.STOP_FOOTER
import io.github.lefsurgith.target.core.model.mail.SendSchedule
import java.time.Duration
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first

/**
 * Reply tracking and follow-up (spec 7.3, 7.5, 7.10). Rules come before the AI: a delivery report is a
 * bounce, "STOP" is an opt-out, an auto-submitted mail is an automatic reply. When the AI is
 * unavailable the reply is kept as OTHER, never guessed.
 */
@Singleton
class ReplyTracker @Inject constructor(
    private val mail: MailDao,
    private val companies: CompanyDao,
    private val exclusions: ExclusionDao,
    private val profiles: ProfileDao,
    private val accounts: MailAccountRepository,
    private val client: MailClient,
    private val classifier: ReplyClassifier,
    private val settings: TrackingSettings,
    private val outboxSettings: OutboxSettings,
    private val notifier: TrackingNotifier,
) {
    var clock: () -> Long = System::currentTimeMillis
    var scheduleReminder: (replyId: Long, atEpochMillis: Long) -> Unit = { _, _ -> }

    /** One polling round: every mailbox, then at most one follow-up. @return new replies stored. */
    suspend fun run(): Int {
        var stored = 0
        mail.accounts().filter { it.enabled && it.verifiedAt != null }.forEach { entity ->
            val account = entity.toModel()
            val password = accounts.password(account.id) ?: return@forEach
            stored += runCatching { poll(account, password, entity.lastPolledAt) }.getOrDefault(0)
        }
        followUp()
        return stored
    }

    private suspend fun poll(account: MailAccount, password: String, lastPolled: Long?): Int {
        val apps = mail.sentWithMessageId(account.id)
        if (apps.isEmpty()) return 0
        val byId = buildMap {
            apps.forEach { a ->
                a.messageId?.let { put(it, a) }
                a.followUpMessageId?.let { put(it, a) }
            }
        }
        val since = lastPolled?.minus(OVERLAP_MS) ?: apps.minOf { it.sentAt ?: it.createdAt }
        val inbox = client.fetchInbox(account, password, since)
        var stored = 0
        inbox.forEach { incoming ->
            val app = incoming.referencedIds().firstNotNullOfOrNull { byId[it] } ?: return@forEach
            if (store(app, incoming)) stored++
        }
        inbox.maxOfOrNull {
            it.receivedAtEpochMillis
        }?.let { mail.setLastPolled(account.id, maxOf(it, lastPolled ?: 0)) }
        return stored
    }

    /** @return true when the reply is new. */
    internal suspend fun store(app: ApplicationEntity, incoming: IncomingMail): Boolean {
        val key = incoming.messageId ?: "${incoming.from}|${incoming.receivedAtEpochMillis}"
        // Polls overlap: a mail already stored is never analysed (nor paid for) twice.
        if (mail.replyExists(key)) return false
        val company = companies.get(app.siren)?.legalName ?: app.siren
        val analysis = analyse(app, company, incoming)
        val replyId = mail.insertReply(
            ReplyEntity(
                applicationId = app.id,
                messageKey = key,
                messageId = incoming.messageId,
                receivedAt = incoming.receivedAtEpochMillis,
                fromAddress = incoming.from,
                subject = incoming.subject.take(300),
                excerpt = ReplyRules.ownText(incoming.text).ifBlank { incoming.text }.take(EXCERPT),
                classification = analysis.classification.name,
                summary = analysis.summary,
                interviewAt = analysis.interview?.startOrNull()?.toEpochMilli(),
                interviewPlace = analysis.interview?.place,
                interviewLink = analysis.interview?.videoLink,
                interviewContact = analysis.interview?.contactName,
                draftReply = analysis.draftReply,
            ),
        )
        if (replyId <= 0) return false
        applyEffects(app, analysis, company, replyId)
        return true
    }

    private suspend fun analyse(app: ApplicationEntity, company: String, incoming: IncomingMail): ReplyAnalysis {
        fun rule(cls: ReplyClass, summary: String) = ReplyAnalysis(cls, summary, null, "")
        return when {
            incoming.isDeliveryReport -> rule(ReplyClass.BOUNCE, "Adresse refusée par le serveur du destinataire.")

            ReplyRules.isOptOut(incoming.text) -> rule(ReplyClass.OPT_OUT, "Demande à ne plus être contacté.")

            incoming.isAutoReply -> rule(ReplyClass.AUTO_REPLY, "Réponse automatique.")

            else -> {
                val profile = profiles.get()?.asModel()
                val outcome = classifier.analyse(
                    ReplyInput(
                        company = company,
                        sentSubject = app.subject,
                        receivedIso = Instant.ofEpochMilli(
                            incoming.receivedAtEpochMillis,
                        ).atZone(SendSchedule.ZONE).toLocalDate().toString(),
                        from = incoming.from,
                        subject = incoming.subject,
                        text = ReplyRules.ownText(incoming.text).ifBlank { incoming.text },
                        candidate = profile?.fullName.orEmpty(),
                    ),
                    app.campaignId,
                )
                when (outcome) {
                    is AiOutcome.Success -> outcome.value

                    is AiOutcome.Failure -> rule(
                        ReplyClass.OTHER,
                        "Réponse reçue, à lire (classement automatique indisponible).",
                    )
                }
            }
        }
    }

    private suspend fun applyEffects(app: ApplicationEntity, analysis: ReplyAnalysis, company: String, replyId: Long) {
        val cls = analysis.classification
        val current = mail.applicationById(app.id) ?: app
        // An automatic reply does not end the thread: the follow-up stays possible.
        if (cls != ReplyClass.AUTO_REPLY) mail.updateApplication(current.copy(status = "REPLIED_${cls.name}"))
        when (cls) {
            ReplyClass.BOUNCE -> app.toEmail?.let {
                mail.invalidateContact(app.siren, it, "Adresse refusée (retour en erreur).")
            }

            ReplyClass.OPT_OUT -> if (!exclusions.exists(ExclusionType.COMPANY, app.siren)) {
                exclusions.insert(
                    ExclusionEntity(
                        type = ExclusionType.COMPANY,
                        value = app.siren,
                        reason = ExclusionReason.OPT_OUT,
                        permanent = true,
                        note = "$company a demandé à ne plus être contactée.",
                        createdAt = clock(),
                    ),
                )
            }

            else -> Unit
        }
        if (cls.notifies) notifier.reply(app.id, company, cls.label, analysis.summary)
        analysis.interview?.startOrNull()?.let { start ->
            val reminder = start.minus(Duration.ofDays(1)).toEpochMilli()
            if (reminder > clock()) scheduleReminder(replyId, reminder)
        }
    }

    /** Spec 7.3: one follow-up after N workdays, same thread, inside the window and the quota. */
    internal suspend fun followUp(): Boolean {
        val prefs = settings.current()
        val now = Instant.ofEpochMilli(clock())
        if (!prefs.followUpEnabled || outboxSettings.paused.first() || !SendSchedule.isOpen(now)) return false
        val due = mail.followUpCandidates(sentBefore = clock() - prefs.followUpWorkdays * DAY_MS).firstOrNull { a ->
            ReplyRules.addWorkdays(
                Instant.ofEpochMilli(a.sentAt ?: return@firstOrNull false),
                prefs.followUpWorkdays,
            ) <=
                now &&
                !exclusions.exists(ExclusionType.COMPANY, a.siren)
        } ?: return false
        val entity = due.accountId?.let { mail.account(it) }?.takeIf { it.enabled } ?: return false
        val account = entity.toModel()
        val password = accounts.password(account.id) ?: return false
        val dayStart = SendSchedule.dayStart(now)
        val dayEnd = dayStart.plus(Duration.ofDays(1))
        val used = mail.usedOnDay(account.id, dayStart.toEpochMilli(), dayEnd.toEpochMilli()) +
            mail.followUpsOnDay(account.id, dayStart.toEpochMilli(), dayEnd.toEpochMilli())
        if (used >= account.dailyQuota) return false
        val profile = profiles.get()?.asModel() ?: return false
        val letter = companies.getLetter(due.campaignId, due.siren, due.tone)
        val sentOn = FRENCH_DAY.format(Instant.ofEpochMilli(due.sentAt!!).atZone(SendSchedule.ZONE))
        val body = buildString {
            appendLine(letter?.salutation ?: "Madame, Monsieur,")
            appendLine()
            appendLine("Je me permets de revenir vers vous au sujet de ma candidature spontanée envoyée le $sentOn.")
            appendLine(
                "Votre entreprise m'intéresse toujours et je reste disponible pour un échange, à votre convenance.",
            )
            appendLine()
            appendLine("Je vous remercie par avance de votre retour.")
            appendLine()
            appendLine(profile.signature.ifBlank { profile.fullName })
            listOf(profile.phone, profile.displayEmail).filter(String::isNotBlank).forEach { appendLine(it) }
            appendLine()
            append(STOP_FOOTER)
        }
        return try {
            val sent = client.send(
                account,
                password,
                OutgoingMail(
                    to = due.toEmail ?: return false,
                    subject = if (due.subject.startsWith("RE:", true)) due.subject else "RE: ${due.subject}",
                    body = body,
                    inReplyTo = due.messageId,
                    references = listOfNotNull(due.messageId),
                ),
            )
            mail.updateApplication(
                due.copy(status = FOLLOWED_UP, followedUpAt = clock(), followUpMessageId = sent.messageId),
            )
            if (!account.provider.savesSentItself) runCatching { client.appendToSent(account, password, sent.eml) }
            true
        } catch (e: MailFailure) {
            // Retried at the next round; nothing is recorded as sent.
            false
        }
    }

    companion object {
        const val FOLLOWED_UP = "FOLLOWED_UP"
        private const val OVERLAP_MS = 10 * 60_000L
        private const val DAY_MS = 24L * 3600 * 1000
        private const val EXCERPT = 1_500
        private val FRENCH_DAY = DateTimeFormatter.ofPattern("d MMMM", Locale.FRENCH)
    }
}
