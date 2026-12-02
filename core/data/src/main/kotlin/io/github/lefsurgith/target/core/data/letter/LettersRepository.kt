package io.github.lefsurgith.target.core.data.letter

import android.net.Uri
import io.github.lefsurgith.target.core.data.contact.ContactFinder
import io.github.lefsurgith.target.core.data.repository.CampaignRepository
import io.github.lefsurgith.target.core.data.search.RetryableSearchException
import io.github.lefsurgith.target.core.data.search.ScoringStopped
import io.github.lefsurgith.target.core.database.dao.CompanyDao
import io.github.lefsurgith.target.core.database.entity.LetterEntity
import io.github.lefsurgith.target.core.database.entity.asModel
import io.github.lefsurgith.target.core.model.campaign.Campaign
import io.github.lefsurgith.target.core.model.campaign.LetterTone
import io.github.lefsurgith.target.core.model.company.Company
import io.github.lefsurgith.target.core.model.letter.Letter
import io.github.lefsurgith.target.core.model.letter.LetterFact
import io.github.lefsurgith.target.core.model.letter.LetterStatus
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/** A selected company with its letters, one per generated tone. */
data class LetterItem(
    val campaign: Campaign,
    val company: Company,
    val letters: List<Letter>,
    val folderUri: String?,
    val briefing: String?,
    /** Best first. */
    val contacts: List<io.github.lefsurgith.target.core.model.contact.Contact> = emptyList(),
)

@Singleton
class LettersRepository @Inject constructor(
    private val companies: CompanyDao,
    private val campaigns: CampaignRepository,
    private val generator: LetterGenerator,
    private val exporter: FolderExporter,
    private val briefings: BriefingGenerator,
    private val contactFinder: ContactFinder,
) {
    private val json = Json { ignoreUnknownKeys = true }

    val folderRoot: Flow<Uri?> = exporter.rootUri

    val items: Flow<List<LetterItem>> =
        combine(
            companies.observeSelected(),
            companies.observeAllLetters(),
            campaigns.campaigns,
            companies.observeBriefings(),
            companies.observeAllContacts(),
        ) { selected, letters, campaignList, briefingList, contactList ->
            val contactsBySiren = contactList.groupBy { it.siren }
            val briefingByKey = briefingList.associateBy { it.campaignId to it.siren }
            val byCampaign = campaignList.associateBy { it.id }
            val lettersByKey = letters.groupBy { it.campaignId to it.siren }
            selected.mapNotNull { row ->
                val campaign = byCampaign[row.candidate.campaignId] ?: return@mapNotNull null
                val own = lettersByKey[campaign.id to row.candidate.siren].orEmpty()
                LetterItem(
                    campaign = campaign,
                    company = row.company.asModel(),
                    letters = own.sortedByDescending { it.generatedAt }.map { it.toModel() },
                    folderUri = own.firstNotNullOfOrNull { it.folderUri },
                    briefing = briefingByKey[campaign.id to row.candidate.siren]?.markdown,
                    contacts = contactsBySiren[row.candidate.siren].orEmpty().map {
                        with(ContactFinder) { it.toModel() }
                    },
                )
            }
        }

    /** @return null when generated, else a message for the user. */
    suspend fun generate(campaignId: Long, siren: String, tone: LetterTone): String? = try {
        // Contacts first: a named recruiter changes the salutation. Read once per company: the site
        // crawl is the slowest part of a letter.
        if (companies.contacts(siren).isEmpty()) runCatching { contactFinder.find(siren) }
        val letter = generator.generate(campaignId, siren, tone)
        if (letter.status ==
            LetterStatus.BLOCKED
        ) {
            "Lettre bloquée après ${letter.attempts} essais : voir les motifs."
        } else {
            null
        }
    } catch (e: ScoringStopped) {
        e.message
    } catch (e: RetryableSearchException) {
        "${e.message} Réessaie plus tard."
    }

    /**
     * The user's own version of a letter and its mail. The blocking checks run again.
     * @return the problems found; empty when the letter is ready to send.
     */
    suspend fun edit(campaignId: Long, siren: String, tone: LetterTone, body: String, emailBody: String): List<String> =
        generator.applyEdit(campaignId, siren, tone, body, emailBody)

    /** Generates or refreshes the briefing. @return null when done, else a message. */
    suspend fun briefing(campaignId: Long, siren: String): String? = try {
        briefings.generate(campaignId, siren)
        null
    } catch (e: ScoringStopped) {
        e.message
    } catch (e: RetryableSearchException) {
        "${e.message} Réessaie plus tard."
    }

    suspend fun setFolderRoot(uri: Uri) = exporter.setRoot(uri)

    /** Only READY letters are exported. */
    suspend fun export(campaignId: Long, siren: String, tone: LetterTone): String? {
        val letter = companies.getLetter(campaignId, siren, tone.name) ?: return "Aucune lettre à exporter."
        if (letter.status != LetterStatus.READY.name) return "Une lettre bloquée ne peut pas être exportée."
        val campaign = campaigns.get(campaignId) ?: return "Campagne introuvable."
        return try {
            exporter.export(campaign, letter)
            null
        } catch (e: ExportException) {
            e.message
        }
    }

    private fun LetterEntity.toModel() = Letter(
        campaignId = campaignId,
        siren = siren,
        tone = runCatching { LetterTone.valueOf(tone) }.getOrDefault(LetterTone.PRO_SOBRE),
        subject = subject,
        salutation = salutation,
        body = body,
        emailBody = emailBody,
        facts = json.decodeFromString(ListSerializer(LetterFact.serializer()), factsJson),
        status = runCatching { LetterStatus.valueOf(status) }.getOrDefault(LetterStatus.BLOCKED),
        blockReasons = json.decodeFromString(ListSerializer(String.serializer()), blockReasonsJson),
        attempts = attempts,
        generatedAtEpochMillis = generatedAt,
    )
}
