package io.github.lefsurgith.target.core.data.report

import android.content.Context
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.lefsurgith.target.core.data.referential.ReferentialRepository
import io.github.lefsurgith.target.core.data.repository.CampaignRepository
import io.github.lefsurgith.target.core.database.dao.CompanyDao
import io.github.lefsurgith.target.core.database.dao.MailDao
import io.github.lefsurgith.target.core.model.campaign.LetterTone
import io.github.lefsurgith.target.core.model.mail.ReplyClass
import io.github.lefsurgith.target.core.model.mail.SendSchedule
import io.github.lefsurgith.target.core.model.report.Dashboard
import io.github.lefsurgith.target.core.model.report.ReportRow
import io.github.lefsurgith.target.core.model.report.Reports
import java.io.IOException
import java.time.Instant
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

enum class ExportFormat(val mimeType: String, val extension: String) {
    CSV("text/csv", "csv"),
    XLSX("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "xlsx"),
}

/** Dashboard and tracking export (spec 8, L10 additions). */
@Singleton
class ReportRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val mail: MailDao,
    private val companies: CompanyDao,
    private val campaigns: CampaignRepository,
    private val referential: ReferentialRepository,
) {
    /** Every application that reached a decision (rejected and cancelled letters are not applications). */
    val rows: Flow<List<ReportRow>> = combine(
        mail.observeApplications(),
        mail.observeReplies(),
        companies.observeSelected(),
        campaigns.campaigns,
    ) { apps, replies, selected, campaignList ->
        val candidates = selected.associateBy { it.candidate.campaignId to it.candidate.siren }
        val names = campaignList.associate { it.id to it.name }
        val lastReply = replies.groupBy { it.applicationId }.mapValues { (_, list) -> list.maxBy { it.receivedAt } }
        apps.filter { it.status != "REJECTED" && it.status != "CANCELLED" }.sortedBy { it.createdAt }.map { a ->
            val row = candidates[a.campaignId to a.siren]
            val reply = lastReply[a.id]
            ReportRow(
                campaign = names[a.campaignId].orEmpty(),
                company = row?.company?.legalName ?: a.siren,
                siren = a.siren,
                city = row?.candidate?.city.orEmpty(),
                naf = row?.company?.naf.orEmpty(),
                contact = a.toEmail.orEmpty(),
                tone = runCatching { LetterTone.valueOf(a.tone) }.getOrDefault(LetterTone.PRO_SOBRE),
                status = STATUS_LABELS[a.status] ?: a.status,
                sentAt = a.sentAt?.let(::date).orEmpty(),
                followedUpAt = a.followedUpAt?.let(::date).orEmpty(),
                reply = reply?.let { runCatching { ReplyClass.valueOf(it.classification) }.getOrNull() },
                replySummary = reply?.summary.orEmpty(),
            )
        }
    }

    val dashboard: Flow<Dashboard> = rows.map { list ->
        val labels = list.map { it.naf.take(2) }.distinct().associateWith { division ->
            referential.nafByCode(division)?.label?.let { "$division $it" } ?: "NAF $division"
        }
        Reports.dashboard(list) { labels[it] ?: "NAF $it" }
    }

    /** Writes the export where the user chose (Storage Access Framework). @return null or the error in French. */
    suspend fun export(uri: Uri, format: ExportFormat): String? = withContext(Dispatchers.IO) {
        val list = rows.first()
        val bytes = when (format) {
            ExportFormat.CSV -> Reports.csv(list)
            ExportFormat.XLSX -> Reports.xlsx(list)
        }
        try {
            context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(bytes) }
                ?: return@withContext "Fichier inaccessible."
            null
        } catch (e: IOException) {
            "Écriture impossible (${e.javaClass.simpleName})."
        } catch (e: SecurityException) {
            "Accès refusé au fichier."
        }
    }

    private fun date(epochMillis: Long) = DAY.format(Instant.ofEpochMilli(epochMillis).atZone(SendSchedule.ZONE))

    companion object {
        private val DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy")
        val STATUS_LABELS = mapOf(
            "QUEUED" to "Programmée",
            "SENT" to "Envoyée",
            "FAILED" to "Échec d'envoi",
            "FOLDER_ONLY" to "Dossier seulement",
            "FORM_SUBMITTED" to "Formulaire envoyé",
            "FOLLOWED_UP" to "Relancée",
            "REPLIED_POSITIVE" to "Réponse positive",
            "REPLIED_INTERVIEW" to "Entretien",
            "REPLIED_NEGATIVE" to "Refus",
            "REPLIED_OPT_OUT" to "Opposition",
            "REPLIED_BOUNCE" to "Adresse invalide",
            "REPLIED_OTHER" to "Réponse à lire",
        )
    }
}
