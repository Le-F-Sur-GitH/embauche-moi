package io.github.lefsurgith.target.core.data.search

import io.github.lefsurgith.target.core.ai.AiOutcome
import io.github.lefsurgith.target.core.ai.naf.NafMappingService
import io.github.lefsurgith.target.core.data.referential.ReferentialRepository
import io.github.lefsurgith.target.core.model.campaign.Campaign
import io.github.lefsurgith.target.core.model.campaign.NafLevel
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Which business activities employ the job the candidate wants. A company whose NAF code is one of
 * them is a natural target; one in the same NAF division is a likely one. Asked once to the AI per
 * campaign criteria (a few cents at most), kept in memory.
 */
@Singleton
class JobAffinity internal constructor(
    /** Job description to NAF subclass codes; null when the AI cannot answer. */
    private val mapper: suspend (String) -> List<String>?,
    private val referential: ReferentialRepository,
) {
    @Inject
    constructor(naf: NafMappingService, referential: ReferentialRepository) : this(
        { description ->
            (runCatching { naf.map(description, referential.nafSubclasses()) }.getOrNull() as? AiOutcome.Success)
                ?.value
                ?.map { it.code }
        },
        referential,
    )

    private val cache = ConcurrentHashMap<String, Set<String>>()

    /** NAF subclass codes that employ the campaign's jobs; empty when unknown. */
    suspend fun relevantCodes(campaign: Campaign): Set<String> {
        val c = campaign.criteria
        if (!c.allSectors) {
            // The user chose the sectors: they are the relevant ones.
            return buildSet {
                c.sectors.forEach { sector ->
                    when (sector.level) {
                        NafLevel.SUBCLASS -> add(sector.code)
                        NafLevel.DIVISION -> addAll(referential.subclassesOfDivision(sector.code))
                        NafLevel.SECTION -> Unit
                    }
                }
            }
        }
        val jobs = (c.romeJobs.map { it.label } + c.freeJobTitles).filter(String::isNotBlank)
        if (jobs.isEmpty()) return emptySet()
        val key = jobs.sorted().joinToString("|")
        cache[key]?.let { return it }
        val description = (
            "Activités d'entreprise qui emploient le plus des personnes au poste de : " +
                jobs.joinToString(" ; ")
            ).take(NafMappingService.MAX_DESCRIPTION)
        val codes = mapper(description).orEmpty().toSet()
        if (codes.isNotEmpty()) cache[key] = codes
        return codes
    }

    companion object {
        /** 1 for a relevant activity, 0.6 for the same NAF division, 0 otherwise. */
        fun score(naf: String?, relevant: Set<String>): Double {
            if (naf == null || relevant.isEmpty()) return 0.0
            val code = naf.trim().uppercase()
            if (code in relevant) return 1.0
            val division = code.take(2)
            return if (relevant.any { it.take(2) == division }) 0.6 else 0.0
        }
    }
}
