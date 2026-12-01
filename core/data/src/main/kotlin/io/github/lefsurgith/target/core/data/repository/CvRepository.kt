package io.github.lefsurgith.target.core.data.repository

import android.net.Uri
import io.github.lefsurgith.target.core.ai.AiOutcome
import io.github.lefsurgith.target.core.ai.cv.CvGroundingCheck
import io.github.lefsurgith.target.core.ai.cv.CvParsingService
import io.github.lefsurgith.target.core.ai.userMessage
import io.github.lefsurgith.target.core.database.dao.CvDao
import io.github.lefsurgith.target.core.database.entity.CvDocumentEntity
import io.github.lefsurgith.target.core.database.entity.CvParsedEntity
import io.github.lefsurgith.target.core.database.entity.asModel
import io.github.lefsurgith.target.core.documents.CvFileStore
import io.github.lefsurgith.target.core.documents.CvImportException
import io.github.lefsurgith.target.core.documents.PdfText
import io.github.lefsurgith.target.core.documents.PdfTextExtractor
import io.github.lefsurgith.target.core.model.cv.CvDocument
import io.github.lefsurgith.target.core.model.cv.CvParseState
import io.github.lefsurgith.target.core.model.cv.CvParsed
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

/** What the review screen shows (spec 2.2, "écran de vérification"). */
data class CvReview(
    val document: CvDocument,
    val parsed: CvParsed?,
    val validated: Boolean,
    val warnings: List<CvGroundingCheck.Warning>,
)

sealed interface CvActionResult {
    data class Success(val cvId: Long) : CvActionResult

    data class Failure(val message: String) : CvActionResult
}

@Singleton
class CvRepository @Inject constructor(
    private val dao: CvDao,
    private val files: CvFileStore,
    private val extractor: PdfTextExtractor,
    private val parser: CvParsingService,
) {
    private val json = Json { encodeDefaults = true }
    private val lenientJson = Json { ignoreUnknownKeys = true }

    val documents: Flow<List<CvDocument>> = dao.observeDocuments().map { list -> list.map { it.asModel() } }

    fun review(cvId: Long): Flow<CvReview?> = combine(dao.observeDocument(cvId), dao.observeParsed(cvId)) {
            doc,
            parsed,
        ->
        doc ?: return@combine null
        val model = parsed?.let { decode(it.json) }
        CvReview(
            document = doc.asModel(),
            parsed = model,
            validated = parsed?.validatedAt != null,
            warnings = if (model != null && doc.extractedText != null) {
                CvGroundingCheck.check(model, doc.extractedText!!)
            } else {
                emptyList()
            },
        )
    }

    /** Copies the PDF, then extracts its text. The CV is kept even if extraction fails. */
    suspend fun import(uri: Uri): CvActionResult {
        val stored = try {
            files.import(uri)
        } catch (e: CvImportException) {
            return CvActionResult.Failure(e.message.orEmpty())
        } catch (_: IOException) {
            return CvActionResult.Failure("Import impossible.")
        } catch (_: SecurityException) {
            return CvActionResult.Failure("Accès au fichier refusé.")
        }
        val id = dao.insertDocument(
            CvDocumentEntity(
                displayName = stored.displayName,
                storedFileName = stored.storedFileName,
                sizeBytes = stored.sizeBytes,
                importedAt = System.currentTimeMillis(),
                isDefault = dao.countDocuments() == 0,
                extractedText = null,
                parseState = CvParseState.IMPORTED,
            ),
        )
        return extractText(id)
    }

    suspend fun extractText(cvId: Long): CvActionResult {
        val doc = dao.getDocument(cvId) ?: return CvActionResult.Failure("CV introuvable.")
        return when (val result = extractor.extract(files.file(doc.storedFileName))) {
            is PdfText.Extracted -> {
                dao.setExtractedText(cvId, result.text, CvParseState.TEXT_EXTRACTED)
                CvActionResult.Success(cvId)
            }

            is PdfText.NoText -> {
                dao.setExtractedText(cvId, null, CvParseState.NO_TEXT)
                CvActionResult.Failure(
                    "Ce PDF ne contient pas de texte (document scanné ?). Exportez votre CV en PDF depuis votre traitement de texte.",
                )
            }

            PdfText.PasswordProtected -> CvActionResult.Failure("Ce PDF est protégé par un mot de passe.")

            is PdfText.Unreadable -> CvActionResult.Failure("PDF illisible.")
        }
    }

    /** Runs the AI structuring. Replaces any previous draft and resets validation. */
    suspend fun analyze(cvId: Long): CvActionResult {
        val doc = dao.getDocument(cvId) ?: return CvActionResult.Failure("CV introuvable.")
        val text = doc.extractedText ?: return CvActionResult.Failure("Le texte du CV n'a pas pu être lu.")
        if (text.length > CvParsingService.MAX_CV_CHARS) {
            return CvActionResult.Failure("CV trop long pour être analysé.")
        }
        return when (val outcome = parser.parse(text)) {
            is AiOutcome.Success -> {
                dao.saveParsedDraft(
                    CvParsedEntity(
                        cvId = cvId,
                        json = json.encodeToString(CvParsed.serializer(), outcome.value),
                        modelUsed = "${outcome.model.provider.name}/${outcome.model.model}",
                        updatedAt = System.currentTimeMillis(),
                        validatedAt = null,
                    ),
                )
                CvActionResult.Success(cvId)
            }

            is AiOutcome.Failure -> CvActionResult.Failure(outcome.reason.userMessage())
        }
    }

    suspend fun saveDraft(cvId: Long, parsed: CvParsed) {
        val current = dao.getParsed(cvId)
        dao.saveParsedDraft(
            CvParsedEntity(
                cvId = cvId,
                json = json.encodeToString(CvParsed.serializer(), parsed.normalized()),
                modelUsed = current?.modelUsed,
                updatedAt = System.currentTimeMillis(),
                validatedAt = null,
            ),
        )
    }

    /** Explicit user validation: from now on letters may use this CV (spec 2.2). */
    suspend fun validate(cvId: Long, parsed: CvParsed) {
        val normalized = parsed.normalized()
        require(!normalized.isEmpty) { "Cannot validate an empty CV" }
        if (dao.getParsed(cvId) == null) saveDraft(cvId, normalized)
        dao.validateParsed(cvId, json.encodeToString(CvParsed.serializer(), normalized), System.currentTimeMillis())
    }

    suspend fun setDefault(cvId: Long) = dao.setDefault(cvId)

    suspend fun rename(cvId: Long, name: String) {
        name.trim().takeIf(String::isNotEmpty)?.let { dao.rename(cvId, it) }
    }

    suspend fun delete(cvId: Long) {
        val doc = dao.getDocument(cvId) ?: return
        dao.deleteAndReassignDefault(cvId)
        files.delete(doc.storedFileName)
    }

    private fun decode(raw: String): CvParsed? = runCatching {
        lenientJson.decodeFromString(CvParsed.serializer(), raw)
    }.getOrNull()
}
