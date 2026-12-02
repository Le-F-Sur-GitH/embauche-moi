package io.github.lefsurgith.target.core.data.mail

import io.github.lefsurgith.target.core.data.contact.ContactFinder
import io.github.lefsurgith.target.core.data.contact.ContactSettingsRepository
import io.github.lefsurgith.target.core.data.letter.LetterGenerator
import io.github.lefsurgith.target.core.data.repository.CampaignRepository
import io.github.lefsurgith.target.core.database.dao.CompanyDao
import io.github.lefsurgith.target.core.database.dao.MailDao
import io.github.lefsurgith.target.core.database.entity.LetterEntity
import io.github.lefsurgith.target.core.database.entity.asModel
import io.github.lefsurgith.target.core.model.campaign.LetterTone
import io.github.lefsurgith.target.core.model.contact.Contact
import io.github.lefsurgith.target.core.model.contact.ContactLevel
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first

/** One card of the letter swipe. */
data class LetterCard(
    val campaignId: Long,
    val campaignName: String,
    val siren: String,
    val legalName: String,
    val contact: Contact?,
    val tone: LetterTone,
    val subject: String,
    val salutation: String,
    val body: String,
    val emailBody: String,
    val attachments: List<String>,
    /** Contact or careers form of the validated site, when there is one. */
    val formUrl: String? = null,
) {
    val canSend: Boolean get() = contact?.email != null
}

/** An application as shown in the Envoi tab. */
data class OutboxItem(
    val id: Long,
    val legalName: String,
    val status: String,
    val toEmail: String?,
    val scheduledAt: Long?,
    val sentAt: Long?,
    val error: String?,
)

@Singleton
class OutboxRepository @Inject constructor(
    private val companies: CompanyDao,
    private val mail: MailDao,
    private val campaigns: CampaignRepository,
    private val outbox: Outbox,
    private val generator: LetterGenerator,
    private val contactSettings: ContactSettingsRepository,
    private val folders: io.github.lefsurgith.target.core.data.letter.FolderExporter,
    private val profiles: io.github.lefsurgith.target.core.data.repository.ProfileRepository,
    val settings: OutboxSettings,
) {
    /** Ready letters of selected companies without an application yet, newest first. */
    val deck: Flow<List<LetterCard>> = combine(
        companies.observeSelected(),
        companies.observeAllLetters(),
        companies.observeAllContacts(),
        mail.observeApplications(),
        combine(campaigns.campaigns, contactSettings.allowDeduced) { c, a -> c to a },
    ) { selected, letters, contacts, applications, (campaignList, allowC) ->
        val decided = applications.map { it.campaignId to it.siren }.toSet()
        val byCampaign = campaignList.associateBy { it.id }
        val letterByKey = letters.filter { it.status == "READY" }.groupBy { it.campaignId to it.siren }
        val contactsBySiren = contacts.groupBy { it.siren }
        selected.mapNotNull { row ->
            val key = row.candidate.campaignId to row.candidate.siren
            if (key in decided) return@mapNotNull null
            val letter = letterByKey[key]?.maxByOrNull { it.generatedAt } ?: return@mapNotNull null
            val campaign = byCampaign[key.first] ?: return@mapNotNull null
            val contact = with(ContactFinder) { contactsBySiren[row.candidate.siren].orEmpty().map { it.toModel() } }
                .firstOrNull { it.email != null && (it.level.sendable || (it.level == ContactLevel.C && allowC)) }
            val form = contactsBySiren[row.candidate.siren].orEmpty().firstOrNull { it.kind == "FORM" }?.sourceUrl
            card(campaign.name, row.company.legalName, letter, contact).copy(formUrl = form)
        }
    }

    /** Letters of the chosen companies: how many are written out of how many (nothing sent yet). */
    val writing: Flow<Pair<Int, Int>> =
        combine(companies.observeSelected(), companies.observeAllLetters(), mail.observeApplications()) {
                selected,
                letters,
                apps,
            ->
            val decided = apps.map { it.campaignId to it.siren }.toSet()
            val written = letters.map { it.campaignId to it.siren }.toSet()
            val waiting = selected.map { it.candidate.campaignId to it.candidate.siren }.filter { it !in decided }
            waiting.count { it in written } to waiting.size
        }

    val items: Flow<List<OutboxItem>> =
        combine(mail.observeApplications(), companies.observeSelected()) { apps, selected ->
            val names = selected.associate { it.candidate.siren to it.company.legalName }
            apps.map {
                OutboxItem(
                    it.id,
                    names[it.siren] ?: it.siren,
                    it.status,
                    it.toEmail,
                    it.scheduledAt,
                    it.sentAt,
                    it.error,
                )
            }
        }

    suspend fun send(card: LetterCard): String? = outbox.queue(card.campaignId, card.siren, card.tone.name)

    /** Mail and attachments for the user's own mail app (Yahoo Mail). */
    suspend fun prepareManual(card: LetterCard): ManualPrep =
        outbox.manualMail(card.campaignId, card.siren, card.tone.name)

    suspend fun manualSent(card: LetterCard, mail: ManualMail) =
        outbox.manualSent(card.campaignId, card.siren, card.tone.name, mail)

    suspend fun reject(card: LetterCard) = outbox.reject(card.campaignId, card.siren, card.tone.name)

    suspend fun folderOnly(card: LetterCard) = outbox.folderOnly(card.campaignId, card.siren, card.tone.name)

    suspend fun edit(card: LetterCard, body: String, emailBody: String): List<String> =
        generator.applyEdit(card.campaignId, card.siren, card.tone, body, emailBody)

    suspend fun cancel(applicationId: Long) = outbox.cancel(applicationId)

    suspend fun formSubmitted(campaignId: Long, siren: String, tone: String): String? =
        outbox.formSubmitted(campaignId, siren, tone)

    suspend fun cvForUpload(campaignId: Long): java.io.File? = campaigns.get(campaignId)?.let {
        folders.cvFileForUpload(it)
    }

    suspend fun formValues(context: FormContext): io.github.lefsurgith.target.core.model.form.FormValues {
        val p = profiles.profile.first()
        return io.github.lefsurgith.target.core.model.form.FormValues(
            p.firstName,
            p.lastName,
            p.displayEmail,
            p.phone,
            context.subject,
            context.message,
        )
    }

    /** Everything the form page needs, read again from the database. */
    suspend fun formContext(campaignId: Long, siren: String, tone: String): FormContext? {
        val letter = companies.getLetter(campaignId, siren, tone) ?: return null
        val company = companies.get(siren) ?: return null
        val form =
            companies.contacts(siren).firstOrNull { it.kind == "FORM" }?.sourceUrl ?: company.validatedSite
                ?: return null
        return FormContext(
            company.legalName,
            form,
            company.validatedSite,
            letter.subject,
            letter.salutation + "\n\n" + letter.emailBody,
        )
    }

    suspend fun setPaused(paused: Boolean) {
        settings.setPaused(paused)
        if (!paused) outbox.scheduleWork(0)
    }

    private fun card(campaignName: String, legalName: String, letter: LetterEntity, contact: Contact?) = LetterCard(
        campaignId = letter.campaignId,
        campaignName = campaignName,
        siren = letter.siren,
        legalName = legalName,
        contact = contact,
        tone = runCatching { LetterTone.valueOf(letter.tone) }.getOrDefault(LetterTone.PRO_SOBRE),
        subject = letter.subject,
        salutation = letter.salutation,
        body = letter.body,
        emailBody = letter.emailBody,
        attachments = listOf("Lettre de motivation - $legalName.pdf", "CV.pdf"),
    )
}

data class FormContext(
    val legalName: String,
    val url: String,
    val validatedSite: String?,
    val subject: String,
    val message: String,
)
