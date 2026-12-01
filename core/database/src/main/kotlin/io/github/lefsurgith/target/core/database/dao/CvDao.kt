package io.github.lefsurgith.target.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import io.github.lefsurgith.target.core.database.entity.CvDocumentEntity
import io.github.lefsurgith.target.core.database.entity.CvParsedEntity
import io.github.lefsurgith.target.core.model.cv.CvParseState
import kotlinx.coroutines.flow.Flow

@Dao
interface CvDao {

    @Query("SELECT * FROM cv_document ORDER BY is_default DESC, imported_at DESC")
    fun observeDocuments(): Flow<List<CvDocumentEntity>>

    @Query("SELECT * FROM cv_document WHERE id = :id")
    suspend fun getDocument(id: Long): CvDocumentEntity?

    @Query("SELECT * FROM cv_document WHERE id = :id")
    fun observeDocument(id: Long): Flow<CvDocumentEntity?>

    @Query("SELECT COUNT(*) FROM cv_document")
    suspend fun countDocuments(): Int

    @Insert
    suspend fun insertDocument(document: CvDocumentEntity): Long

    @Query("UPDATE cv_document SET extracted_text = :text, parse_state = :state WHERE id = :id")
    suspend fun setExtractedText(id: Long, text: String?, state: CvParseState)

    @Query("UPDATE cv_document SET parse_state = :state WHERE id = :id")
    suspend fun setParseState(id: Long, state: CvParseState)

    @Query("UPDATE cv_document SET display_name = :name WHERE id = :id")
    suspend fun rename(id: Long, name: String)

    @Query("DELETE FROM cv_document WHERE id = :id")
    suspend fun deleteDocument(id: Long)

    @Query("UPDATE cv_document SET is_default = (id = :id)")
    suspend fun setDefault(id: Long)

    /** Keeps exactly one default CV when the default one is deleted. */
    @Transaction
    suspend fun deleteAndReassignDefault(id: Long) {
        val wasDefault = getDocument(id)?.isDefault == true
        deleteDocument(id)
        if (wasDefault) oldestDocumentId()?.let { setDefault(it) }
    }

    @Query("SELECT id FROM cv_document ORDER BY imported_at ASC LIMIT 1")
    suspend fun oldestDocumentId(): Long?

    @Query("SELECT * FROM cv_parsed WHERE cv_id = :cvId")
    fun observeParsed(cvId: Long): Flow<CvParsedEntity?>

    @Query("SELECT * FROM cv_parsed WHERE cv_id = :cvId")
    suspend fun getParsed(cvId: Long): CvParsedEntity?

    @Upsert
    suspend fun upsertParsed(parsed: CvParsedEntity)

    /** Saves an AI or user edit: any change invalidates a previous validation. */
    @Transaction
    suspend fun saveParsedDraft(parsed: CvParsedEntity) {
        upsertParsed(parsed.copy(validatedAt = null))
        setParseState(parsed.cvId, CvParseState.PARSED)
    }

    @Transaction
    suspend fun validateParsed(cvId: Long, json: String, at: Long) {
        val current = requireNotNull(getParsed(cvId)) { "Nothing to validate for CV $cvId" }
        upsertParsed(current.copy(json = json, updatedAt = at, validatedAt = at))
        setParseState(cvId, CvParseState.VALIDATED)
    }
}
