package io.github.lefsurgith.target.core.data.tracking

import io.github.lefsurgith.target.core.ai.AiOutcome
import io.github.lefsurgith.target.core.ai.reply.InterviewPrep
import io.github.lefsurgith.target.core.ai.reply.InterviewPrepService
import io.github.lefsurgith.target.core.ai.reply.Strength
import io.github.lefsurgith.target.core.ai.userMessage
import io.github.lefsurgith.target.core.data.letter.BriefingGenerator
import io.github.lefsurgith.target.core.data.mail.AppStatus
import io.github.lefsurgith.target.core.data.search.ScoringStopped
import io.github.lefsurgith.target.core.database.dao.CompanyDao
import io.github.lefsurgith.target.core.database.dao.CvDao
import io.github.lefsurgith.target.core.database.dao.MailDao
import io.github.lefsurgith.target.core.database.entity.ReplyEntity
import io.github.lefsurgith.target.core.model.cv.CvParsed
import io.github.lefsurgith.target.core.model.mail.ReplyClass
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** A reply as shown in the Suivi tab. */
data class ReplyView(
    val id: Long,
    val receivedAt: Long,
    val from: String,
    val classification: ReplyClass,
    val summary: String,
    val excerpt: String,
    val interviewAt: Long?,
    val interviewPlace: String?,
    val interviewLink: String?,
    val draftReply: String,
    val handled: Boolean,
)

data class TrackedApplication(
    val id: Long,
    val campaignId: Long,
    val siren: String,
    val legalName: String,
    val toEmail: String?,
    val status: String,
    val sentAt: Long?,
    val followedUpAt: Long?,
    val replies: List<ReplyView>,
    val phone: String?,
)

/** Spec L9 "à rappeler": positive answer, nothing since 7 days. */
data class CallBack(
    val applicationId: Long,
    val replyId: Long,
    val legalName: String,
    val siren: String,
    val phone: String?,
    val since: Long,
)

data class InterviewSheet(
    val legalName: String,
    val briefing: String?,
    val pitch: String?,
    val strengths: List<Strength>,
    val interviewAt: Long?,
    val interviewPlace: String?,
    val interviewLink: String?,
)

@Singleton
class TrackingRepository @Inject constructor(
    private val mail: MailDao,
    private val companies: CompanyDao,
    private val cvs: CvDao,
    private val briefings: BriefingGenerator,
    private val prep: InterviewPrepService,
    val settings: TrackingSettings,
    private val scheduler: TrackingScheduler,
) {
    var clock: () -> Long = System::currentTimeMillis
    private val json = Json { ignoreUnknownKeys = true }

    val applications: Flow<List<TrackedApplication>> = combine(
        mail.observeApplications(),
        mail.observeReplies(),
        companies.observeSelected(),
        mail.observePhones(),
    ) { apps, replies, selected, phones ->
        val names = selected.associate { it.candidate.siren to it.company.legalName }
        val byApp = replies.groupBy { it.applicationId }
        val phoneBySiren = phones.groupBy { it.siren }.mapValues { (_, list) -> list.first().number }
        apps.filter { it.status !in HIDDEN }.map { a ->
            TrackedApplication(
                id = a.id,
                campaignId = a.campaignId,
                siren = a.siren,
                legalName = names[a.siren] ?: a.siren,
                toEmail = a.toEmail,
                status = a.status,
                sentAt = a.sentAt,
                followedUpAt = a.followedUpAt,
                replies = byApp[a.id].orEmpty().sortedByDescending { it.receivedAt }.map { it.toView() },
                phone = phoneBySiren[a.siren],
            )
        }.sortedByDescending { it.replies.firstOrNull()?.receivedAt ?: it.sentAt ?: 0 }
    }

    fun callBacks(items: List<TrackedApplication>): List<CallBack> = items.mapNotNull { a ->
        val last = a.replies.firstOrNull() ?: return@mapNotNull null
        if (last.classification != ReplyClass.POSITIVE || last.handled) return@mapNotNull null
        if (clock() - last.receivedAt < CALL_BACK_AFTER_MS) return@mapNotNull null
        CallBack(a.id, last.id, a.legalName, a.siren, a.phone, last.receivedAt)
    }

    suspend fun setHandled(replyId: Long, handled: Boolean) = mail.setHandled(replyId, handled)

    /**
     * An answer the user saw in their own mailbox (mail sent through Yahoo Mail, phone call):
     * recorded like a detected reply, so the follow-up stops and the statistics count it.
     */
    suspend fun markReply(applicationId: Long, classification: ReplyClass) {
        val now = clock()
        mail.insertReply(
            io.github.lefsurgith.target.core.database.entity.ReplyEntity(
                applicationId = applicationId,
                messageKey = "manual-$applicationId-$now",
                messageId = null,
                receivedAt = now,
                fromAddress = "",
                subject = "",
                excerpt = "",
                classification = classification.name,
                summary = "Noté par toi.",
                interviewAt = null,
                interviewPlace = null,
                interviewLink = null,
                interviewContact = null,
                draftReply = "",
            ),
        )
    }

    fun pollNow() = scheduler.pollNow()

    suspend fun setFollowUp(enabled: Boolean, workdays: Int) = settings.setFollowUp(enabled, workdays)

    suspend fun setPollMinutes(minutes: Int) {
        settings.setPollMinutes(minutes)
        if (mail.observeApplications().first().any {
                it.messageId != null
            }
        ) {
            scheduler.schedule(settings.current().pollMinutes)
        }
    }

    suspend fun setCallScreening(enabled: Boolean) = settings.setCallScreening(enabled)

    /** Interview mode: briefing plus the stored pitch, for the latest application to this company. */
    suspend fun interviewSheet(siren: String): InterviewSheet? {
        val app =
            mail.observeApplications().first().filter { it.siren == siren }.maxByOrNull { it.createdAt } ?: return null
        val company = companies.get(siren) ?: return null
        val briefing = companies.getBriefing(app.campaignId, siren)
        val stored = briefing?.interviewJson?.let {
            runCatching { json.decodeFromString(Stored.serializer(), it) }.getOrNull()
        }
        val interview = mail.replies(app.id).lastOrNull { it.interviewAt != null }
        return InterviewSheet(
            legalName = company.legalName,
            briefing = briefing?.markdown,
            pitch = stored?.pitch,
            strengths = stored?.strengths.orEmpty().map { Strength(it.text, it.evidence) },
            interviewAt = interview?.interviewAt,
            interviewPlace = interview?.interviewPlace,
            interviewLink = interview?.interviewLink,
        )
    }

    /** Generates the briefing if missing, then the pitch and strengths. @return null or the reason in French. */
    suspend fun prepareInterview(siren: String): String? {
        val app = mail.observeApplications().first().filter { it.siren == siren }.maxByOrNull { it.createdAt }
            ?: return "Aucune candidature pour cette entreprise."
        return try {
            val briefing =
                companies.getBriefing(app.campaignId, siren)?.markdown ?: briefings.generate(app.campaignId, siren)
            val letter = companies.getLetter(app.campaignId, siren, app.tone)
            val cv = cvs.observeDocuments().first().firstOrNull { it.isDefault }?.let { cvs.getParsed(it.id) }?.json
                ?.let { json.decodeFromString(CvParsed.serializer(), it) } ?: return "CV non analysé."
            val profile = profileText(cv)
            when (val outcome = prep.prepare(briefing, letter?.body.orEmpty(), profile, profile, app.campaignId)) {
                is AiOutcome.Success -> {
                    save(app.campaignId, siren, outcome.value)
                    null
                }

                is AiOutcome.Failure -> outcome.reason.userMessage()
            }
        } catch (e: ScoringStopped) {
            e.message
        }
    }

    private suspend fun save(campaignId: Long, siren: String, value: InterviewPrep) {
        val briefing = companies.getBriefing(campaignId, siren) ?: return
        val stored = Stored(value.pitch, value.strengths.map { StoredStrength(it.text, it.evidence) })
        companies.upsertBriefing(briefing.copy(interviewJson = json.encodeToString(Stored.serializer(), stored)))
    }

    private fun profileText(cv: CvParsed) = buildString {
        appendLine("Compétences : ${cv.skills.joinToString(", ")}")
        appendLine("Outils : ${cv.tools.joinToString(", ")}")
        appendLine("Qualités : ${cv.softSkills.joinToString(", ")}")
        appendLine("Langues : ${cv.languages.joinToString(", ")}")
        cv.experiences.forEach { appendLine("Expérience : ${it.title}, ${it.company}. ${it.description}") }
        cv.education.forEach { appendLine("Formation : ${it.degree}, ${it.school} ${it.year}") }
        cv.certifications.forEach { appendLine("Certification : $it") }
    }

    private fun ReplyEntity.toView() = ReplyView(
        id = id,
        receivedAt = receivedAt,
        from = fromAddress,
        classification = runCatching { ReplyClass.valueOf(classification) }.getOrDefault(ReplyClass.OTHER),
        summary = summary,
        excerpt = excerpt,
        interviewAt = interviewAt,
        interviewPlace = interviewPlace,
        interviewLink = interviewLink,
        draftReply = draftReply,
        handled = handled,
    )

    @Serializable
    private data class Stored(val pitch: String, val strengths: List<StoredStrength>)

    @Serializable
    private data class StoredStrength(val text: String, val evidence: String)

    private companion object {
        const val CALL_BACK_AFTER_MS = 7L * 24 * 3600 * 1000
        val HIDDEN = setOf(AppStatus.REJECTED, AppStatus.CANCELLED, AppStatus.QUEUED)
    }
}
