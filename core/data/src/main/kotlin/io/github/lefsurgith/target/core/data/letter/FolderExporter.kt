package io.github.lefsurgith.target.core.data.letter

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.documentfile.provider.DocumentFile
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.lefsurgith.target.core.data.referential.ReferentialRepository
import io.github.lefsurgith.target.core.database.dao.CompanyDao
import io.github.lefsurgith.target.core.database.dao.CvDao
import io.github.lefsurgith.target.core.database.dao.ProfileDao
import io.github.lefsurgith.target.core.database.entity.CompanyEntity
import io.github.lefsurgith.target.core.database.entity.LetterEntity
import io.github.lefsurgith.target.core.database.entity.asModel
import io.github.lefsurgith.target.core.documents.CvFileStore
import io.github.lefsurgith.target.core.documents.letter.DocxWriter
import io.github.lefsurgith.target.core.documents.letter.LetterLayout
import io.github.lefsurgith.target.core.documents.letter.PdfLetterWriter
import io.github.lefsurgith.target.core.documents.letter.PdfTextWriter
import io.github.lefsurgith.target.core.model.campaign.Campaign
import io.github.lefsurgith.target.core.model.campaign.EmployeeBand
import io.github.lefsurgith.target.core.model.profile.Profile
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

class ExportException(message: String) : Exception(message)

/**
 * Writes the company folder in the directory the user chose (spec 8):
 * `Target/<Campagne>/<Raison sociale> - <SIREN>/` with the letter (PDF and DOCX), the CV as is
 * and `fiche_entreprise.md`.
 */
@Singleton
class FolderExporter @Inject constructor(
    @ApplicationContext private val context: Context,
    private val companies: CompanyDao,
    private val profiles: ProfileDao,
    private val cvs: CvDao,
    private val cvFiles: CvFileStore,
    private val referential: ReferentialRepository,
) {
    private val store = PreferenceDataStoreFactory.create { context.preferencesDataStoreFile("folders") }

    val rootUri: Flow<Uri?> = store.data.map { prefs -> prefs[ROOT]?.let(Uri::parse) }

    /** Keeps access to the chosen directory across restarts. */
    suspend fun setRoot(uri: Uri) {
        context.contentResolver.takePersistableUriPermission(
            uri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
        )
        store.edit { it[ROOT] = uri.toString() }
    }

    suspend fun export(campaign: Campaign, letter: LetterEntity): Uri = withContext(Dispatchers.IO) {
        val root = rootUri.first()?.let { DocumentFile.fromTreeUri(context, it) }
            ?: throw ExportException("Choisissez d'abord le dossier où ranger les candidatures.")
        if (!root.canWrite()) {
            throw ExportException(
                "Le dossier choisi n'est plus accessible : choisissez-le à nouveau.",
            )
        }
        val company = requireNotNull(companies.get(letter.siren))
        val profile = profiles.get()?.asModel() ?: throw ExportException("Profil incomplet.")
        val folder = root.dir("Target").dir(safe(campaign.name)).dir(safe("${company.legalName} - ${company.siren}"))

        val layout = layout(profile, company, letter)
        val base = "Lettre de motivation - ${safe(company.legalName)}"
        folder.replaceFile("$base.pdf", "application/pdf") { PdfLetterWriter.write(layout, it) }
        folder.replaceFile(
            "$base.docx",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        ) { DocxWriter.write(layout, it) }

        val cvDoc =
            campaign.cvId?.let { cvs.getDocument(it) } ?: cvs.observeDocuments().first().firstOrNull { it.isDefault }
        if (cvDoc != null) {
            // The CV is attached as is, never modified (spec 2.2).
            folder.replaceFile("CV - ${safe(profile.fullName)}.pdf", "application/pdf") { out ->
                cvFiles.file(cvDoc.storedFileName).inputStream().use { it.copyTo(out) }
            }
        }
        val sheet = companySheet(campaign, company)
        folder.replaceFile("fiche_entreprise.md", "text/markdown") { out ->
            out.write(sheet.toByteArray(Charsets.UTF_8))
        }
        companies.getBriefing(letter.campaignId, letter.siren)?.markdown?.let { briefing ->
            folder.replaceFile("briefing.md", "text/markdown") { it.write(briefing.toByteArray(Charsets.UTF_8)) }
            folder.replaceFile("briefing.pdf", "application/pdf") { PdfTextWriter.write(briefing, it) }
        }
        companies.setFolder(letter.campaignId, letter.siren, folder.uri.toString())
        folder.uri
    }

    private suspend fun layout(profile: Profile, company: CompanyEntity, letter: LetterEntity) = LetterLayout(
        senderLines = listOfNotNull(
            profile.fullName,
            profile.city,
            profile.phone,
            profile.displayEmail,
            profile.portfolioUrl.takeIf(String::isNotBlank),
        ),
        recipientLines = recipient(company.siren, company.legalName),
        placeAndDate = LetterLayout.placeAndDate(profile.city, LocalDate.now()),
        subject = letter.subject,
        salutation = letter.salutation,
        paragraphs = LetterLayout.paragraphs(letter.body),
        signatureLines = (
            profile.signature.lines().filter(String::isNotBlank).ifEmpty { listOf(profile.fullName) } +
                listOfNotNull(profile.linkedinUrl.takeIf(String::isNotBlank))
            ),
    )

    /** The letter PDF, in memory, to attach to the mail (spec 7.2). */
    suspend fun letterPdf(letter: LetterEntity): Pair<String, ByteArray> = withContext(Dispatchers.IO) {
        val company = requireNotNull(companies.get(letter.siren))
        val profile = profiles.get()?.asModel() ?: throw ExportException("Profil incomplet.")
        val out = java.io.ByteArrayOutputStream()
        PdfLetterWriter.write(layout(profile, company, letter), out)
        "Lettre de motivation - ${safe(company.legalName)}.pdf" to out.toByteArray()
    }

    /** The CV as is (spec 2.2), or null when the file is missing. */
    suspend fun cvPdf(campaign: Campaign): Pair<String, ByteArray>? = withContext(Dispatchers.IO) {
        val profile = profiles.get()?.asModel() ?: return@withContext null
        val doc =
            campaign.cvId?.let { cvs.getDocument(it) } ?: cvs.observeDocuments().first().firstOrNull { it.isDefault }
        val file = doc?.let { cvFiles.file(it.storedFileName) }?.takeIf { it.exists() } ?: return@withContext null
        "CV - ${safe(profile.fullName)}.pdf" to file.readBytes()
    }

    /** The CV copied to the app cache, offered to a site's file field (spec 7.4); replaced at each use. */
    suspend fun cvFileForUpload(campaign: Campaign): java.io.File? = withContext(Dispatchers.IO) {
        val (name, bytes) = cvPdf(campaign) ?: return@withContext null
        val dir = java.io.File(context.cacheDir, "upload").apply {
            deleteRecursively()
            mkdirs()
        }
        java.io.File(dir, name).apply { writeBytes(bytes) }
    }

    /** `mail_envoye.eml` in the company folder, when the folder exists (spec 8). */
    suspend fun writeSentMail(folderUri: String?, eml: ByteArray) = withContext(Dispatchers.IO) {
        val folder =
            folderUri?.let {
                DocumentFile.fromTreeUri(context, Uri.parse(it))
                    ?: DocumentFile.fromSingleUri(context, Uri.parse(it))
            }
                ?: return@withContext
        runCatching { folder.replaceFile("mail_envoye.eml", "message/rfc822") { it.write(eml) } }
    }

    private suspend fun recipient(siren: String, legalName: String): List<String> {
        val named = companies.contacts(siren).firstOrNull { it.name != null }
        return if (named != null) {
            listOfNotNull(legalName, "À l'attention de ${named.name}", named.role)
        } else {
            listOf(legalName, "Service des ressources humaines")
        }
    }

    private suspend fun companySheet(campaign: Campaign, company: CompanyEntity): String {
        val score = companies.getScore(campaign.id, company.siren)
        val excerpts = companies.observeExcerpts(company.siren).first()
        val nafLabel = company.naf?.let { referential.nafByCode(it)?.label }
        return buildString {
            appendLine("# ${company.legalName}")
            appendLine()
            appendLine("- SIREN : ${company.siren}")
            appendLine("- Activité (NAF) : ${company.naf.orEmpty()} ${nafLabel.orEmpty()}".trimEnd())
            appendLine("- Effectif : ${EmployeeBand.fromCode(company.sizeBand)?.label ?: "inconnu"}")
            appendLine("- Site officiel : ${company.validatedSite ?: "aucun site validé"}")
            company.siteEvidenceUrl?.let { appendLine("- Preuve du site : $it") }
            appendLine("- Fiche du registre : https://annuaire-entreprises.data.gouv.fr/entreprise/${company.siren}")
            if (score != null) {
                appendLine()
                appendLine("## Score : ${score.score} / 100")
                appendLine()
                appendLine("Raisons (JSON) : ${score.reasonsJson}")
            }
            val contacts = companies.contacts(company.siren)
            if (contacts.isNotEmpty()) {
                appendLine()
                appendLine("## Contacts")
                contacts.forEach { c ->
                    appendLine(
                        "- Niveau ${c.level} : ${listOfNotNull(c.name, c.role, c.email).joinToString(", ").ifEmpty {
                            "aucune adresse"
                        }}" +
                            (c.sourceUrl?.let { " (source : $it)" } ?: "") + (c.note?.let { ". $it" } ?: ""),
                    )
                }
            }
            if (excerpts.isNotEmpty()) {
                appendLine()
                appendLine("## Sources")
                excerpts.forEach { appendLine("- ${it.url}") }
            }
        }
    }

    private fun DocumentFile.dir(name: String): DocumentFile =
        findFile(name)?.takeIf { it.isDirectory } ?: createDirectory(name)
            ?: throw ExportException("Impossible de créer le dossier $name.")

    private fun DocumentFile.replaceFile(name: String, mime: String, write: (java.io.OutputStream) -> Unit) {
        findFile(name)?.delete()
        val file = createFile(mime, name) ?: throw ExportException("Impossible de créer $name.")
        context.contentResolver.openOutputStream(file.uri)?.use(write)
            ?: throw ExportException("Écriture impossible : $name.")
    }

    companion object {
        private val ROOT = stringPreferencesKey("root_tree_uri")

        /** Characters forbidden in file names on common file systems. */
        internal fun safe(name: String): String =
            name.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), " ").replace(Regex("\\s+"), " ").trim().take(120)
    }
}
