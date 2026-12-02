package io.github.lefsurgith.target.core.model.company

import io.github.lefsurgith.target.core.model.Exclusion
import io.github.lefsurgith.target.core.model.ExclusionType
import io.github.lefsurgith.target.core.model.campaign.Campaign
import io.github.lefsurgith.target.core.model.campaign.EmployeeBand
import io.github.lefsurgith.target.core.model.campaign.OrgKind
import io.github.lefsurgith.target.core.model.campaign.Zone
import java.text.Normalizer

/**
 * Elimination rules applied before any AI. Pure and deterministic.
 * When information is missing, the company is rejected rather than kept (better no application
 * than a wrong one): an unknown location fails the zone filter, an unchecked BODACC fails the
 * procedure filter.
 */
class HardFilters(
    private val campaign: Campaign,
    /** Global exclusions (opt-outs, bounces, permanent exclusions), on top of the campaign's own. */
    private val globalExclusions: List<Exclusion>,
    /** True when a NAF subclass falls under the campaign's sectors (sections and divisions included). */
    private val nafAllowed: (String) -> Boolean,
    /** Department code -> region code, for region zones. */
    private val regionOfDepartment: (String) -> String?,
    /** SIRENs applied to within the campaign's reapply period. */
    private val recentlyApplied: Set<String>,
    /** Employers that make sense for the job; null when unknown. */
    private val jobProfile: JobProfile? = null,
) {
    private val criteria = campaign.criteria
    private val allowedBands = criteria.sizes.map { it.code }.toSet()
    private val exclusions: Map<ExclusionType, Set<String>> =
        (criteria.exclusions.map { it.type to it.value } + globalExclusions.map { it.type to it.value })
            .groupBy({ it.first }, { normalize(it.second) })
            .mapValues { it.value.toSet() }

    fun evaluate(company: Company, establishment: Establishment): Evaluation {
        val reasons = buildList {
            if (!company.active || !establishment.active) add(RejectionReason.INACTIVE)
            when {
                company.bodaccCheckedAtEpochMillis == null -> add(RejectionReason.BODACC_UNCHECKED)
                company.collectiveProcedureDate != null -> add(RejectionReason.COLLECTIVE_PROCEDURE)
            }
            val naf = company.naf
            if (naf == null || !nafAllowed(naf)) add(RejectionReason.NAF_NOT_ALLOWED)
            if (naf != null &&
                exclusions[ExclusionType.NAF].orEmpty().any { naf.uppercase().startsWith(it.uppercase()) }
            ) {
                add(RejectionReason.NAF_EXCLUDED)
            }
            if (naf != null && isRecruitmentAgency(naf) && !agenciesChosen) add(RejectionReason.RECRUITMENT_AGENCY)
            if (jobProfile != null && !jobProfile.feasible(naf, company.sizeBand)) add(RejectionReason.JOB_NOT_FEASIBLE)
            if (!sizeAllowed(company.sizeBand)) add(RejectionReason.SIZE_NOT_ALLOWED)
            if (orgKind(company) !in criteria.orgKinds) add(RejectionReason.ORG_KIND_NOT_ALLOWED)
            zoneCheck(establishment)?.let(::add)
            if (company.siren in recentlyApplied) add(RejectionReason.ALREADY_APPLIED)
            if (company.siren in exclusions[ExclusionType.COMPANY].orEmpty()) add(RejectionReason.EXCLUDED_COMPANY)
            val excludedGroups = exclusions[ExclusionType.GROUP].orEmpty()
            if (company.siren in excludedGroups || company.groupSirens.any { it in excludedGroups }) {
                add(RejectionReason.EXCLUDED_GROUP)
            }
            val names = normalize(company.legalName + " " + company.displayName)
            if (exclusions[ExclusionType.KEYWORD].orEmpty().any { it.isNotEmpty() && it in names }) {
                add(RejectionReason.EXCLUDED_KEYWORD)
            }
            val city = establishment.city?.let(::normalize)
            if (city != null && city in exclusions[ExclusionType.CITY].orEmpty()) add(RejectionReason.EXCLUDED_CITY)
        }
        return Evaluation(reasons.distinct(), distanceToNearestRadiusZone(establishment))
    }

    data class Evaluation(val reasons: List<RejectionReason>, val distanceKm: Double?) {
        val kept: Boolean get() = reasons.isEmpty()
    }

    /** Agencies are never spontaneous-application targets, unless the user picked their sector. */
    private val agenciesChosen = criteria.sectors.any { it.code.startsWith("78") || it.code == "N" }

    private fun isRecruitmentAgency(naf: String): Boolean = AGENCY_NAF.any { naf.uppercase().startsWith(it) }

    private fun sizeAllowed(band: String?): Boolean = (band ?: EmployeeBand.UNKNOWN.code) in allowedBands

    private fun orgKind(company: Company): OrgKind = when {
        company.isPublic -> OrgKind.PUBLIC
        company.isAssociation -> OrgKind.ASSOCIATION
        else -> OrgKind.PRIVATE
    }

    /** `null` when the establishment is inside at least one zone. */
    private fun zoneCheck(e: Establishment): RejectionReason? {
        if (criteria.zones.any { it == Zone.France }) return null
        val dep = e.departmentCode ?: departmentFromPostalCode(e.postalCode)
        val inside = criteria.zones.any { zone ->
            when (zone) {
                Zone.France -> true

                is Zone.Department -> dep != null && dep == zone.code

                is Zone.Region -> dep != null && regionOfDepartment(dep) == zone.code

                is Zone.Radius -> {
                    val lat = e.latitude
                    val lon = e.longitude
                    lat != null && lon != null && distanceKm(zone.latitude, zone.longitude, lat, lon) <= zone.radiusKm
                }
            }
        }
        if (inside) return null
        val needsCoordinates = criteria.zones.any { it is Zone.Radius }
        val located = (e.latitude != null && e.longitude != null) || dep != null
        return if (!located || (needsCoordinates && criteria.zones.all { it is Zone.Radius } && e.latitude == null)) {
            RejectionReason.NO_LOCATION
        } else {
            RejectionReason.OUT_OF_ZONE
        }
    }

    private fun distanceToNearestRadiusZone(e: Establishment): Double? {
        val lat = e.latitude ?: return null
        val lon = e.longitude ?: return null
        return criteria.zones.filterIsInstance<Zone.Radius>()
            .minOfOrNull { distanceKm(it.latitude, it.longitude, lat, lon) }
    }

    private companion object {
        /** 78.10Z placement, 78.20Z temporary work agencies, 78.30Z staff provision. */
        val AGENCY_NAF = listOf("78.1", "78.2", "78.3")

        private val DIACRITICS = Regex("\\p{Mn}+")

        fun normalize(text: String): String =
            Normalizer.normalize(text, Normalizer.Form.NFD).replace(DIACRITICS, "").lowercase().trim()
    }
}
