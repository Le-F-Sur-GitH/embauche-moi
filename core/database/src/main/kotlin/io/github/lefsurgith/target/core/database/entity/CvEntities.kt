package io.github.lefsurgith.target.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey
import io.github.lefsurgith.target.core.model.cv.CvDocument
import io.github.lefsurgith.target.core.model.cv.CvParseState

@Entity(tableName = "cv_document")
data class CvDocumentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "display_name") val displayName: String,
    @ColumnInfo(name = "stored_file_name") val storedFileName: String,
    @ColumnInfo(name = "size_bytes") val sizeBytes: Long,
    @ColumnInfo(name = "imported_at") val importedAt: Long,
    @ColumnInfo(name = "is_default") val isDefault: Boolean,
    @ColumnInfo(name = "extracted_text") val extractedText: String?,
    @ColumnInfo(name = "parse_state") val parseState: CvParseState,
)

/**
 * Structured CV as JSON (serialized `CvParsed`). One row per CV document.
 * [validatedAt] is set only by an explicit user validation (spec 2.2).
 */
@Entity(
    tableName = "cv_parsed",
    foreignKeys = [
        ForeignKey(
            entity = CvDocumentEntity::class,
            parentColumns = ["id"],
            childColumns = ["cv_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class CvParsedEntity(
    @PrimaryKey @ColumnInfo(name = "cv_id") val cvId: Long,
    val json: String,
    @ColumnInfo(name = "model_used") val modelUsed: String?,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "validated_at") val validatedAt: Long?,
)

fun CvDocumentEntity.asModel() = CvDocument(
    id = id,
    displayName = displayName,
    storedFileName = storedFileName,
    sizeBytes = sizeBytes,
    importedAtEpochMillis = importedAt,
    isDefault = isDefault,
    extractedText = extractedText,
    parseState = parseState,
)
