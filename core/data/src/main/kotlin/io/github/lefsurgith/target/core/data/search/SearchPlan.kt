package io.github.lefsurgith.target.core.data.search

import io.github.lefsurgith.target.core.data.referential.ReferentialRepository
import io.github.lefsurgith.target.core.model.campaign.Campaign
import io.github.lefsurgith.target.core.model.campaign.NafLevel
import io.github.lefsurgith.target.core.model.campaign.Zone
import io.github.lefsurgith.target.core.model.company.JobProfile
import io.github.lefsurgith.target.core.network.source.CompanyQuery
import kotlinx.serialization.Serializable

/** One API query of a search and how far it got. Serialized in `search_run.plan_json`. */
@Serializable
data class PlannedQuery(
    val nafCodes: List<String> = emptyList(),
    val nafSection: String? = null,
    val department: String? = null,
    val region: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val radiusKm: Double? = null,
    val sizeBands: List<String> = emptyList(),
    val nextPage: Int = 1,
    val totalPages: Int? = null,
    val done: Boolean = false,
) {
    fun toQuery() = CompanyQuery(
        nafCodes = nafCodes,
        nafSection = nafSection,
        department = department,
        region = region,
        near = if (latitude != null && longitude != null && radiusKm != null) {
            CompanyQuery.Near(latitude, longitude, radiusKm)
        } else {
            null
        },
        sizeBands = sizeBands,
    )
}

/**
 * Turns campaign criteria into the smallest set of API queries that covers them.
 * The API narrows the volume; every criterion is still re-checked locally by the hard filters.
 */
class SearchPlanner(private val referential: ReferentialRepository) {

    /**
     * @param profile employers that make sense for the job; in "all sectors" mode the search asks
     * first for the job's own trade, then its usual in-house hosts, then any other activity, and
     * only for the sizes where the job exists, so the collection cap never fills up with shops.
     * @param coreCodes NAF subclasses of the profile's core divisions.
     * @param hostCodes NAF subclasses of the profile's host divisions.
     */
    suspend fun plan(
        campaign: Campaign,
        profile: JobProfile? = null,
        coreCodes: List<String> = emptyList(),
        hostCodes: List<String> = emptyList(),
    ): List<PlannedQuery> {
        val c = campaign.criteria
        // Bands are only a pre-filter: unknown size ("NN") cannot be asked for and is checked locally.
        // One query per size band, largest first: if the collection cap is reached, the companies
        // left out are the smallest ones, never a random part of the list.
        val bands = c.sizes.map { it.code }.filter { it != "NN" }.sortedDescending()
        fun bandsFrom(min: String?): List<List<String>> {
            val kept = if (min == null) bands else bands.filter { JobProfile.atLeast(it, min) }
            return if (kept.isEmpty()) listOf(emptyList()) else kept.map { listOf(it) }
        }

        // (NAF codes, NAF section, size bands), in the order they are collected.
        val groups = mutableListOf<Triple<List<String>, String?, List<List<String>>>>()
        if (c.allSectors) {
            if (profile != null) {
                coreCodes.chunked(NAF_CODES_PER_QUERY).forEach {
                    groups +=
                        Triple(it, null, bandsFrom(profile.coreMinBand))
                }
                hostCodes.chunked(NAF_CODES_PER_QUERY).forEach {
                    groups +=
                        Triple(it, null, bandsFrom(profile.hostMinBand))
                }
                groups += Triple(emptyList(), null, bandsFrom(profile.hostMinBand))
            } else {
                groups += Triple(emptyList(), null, bandsFrom(null))
            }
        } else {
            val subclassCodes = buildSet {
                c.sectors.forEach { sector ->
                    when (sector.level) {
                        NafLevel.SUBCLASS -> add(sector.code)
                        NafLevel.DIVISION -> addAll(referential.subclassesOfDivision(sector.code))
                        NafLevel.SECTION -> Unit
                    }
                }
            }.sorted()
            subclassCodes.chunked(NAF_CODES_PER_QUERY).forEach { groups += Triple(it, null, bandsFrom(null)) }
            c.sectors.filter { it.level == NafLevel.SECTION }.forEach {
                groups += Triple(emptyList(), it.code, bandsFrom(null))
            }
        }
        val zones = c.zones.ifEmpty { listOf(Zone.France) }
        val queries = mutableListOf<PlannedQuery>()
        for ((codes, section, bandGroups) in groups) {
            for (band in bandGroups) {
                for (zone in zones) {
                    val base = PlannedQuery(nafCodes = codes, nafSection = section, sizeBands = band)
                    queries += when (zone) {
                        Zone.France -> base

                        is Zone.Department -> base.copy(department = zone.code)

                        is Zone.Region -> base.copy(region = zone.code)

                        is Zone.Radius -> base.copy(
                            latitude = zone.latitude,
                            longitude = zone.longitude,
                            radiusKm = zone.radiusKm.toDouble().coerceAtMost(CompanyQuery.MAX_RADIUS_KM),
                        )
                    }
                }
            }
        }
        return queries.distinct()
    }

    companion object {
        /** Keeps URLs short; the API takes a comma-separated list. */
        const val NAF_CODES_PER_QUERY = 20
    }
}
