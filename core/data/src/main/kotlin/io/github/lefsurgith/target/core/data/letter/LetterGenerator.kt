package io.github.lefsurgith.target.core.data.letter

import io.github.lefsurgith.target.core.ai.AiFailure
import io.github.lefsurgith.target.core.ai.AiOutcome
import io.github.lefsurgith.target.core.ai.letter.LetterExcerpt
import io.github.lefsurgith.target.core.ai.letter.LetterInput
import io.github.lefsurgith.target.core.ai.letter.LetterWritingService
import io.github.lefsurgith.target.core.ai.userMessage
import io.github.lefsurgith.target.core.data.contact.ContactFinder
import io.github.lefsurgith.target.core.data.referential.ReferentialRepository
import io.github.lefsurgith.target.core.data.repository.CampaignRepository
import io.github.lefsurgith.target.core.data.search.RetryableSearchException
import io.github.lefsurgith.target.core.data.search.ScoringStopped
import io.github.lefsurgith.target.core.database.dao.CompanyDao
import io.github.lefsurgith.target.core.database.dao.CvDao
import io.github.lefsurgith.target.core.database.dao.ProfileDao
import io.github.lefsurgith.target.core.database.entity.LetterEntity
import io.github.lefsurgith.target.core.database.entity.asModel
import io.github.lefsurgith.target.core.model.campaign.Campaign
import io.github.lefsurgith.target.core.model.campaign.LetterTone
import io.github.lefsurgith.target.core.model.company.ExcerptCategory
import io.github.lefsurgith.target.core.model.cv.CvParseState
import io.github.lefsurgith.target.core.model.cv.CvParsed
import io.github.lefsurgith.target.core.model.letter.Letter
import io.github.lefsurgith.target.core.model.letter.LetterChecks
import io.github.lefsurgith.target.core.model.letter.LetterFact
import io.github.lefsurgith.target.core.model.letter.LetterStatus
import io.github.lefsurgith.target.core.model.profile.Profile
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/**
 * Generates a letter, runs the blocking checks of spec 5.3 and regenerates up to twice with the
 * problems found; then the letter is READY, or BLOCKED with its reasons. Never sends anything.
 */
@Singleton
class LetterGenerator @Inject constructor(
    private val campaigns: CampaignRepository,
    private val companies: CompanyDao,
    private val cvs: CvDao,
    private val profiles: ProfileDao,
    private val referential: ReferentialRepository,
    private val writer: LetterWritingService,
    private val settings: LetterSettingsRepository,
) {
    private val json = Json { encodeDefaults = true }
    var clock: () -> Long = System::currentTimeMillis

    /** @throws ScoringStopped when the profile, CV or AI configuration is missing. */
    suspend fun generate(campaignId: Long, siren: String, tone: LetterTone): Letter {
        val campaign = requireNotNull(campaigns.get(campaignId)) { "Unknown campaign $campaignId" }
        val company = requireNotNull(companies.get(siren)) { "Unknown company $siren" }
        val profile = profiles.get()?.asModel()?.takeIf { it.isComplete }
            ?: throw ScoringStopped(
                "Complétez votre profil (nom, téléphone, email, ville) avant de générer une lettre.",
            )
        val cv = validatedCv(campaign)
        val excerpts = companies.observeExcerpts(siren).first().map {
            LetterExcerpt(
                it.id,
                runCatching {
                    ExcerptCategory.valueOf(it.category).label
                }.getOrDefault(it.category),
                it.url,
                it.text,
            )
        }
        if (excerpts.isEmpty()) {
            throw ScoringStopped(
                "Aucun extrait du site officiel pour ${company.legalName} : impossible d'écrire une lettre sourcée.",
            )
        }
        // Named salutation only with a published contact of certain gender (spec 5.2).
        val salutation = companies.contacts(siren).map { with(ContactFinder) { it.toModel() } }
            .firstOrNull { it.name != null && it.gender != null }?.salutation ?: LetterChecks.GENERIC_SALUTATION
        val job = (
            campaign.criteria.romeJobs.map {
                it.label.substringBefore(" /")
            } + campaign.criteria.freeJobTitles
            ).firstOrNull().orEmpty()
        val contract = campaign.criteria.contracts.firstOrNull()?.label.orEmpty()
        val subject = LetterChecks.subject(contract, job, profile.fullName)
        val blacklist = settings.current()
        val ctx = LetterChecks.Context(
            legalName = company.legalName,
            otherLegalNames = companies.otherLegalNames(siren),
            expectedSalutation = salutation,
            excerptIds = excerpts.map { it.id }.toSet(),
            campaign = campaign,
            blacklist = blacklist,
            candidateFullName = profile.fullName,
        )
        val baseInput = LetterInput(
            candidate = candidateText(profile, cv),
            campaign = campaignText(campaign),
            company = "Raison sociale exacte : ${company.legalName}\nNom d'usage : ${company.displayName}\n" +
                "Activité : ${company.naf?.let { referential.nafByCode(it)?.label } ?: company.naf.orEmpty()}",
            excerpts = excerpts,
            tone = tone,
            blacklist = blacklist,
        )

        var corrections = emptyList<String>()
        var last: Letter? = null
        for (attempt in 1..MAX_ATTEMPTS) {
            val draft = when (val outcome = writer.write(baseInput.copy(corrections = corrections), campaignId)) {
                is AiOutcome.Success -> outcome.value

                is AiOutcome.Failure -> {
                    stopOrRetry(outcome.reason)
                    corrections = listOf("Réponse inexploitable : ${outcome.reason.userMessage()}")
                    continue
                }
            }
            val letter = Letter(
                campaignId = campaignId,
                siren = siren,
                tone = tone,
                subject = subject,
                salutation = salutation,
                body = draft.body,
                emailBody = draft.emailBody,
                facts = draft.facts,
                status = LetterStatus.BLOCKED,
                blockReasons = emptyList(),
                attempts = attempt,
                generatedAtEpochMillis = clock(),
            )
            val problems = LetterChecks.check(letter, ctx).toMutableList()
            if (problems.isEmpty()) {
                when (val review = writer.review(baseInput, draft, campaignId)) {
                    is AiOutcome.Success -> problems += review.value.problems

                    is AiOutcome.Failure -> {
                        stopOrRetry(review.reason)
                        problems += "Relecture impossible : ${review.reason.userMessage()}"
                    }
                }
            }
            last = letter.copy(blockReasons = problems)
            if (problems.isEmpty()) return save(last.copy(status = LetterStatus.READY))
            corrections = problems
        }
        val blocked = (
            last ?: emptyLetter(
                campaignId,
                siren,
                tone,
                subject,
                salutation,
                corrections,
            )
            ).copy(status = LetterStatus.BLOCKED)
        return save(blocked)
    }

    /**
     * The user's own edit of a letter (spec 4.2 "haut = éditer"): the blocking checks run again; a
     * failing edit is saved as BLOCKED with its reasons.
     */
    suspend fun applyEdit(
        campaignId: Long,
        siren: String,
        tone: LetterTone,
        body: String,
        emailBody: String,
    ): List<String> {
        val stored = requireNotNull(companies.getLetter(campaignId, siren, tone.name)) { "No letter to edit" }
        val campaign = requireNotNull(campaigns.get(campaignId))
        val company = requireNotNull(companies.get(siren))
        val profile = profiles.get()?.asModel() ?: return listOf("Profil incomplet.")
        val facts = Json {
            ignoreUnknownKeys = true
        }.decodeFromString(ListSerializer(LetterFact.serializer()), stored.factsJson)
        val letter = Letter(
            campaignId, siren, tone, stored.subject, stored.salutation, body.trim(), emailBody.trim(), facts,
            LetterStatus.READY, emptyList(), stored.attempts, clock(),
        )
        val ctx = LetterChecks.Context(
            legalName = company.legalName,
            otherLegalNames = companies.otherLegalNames(siren),
            expectedSalutation = stored.salutation,
            excerptIds = companies.observeExcerpts(siren).first().map { it.id }.toSet(),
            campaign = campaign,
            blacklist = settings.current(),
            candidateFullName = profile.fullName,
        )
        val problems = LetterChecks.check(letter, ctx)
        save(
            letter.copy(
                status = if (problems.isEmpty()) LetterStatus.READY else LetterStatus.BLOCKED,
                blockReasons = problems,
            ),
        )
        return problems
    }

    private fun stopOrRetry(reason: AiFailure) {
        when (reason) {
            is AiFailure.NotConfigured -> throw ScoringStopped(reason.userMessage())
            is AiFailure.Provider -> if (reason.error.retryable) throw RetryableSearchException(reason.userMessage())
            is AiFailure.InvalidOutput -> Unit
        }
    }

    private suspend fun save(letter: Letter): Letter {
        companies.upsertLetter(
            LetterEntity(
                campaignId = letter.campaignId,
                siren = letter.siren,
                tone = letter.tone.name,
                subject = letter.subject,
                salutation = letter.salutation,
                body = letter.body,
                emailBody = letter.emailBody,
                factsJson = json.encodeToString(ListSerializer(LetterFact.serializer()), letter.facts),
                status = letter.status.name,
                blockReasonsJson = json.encodeToString(ListSerializer(String.serializer()), letter.blockReasons),
                attempts = letter.attempts,
                generatedAt = letter.generatedAtEpochMillis,
            ),
        )
        return letter
    }

    private fun emptyLetter(
        campaignId: Long,
        siren: String,
        tone: LetterTone,
        subject: String,
        salutation: String,
        reasons: List<String>,
    ) = Letter(
        campaignId, siren, tone, subject, salutation, "", "", emptyList(), LetterStatus.BLOCKED, reasons,
        MAX_ATTEMPTS, clock(),
    )

    private suspend fun validatedCv(campaign: Campaign): CvParsed {
        val doc =
            campaign.cvId?.let { cvs.getDocument(it) } ?: cvs.observeDocuments().first().firstOrNull { it.isDefault }
        val parsed = doc?.takeIf { it.parseState == CvParseState.VALIDATED }?.let { cvs.getParsed(it.id) }
        return parsed?.json?.let { Json { ignoreUnknownKeys = true }.decodeFromString(CvParsed.serializer(), it) }
            ?: throw ScoringStopped("Validez un CV dans Profil avant de générer une lettre.")
    }

    /** The only facts about the candidate a letter may use (spec 5.2). */
    private fun candidateText(profile: Profile, cv: CvParsed): String = buildString {
        appendLine("Nom : ${profile.fullName}, ${profile.city}")
        appendLine(
            "Permis : ${if (profile.hasDrivingLicence) "oui" else "non"}, véhicule : ${if (profile.hasVehicle) "oui" else "non"}",
        )
        appendLine("Compétences : ${cv.skills.joinToString(", ")}")
        appendLine("Outils : ${cv.tools.joinToString(", ")}")
        if (cv.softSkills.isNotEmpty()) appendLine("Qualités : ${cv.softSkills.joinToString(", ")}")
        appendLine("Expériences :")
        cv.experiences.forEach { e ->
            appendLine(
                "- ${e.title}, ${e.company} (${listOf(
                    e.start,
                    e.end,
                ).filter(String::isNotBlank).joinToString(" - ")}) : ${e.description}",
            )
        }
        appendLine("Formation : " + cv.education.joinToString(" ; ") { "${it.degree}, ${it.school} ${it.year}".trim() })
        if (cv.certifications.isNotEmpty()) appendLine("Certifications : ${cv.certifications.joinToString(", ")}")
        if (cv.languages.isNotEmpty()) appendLine("Langues : ${cv.languages.joinToString(", ")}")
        if (profile.strengths.isNotBlank()) appendLine("Points forts à mettre en avant : ${profile.strengths}")
        if (profile.neverMention.isNotBlank()) appendLine("À ne jamais mentionner : ${profile.neverMention}")
    }.trim()

    private fun campaignText(campaign: Campaign): String {
        val c = campaign.criteria
        return buildString {
            appendLine("Contrat : ${c.contracts.joinToString(", ") { it.label }}")
            if (c.alternanceRhythm.isNotBlank()) appendLine("Rythme : ${c.alternanceRhythm}")
            c.startDate.takeIf(String::isNotBlank)?.let {
                appendLine("Date de début : ${LetterChecks.frenchMonthYear(LocalDate.parse(it))}")
            }
            c.durationMonths?.let { appendLine("Durée : $it mois") }
            appendLine("Poste visé : " + (c.romeJobs.map { it.label } + c.freeJobTitles).joinToString(" ; "))
        }.trim()
    }

    companion object {
        /** First attempt plus two regenerations (spec 5.3). */
        const val MAX_ATTEMPTS = 3
    }
}
