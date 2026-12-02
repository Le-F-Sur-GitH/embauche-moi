package io.github.lefsurgith.target.core.data.search

import io.github.lefsurgith.target.core.data.referential.ReferentialRepository
import io.github.lefsurgith.target.core.model.campaign.Campaign
import io.github.lefsurgith.target.core.model.campaign.NafLevel
import io.github.lefsurgith.target.core.model.campaign.Zone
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
     * @param priorityNaf NAF subclasses that employ the job, searched first in "all sectors" mode so
     * that the collection cap, when reached, leaves out unrelated activities, not relevant ones.
     */
    suspend fun plan(campaign: Campaign, priorityNaf: Collection<String> = emptyList()): List<PlannedQuery> {
        val c = campaign.criteria
        val subclassCodes = buildSet {
            c.sectors.forEach { sector ->
                when (sector.level) {
                    NafLevel.SUBCLASS -> add(sector.code)
                    NafLevel.DIVISION -> addAll(referential.subclassesOfDivision(sector.code))
                    NafLevel.SECTION -> Unit
                }
            }
        }.sorted()
        val nafGroups: List<Pair<List<String>, String?>> = if (c.allSectors) {
            // Every sector: the job's own activities first, then one query per zone narrowed by size only.
            priorityNaf.sorted().chunked(NAF_CODES_PER_QUERY).map { it to null } + listOf(emptyList<String>() to null)
        } else {
            subclassCodes.chunked(NAF_CODES_PER_QUERY).map { it to null } +
                c.sectors.filter { it.level == NafLevel.SECTION }.map { emptyList<String>() to it.code }
        }
        // Bands are only a pre-filter: unknown size ("NN") cannot be asked for and is checked locally.
        // One query per size band, largest first: if the collection cap is reached, the companies
        // left out are the smallest ones, never a random part of the list.
        val bands = c.sizes.map { it.code }.filter { it != "NN" }.sortedDescending()
        val bandGroups: List<List<String>> = if (bands.isEmpty()) listOf(emptyList()) else bands.map { listOf(it) }
        val zones = c.zones.ifEmpty { listOf(Zone.France) }
        val queries = mutableListOf<PlannedQuery>()
        // Relevant activities first (every size), then the rest band by band.
        for ((codes, section) in nafGroups) {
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
