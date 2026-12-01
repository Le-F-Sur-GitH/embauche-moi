package io.github.lefsurgith.target.core.data.letter

import io.github.lefsurgith.target.core.ai.AiOutcome
import io.github.lefsurgith.target.core.ai.letter.BriefingService
import io.github.lefsurgith.target.core.ai.letter.LetterExcerpt
import io.github.lefsurgith.target.core.ai.userMessage
import io.github.lefsurgith.target.core.data.referential.ReferentialRepository
import io.github.lefsurgith.target.core.data.search.ScoringStopped
import io.github.lefsurgith.target.core.database.dao.CompanyDao
import io.github.lefsurgith.target.core.database.dao.CvDao
import io.github.lefsurgith.target.core.database.entity.BriefingEntity
import io.github.lefsurgith.target.core.model.campaign.EmployeeBand
import io.github.lefsurgith.target.core.model.company.ExcerptCategory
import io.github.lefsurgith.target.core.model.company.SourcedReason
import io.github.lefsurgith.target.core.model.cv.CvParsed
import io.github.lefsurgith.target.core.network.source.RechercheEntreprisesClient
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/**
 * Company briefing readable in 30 seconds (spec 7.8): AI summary of the collected excerpts, plus
 * what the app knows for sure (register data, score reasons, what the letter says, directors).
 * Every fact keeps its source. Regenerable before an interview.
 */
@Singleton
class BriefingGenerator @Inject constructor(
    private val companies: CompanyDao,
    private val cvs: CvDao,
    private val referential: ReferentialRepository,
    private val service: BriefingService,
    private val registry: RechercheEntreprisesClient,
) {
    private val json = Json { ignoreUnknownKeys = true }
    var clock: () -> Long = System::currentTimeMillis

    /** @return the Markdown, also stored for the app and the folder export. */
    suspend fun generate(campaignId: Long, siren: String): String {
        val company = requireNotNull(companies.get(siren))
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
        if (excerpts.isEmpty()) throw ScoringStopped("Aucun extrait du site officiel : briefing impossible.")
        val cv = cvs.observeDocuments().first().firstOrNull { it.isDefault }?.let { cvs.getParsed(it.id) }?.json
            ?.let { json.decodeFromString(CvParsed.serializer(), it) } ?: CvParsed()
        val nafLabel = company.naf?.let { referential.nafByCode(it)?.label }
        val content = when (
            val outcome = service.generate(
                company = "Raison sociale : ${company.legalName}\nActivité : ${nafLabel ?: company.naf.orEmpty()}",
                excerpts = excerpts,
                candidate = "Compétences : ${cv.skills.joinToString()}\nOutils : ${cv.tools.joinToString()}\n" +
                    "Expériences : ${cv.experiences.joinToString(" ; ") { "${it.title}, ${it.company}" }}",
                campaignId = campaignId,
            )
        ) {
            is AiOutcome.Success -> outcome.value
            is AiOutcome.Failure -> throw ScoringStopped(outcome.reason.userMessage())
        }
        val score = companies.getScore(campaignId, siren)
        val reasons = score?.reasonsJson?.let {
            json.decodeFromString(ListSerializer(SourcedReason.serializer()), it)
        }.orEmpty()
        val letter = companies.observeLetters(campaignId, siren).first().firstOrNull { it.status == "READY" }
        val directors = try {
            registry.directors(siren)
        } catch (_: IOException) {
            emptyList()
        }
        val candidate = companies.observeCandidate(campaignId, siren).first()

        val markdown = buildString {
            appendLine("# ${company.legalName}")
            appendLine()
            appendLine("**En 1 phrase** : ${content.oneSentence}")
            appendLine()
            appendLine("## Chiffres clés")
            appendLine("- Effectif : ${EmployeeBand.fromCode(company.sizeBand)?.label ?: "inconnu"}")
            appendLine("- Ville : ${candidate?.city ?: "inconnue"}")
            company.creationDate?.let { appendLine("- Création : $it") }
            appendLine("- Activité (NAF) : ${company.naf.orEmpty()} ${nafLabel.orEmpty()}".trimEnd())
            appendLine("- Chiffre d'affaires : non publié dans les sources gratuites utilisées")
            appendLine()
            appendLine("## Activité, clients, produits")
            content.activity.forEach { appendLine("- $it") }
            appendLine()
            appendLine("## Pourquoi je l'ai ciblée")
            if (reasons.isEmpty()) appendLine("- (pas de note enregistrée)")
            reasons.forEach { appendLine("- ${it.text} (source : ${it.sourceUrl})") }
            appendLine()
            appendLine("## Ce que j'ai écrit dans ma lettre")
            if (letter == null) {
                appendLine("- Pas encore de lettre prête.")
            } else {
                letter.body.split(Regex("\\n\\s*\\n")).map { it.trim() }.filter(String::isNotEmpty).take(3)
                    .forEach { appendLine("- ${it.substringBefore(". ").take(200)}.") }
                appendLine("- Lettre complète : Lettre de motivation - ${FolderExporter.safe(company.legalName)}.pdf")
            }
            appendLine()
            appendLine("## Envoi")
            appendLine("- Pas encore envoyée (contact, date d'envoi et relance apparaîtront ici).")
            appendLine()
            appendLine("## Actualités récentes")
            if (content.news.isEmpty()) appendLine("- Aucune actualité dans les pages lues.")
            content.news.forEach { appendLine("- ${it.text} (source : ${it.sourceUrl})") }
            appendLine()
            appendLine("## Outils et technologies repérés")
            appendLine(if (content.stack.isEmpty()) "- Aucun cité." else "- " + content.stack.joinToString(", "))
            appendLine()
            appendLine("## Questions qu'ils pourraient me poser")
            content.likelyQuestions.forEach { (q, a) -> appendLine("- $q Angle : $a") }
            appendLine()
            appendLine("## Questions à leur poser")
            content.questionsToAsk.forEach { appendLine("- $it") }
            appendLine()
            appendLine("## Dirigeants (données publiques)")
            if (directors.isEmpty()) appendLine("- Non disponibles.")
            directors.forEach { appendLine("- $it") }
            appendLine()
            appendLine("## Sources")
            appendLine("- Registre : https://annuaire-entreprises.data.gouv.fr/entreprise/$siren")
            excerpts.forEach { appendLine("- ${it.category} : ${it.url}") }
        }.replace("—", "-")
        companies.upsertBriefing(BriefingEntity(campaignId, siren, markdown, clock()))
        return markdown
    }
}
