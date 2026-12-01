package io.github.lefsurgith.target.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import io.github.lefsurgith.target.core.model.company.CandidateStatus
import io.github.lefsurgith.target.core.model.company.Company
import io.github.lefsurgith.target.core.model.company.Establishment

/** Legal unit, shared by every campaign (spec 9.3: `Company`, SIREN as key). */
@Entity(tableName = "company")
data class CompanyEntity(
    @PrimaryKey val siren: String,
    @ColumnInfo(name = "legal_name") val legalName: String,
    @ColumnInfo(name = "display_name") val displayName: String,
    val naf: String?,
    @ColumnInfo(name = "size_band") val sizeBand: String?,
    @ColumnInfo(name = "legal_form") val legalForm: String?,
    @ColumnInfo(name = "is_association") val isAssociation: Boolean,
    @ColumnInfo(name = "is_public") val isPublic: Boolean,
    val active: Boolean,
    @ColumnInfo(name = "creation_date") val creationDate: String?,
    @ColumnInfo(name = "head_office_address") val headOfficeAddress: String?,
    @ColumnInfo(name = "commercial_opt_out") val commercialOptOut: Boolean,
    @ColumnInfo(name = "collective_procedure_date") val collectiveProcedureDate: String?,
    @ColumnInfo(name = "bodacc_checked_at") val bodaccCheckedAt: Long?,
    /** Website validated in L4; null means none (never guessed). */
    @ColumnInfo(name = "validated_site") val validatedSite: String? = null,
    /** `SiteStatus` name, null until checked. */
    @ColumnInfo(name = "site_status") val siteStatus: String? = null,
    /** Page whose text proved the link (legal notice). */
    @ColumnInfo(name = "site_evidence_url") val siteEvidenceUrl: String? = null,
    @ColumnInfo(name = "site_checked_at") val siteCheckedAt: Long? = null,
    /** Comma-separated SIRENs of legal-person directors (holdings), for group duplicates (spec 13.1). */
    @ColumnInfo(name = "group_sirens", defaultValue = "") val groupSirens: String = "",
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

/** A company found for a campaign, with the establishment that matched and the filter verdict. */
@Entity(
    tableName = "campaign_company",
    primaryKeys = ["campaign_id", "siren"],
    foreignKeys = [
        ForeignKey(
            entity = CampaignEntity::class,
            parentColumns = ["id"],
            childColumns = ["campaign_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = CompanyEntity::class,
            parentColumns = ["siren"],
            childColumns = ["siren"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("siren"), Index(value = ["campaign_id", "status"])],
)
data class CampaignCompanyEntity(
    @ColumnInfo(name = "campaign_id") val campaignId: Long,
    val siren: String,
    val siret: String?,
    val address: String?,
    @ColumnInfo(name = "postal_code") val postalCode: String?,
    val city: String?,
    @ColumnInfo(name = "department_code") val departmentCode: String?,
    val latitude: Double?,
    val longitude: Double?,
    @ColumnInfo(name = "is_head_office") val isHeadOffice: Boolean,
    @ColumnInfo(name = "establishment_active") val establishmentActive: Boolean,
    @ColumnInfo(name = "distance_km") val distanceKm: Double?,
    val status: CandidateStatus,
    /** Comma-separated `RejectionReason` names; empty when kept. */
    @ColumnInfo(name = "rejection_reasons") val rejectionReasons: String,
    @ColumnInfo(name = "found_at") val foundAt: Long,
    /** `DismissReason` name when swiped left with a reason (spec 4.1). */
    @ColumnInfo(name = "swipe_reason") val swipeReason: String? = null,
    @ColumnInfo(name = "swiped_at") val swipedAt: Long? = null,
)

/** Persisted progress of a search (spec 3.4: resume after the app is killed). */
@Entity(tableName = "search_run")
data class SearchRunEntity(
    @PrimaryKey @ColumnInfo(name = "campaign_id") val campaignId: Long,
    val state: String,
    /** JSON list of planned queries with their next page. */
    @ColumnInfo(name = "plan_json") val planJson: String,
    val phase: String,
    val collected: Int,
    val kept: Int,
    val rejected: Int,
    val error: String?,
    @ColumnInfo(name = "started_at") val startedAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

/**
 * Minimal, permanent history for the anti-duplicate rule (spec O5, 9.3 "index unique (siren)").
 * Kept even after data purges (spec 10).
 */
@Entity(tableName = "application_history")
data class ApplicationHistoryEntity(
    @PrimaryKey val siren: String,
    @ColumnInfo(name = "last_applied_at") val lastAppliedAt: Long,
    @ColumnInfo(name = "campaign_id") val campaignId: Long?,
)

fun CompanyEntity.asModel() = Company(
    siren = siren,
    legalName = legalName,
    displayName = displayName,
    naf = naf,
    sizeBand = sizeBand,
    legalForm = legalForm,
    isAssociation = isAssociation,
    isPublic = isPublic,
    active = active,
    creationDate = creationDate,
    headOfficeAddress = headOfficeAddress,
    commercialOptOut = commercialOptOut,
    collectiveProcedureDate = collectiveProcedureDate,
    bodaccCheckedAtEpochMillis = bodaccCheckedAt,
    groupSirens = groupSirens.split(',').filter(String::isNotBlank),
)

fun Company.asEntity(now: Long, validatedSite: String? = null) = CompanyEntity(
    siren = siren,
    legalName = legalName,
    displayName = displayName,
    naf = naf,
    sizeBand = sizeBand,
    legalForm = legalForm,
    isAssociation = isAssociation,
    isPublic = isPublic,
    active = active,
    creationDate = creationDate,
    headOfficeAddress = headOfficeAddress,
    commercialOptOut = commercialOptOut,
    collectiveProcedureDate = collectiveProcedureDate,
    bodaccCheckedAt = bodaccCheckedAtEpochMillis,
    validatedSite = validatedSite,
    updatedAt = now,
)

fun CampaignCompanyEntity.establishment() = Establishment(
    siret = siret,
    address = address,
    postalCode = postalCode,
    city = city,
    departmentCode = departmentCode,
    latitude = latitude,
    longitude = longitude,
    isHeadOffice = isHeadOffice,
    active = establishmentActive,
)

/** Text from one page of a validated site, kept with its URL (spec 3.2 step 4, 9.3 `CompanyExcerpt`). */
@Entity(
    tableName = "company_excerpt",
    foreignKeys = [
        ForeignKey(
            entity = CompanyEntity::class,
            parentColumns = ["siren"],
            childColumns = ["siren"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("siren")],
)
data class CompanyExcerptEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val siren: String,
    val url: String,
    val category: String,
    val title: String,
    val text: String,
    @ColumnInfo(name = "fetched_at") val fetchedAt: Long,
)

/** AI score and cross-check of a company for a campaign (spec 3.3, 9.3 `CompanyScore`). */
@Entity(
    tableName = "company_score",
    primaryKeys = ["campaign_id", "siren"],
    foreignKeys = [
        ForeignKey(
            entity = CampaignEntity::class,
            parentColumns = ["id"],
            childColumns = ["campaign_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = CompanyEntity::class,
            parentColumns = ["siren"],
            childColumns = ["siren"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("siren")],
)
data class CompanyScoreEntity(
    @ColumnInfo(name = "campaign_id") val campaignId: Long,
    val siren: String,
    val score: Int,
    val verdict: String,
    @ColumnInfo(name = "reasons_json") val reasonsJson: String,
    @ColumnInfo(name = "red_flags_json") val redFlagsJson: String,
    @ColumnInfo(name = "target_service") val targetService: String,
    @ColumnInfo(name = "review_confirmed") val reviewConfirmed: Boolean,
    @ColumnInfo(name = "review_issues_json") val reviewIssuesJson: String,
    val model: String,
    @ColumnInfo(name = "reviewer_model") val reviewerModel: String?,
    @ColumnInfo(name = "scored_at") val scoredAt: Long,
)

/** Generated letter for a company, one per tone (spec 2.4 "plusieurs tons", 9.3 `Letter`). */
@Entity(
    tableName = "letter",
    primaryKeys = ["campaign_id", "siren", "tone"],
    foreignKeys = [
        ForeignKey(
            entity = CampaignEntity::class,
            parentColumns = ["id"],
            childColumns = ["campaign_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = CompanyEntity::class,
            parentColumns = ["siren"],
            childColumns = ["siren"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("siren")],
)
data class LetterEntity(
    @ColumnInfo(name = "campaign_id") val campaignId: Long,
    val siren: String,
    val tone: String,
    val subject: String,
    val salutation: String,
    val body: String,
    @ColumnInfo(name = "email_body") val emailBody: String,
    @ColumnInfo(name = "facts_json") val factsJson: String,
    val status: String,
    @ColumnInfo(name = "block_reasons_json") val blockReasonsJson: String,
    val attempts: Int,
    @ColumnInfo(name = "generated_at") val generatedAt: Long,
    /** Folder of the company in the user's chosen directory (SAF document URI), once exported. */
    @ColumnInfo(name = "folder_uri") val folderUri: String? = null,
)

/** Company briefing (spec 7.8), as Markdown, regenerated on demand before an interview. */
@Entity(
    tableName = "briefing",
    primaryKeys = ["campaign_id", "siren"],
    foreignKeys = [
        ForeignKey(
            entity = CampaignEntity::class,
            parentColumns = ["id"],
            childColumns = ["campaign_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = CompanyEntity::class,
            parentColumns = ["siren"],
            childColumns = ["siren"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("siren")],
)
data class BriefingEntity(
    @ColumnInfo(name = "campaign_id") val campaignId: Long,
    val siren: String,
    val markdown: String,
    @ColumnInfo(name = "generated_at") val generatedAt: Long,
    /** Interview mode (L9): pitch and strengths, JSON. */
    @ColumnInfo(name = "interview_json") val interviewJson: String? = null,
)

/** Contact of a company (spec 6, 9.3 `Contact`). Only public, professional data from the official site. */
@Entity(
    tableName = "contact",
    foreignKeys = [
        ForeignKey(
            entity = CompanyEntity::class,
            parentColumns = ["siren"],
            childColumns = ["siren"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("siren")],
)
data class ContactEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val siren: String,
    val email: String?,
    val name: String?,
    val role: String?,
    val gender: String?,
    @ColumnInfo(name = "source_url") val sourceUrl: String?,
    val level: String,
    val kind: String,
    val note: String?,
    @ColumnInfo(name = "found_at") val foundAt: Long,
)

/**
 * A hiring signal from France Travail or La bonne alternance (spec 3.1, 3.3), matched by SIRET only.
 * Kept apart from site excerpts, which are replaced at each crawl.
 */
@Entity(
    tableName = "hiring_signal",
    primaryKeys = ["siren", "source", "url"],
    foreignKeys = [
        ForeignKey(
            entity = CompanyEntity::class,
            parentColumns = ["siren"],
            childColumns = ["siren"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class HiringSignalEntity(
    val siren: String,
    /** OFFER, LA_BONNE_BOITE, ALTERNANCE. */
    val source: String,
    val url: String,
    val text: String,
    @ColumnInfo(name = "observed_at") val observedAt: Long,
)
