package io.github.lefsurgith.target.core.model.cv

/**
 * An imported CV PDF. The file itself is never modified: it is attached as-is (spec 2.2).
 *
 * @property storedFileName name of the private copy inside the app storage.
 * @property extractedText raw text extracted from the PDF, `null` until extraction ran.
 */
data class CvDocument(
    val id: Long = 0,
    val displayName: String,
    val storedFileName: String,
    val sizeBytes: Long,
    val importedAtEpochMillis: Long,
    val isDefault: Boolean,
    val extractedText: String?,
    val parseState: CvParseState,
)

enum class CvParseState {
    /** Imported, text not extracted yet. */
    IMPORTED,

    /** Text extracted, AI structuring not run (or failed). */
    TEXT_EXTRACTED,

    /** The PDF has no text layer (scanned image): the user must provide a text PDF. */
    NO_TEXT,

    /** Structured by AI, waiting for the user to review it. */
    PARSED,

    /** Reviewed and validated: the only state letters may be generated from (spec 2.2). */
    VALIDATED,
}
