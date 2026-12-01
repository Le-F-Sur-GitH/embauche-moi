package io.github.lefsurgith.target.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import io.github.lefsurgith.target.core.model.profile.Profile

/** Single row (id = [SINGLETON_ID]): Target has one candidate per install. */
@Entity(tableName = "profile")
data class ProfileEntity(
    @PrimaryKey val id: Int = SINGLETON_ID,
    @ColumnInfo(name = "first_name") val firstName: String,
    @ColumnInfo(name = "last_name") val lastName: String,
    val phone: String,
    @ColumnInfo(name = "display_email") val displayEmail: String,
    val city: String,
    @ColumnInfo(name = "has_driving_licence") val hasDrivingLicence: Boolean,
    @ColumnInfo(name = "has_vehicle") val hasVehicle: Boolean,
    @ColumnInfo(name = "portfolio_url") val portfolioUrl: String,
    @ColumnInfo(name = "linkedin_url") val linkedinUrl: String,
    val strengths: String,
    @ColumnInfo(name = "never_mention") val neverMention: String,
    val signature: String,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
) {
    companion object {
        const val SINGLETON_ID = 1
    }
}

fun ProfileEntity.asModel() = Profile(
    firstName = firstName,
    lastName = lastName,
    phone = phone,
    displayEmail = displayEmail,
    city = city,
    hasDrivingLicence = hasDrivingLicence,
    hasVehicle = hasVehicle,
    portfolioUrl = portfolioUrl,
    linkedinUrl = linkedinUrl,
    strengths = strengths,
    neverMention = neverMention,
    signature = signature,
)

fun Profile.asEntity(updatedAt: Long) = ProfileEntity(
    firstName = firstName.trim(),
    lastName = lastName.trim(),
    phone = phone.trim(),
    displayEmail = displayEmail.trim(),
    city = city.trim(),
    hasDrivingLicence = hasDrivingLicence,
    hasVehicle = hasVehicle,
    portfolioUrl = portfolioUrl.trim(),
    linkedinUrl = linkedinUrl.trim(),
    strengths = strengths.trim(),
    neverMention = neverMention.trim(),
    signature = signature.trim(),
    updatedAt = updatedAt,
)
