package io.github.lefsurgith.target.core.model.company

/** Where a company logo lives in the app's private files: shared by the store and the UI. */
object CompanyLogos {
    const val DIR = "logos"

    fun fileName(siren: String) = "$siren.png"
}
