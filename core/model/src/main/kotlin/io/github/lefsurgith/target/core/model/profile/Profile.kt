package io.github.lefsurgith.target.core.model.profile

import kotlinx.serialization.Serializable

/**
 * The candidate (spec 2.1). Single profile per install.
 *
 * [strengths] and [neverMention] are free text the letter generator must respect (spec 2.2).
 * [linkedinUrl] is only ever shown in the signature, never scraped.
 */
@Serializable
data class Profile(
    val firstName: String = "",
    val lastName: String = "",
    val phone: String = "",
    val displayEmail: String = "",
    val city: String = "",
    val hasDrivingLicence: Boolean = false,
    val hasVehicle: Boolean = false,
    val portfolioUrl: String = "",
    val linkedinUrl: String = "",
    val strengths: String = "",
    val neverMention: String = "",
    val signature: String = "",
) {
    val fullName: String get() = listOf(firstName.trim(), lastName.trim()).filter { it.isNotEmpty() }.joinToString(" ")

    /** Minimum needed to sign a letter and be called back. */
    val isComplete: Boolean
        get() = firstName.isNotBlank() && lastName.isNotBlank() && phone.isNotBlank() &&
            displayEmail.isNotBlank() && city.isNotBlank()
}
