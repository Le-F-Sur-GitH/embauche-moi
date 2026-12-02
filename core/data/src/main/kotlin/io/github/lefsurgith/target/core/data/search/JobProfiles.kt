package io.github.lefsurgith.target.core.data.search

import io.github.lefsurgith.target.core.ai.AiOutcome
import io.github.lefsurgith.target.core.ai.naf.JobProfileService
import io.github.lefsurgith.target.core.data.referential.ReferentialRepository
import io.github.lefsurgith.target.core.model.campaign.Campaign
import io.github.lefsurgith.target.core.model.company.JobProfile
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The employers that make sense for the campaign's job ([JobProfile]), asked once to the AI per
 * job and contract, kept in memory. Null when no job is given or the AI cannot answer: the search
 * then works as before, on the user's criteria alone.
 */
@Singleton
class JobProfiles internal constructor(
    private val ask: suspend (jobs: List<String>, contract: String) -> JobProfile?,
    private val referential: ReferentialRepository,
) {
    @Inject
    constructor(service: JobProfileService, referential: ReferentialRepository) : this(
        { jobs, contract ->
            (
                runCatching {
                    service.profile(jobs, contract, referential.nafDivisions())
                }.getOrNull() as? AiOutcome.Success
                )
                ?.value
        },
        referential,
    )

    private val cache = ConcurrentHashMap<String, JobProfile>()

    suspend fun profile(campaign: Campaign): JobProfile? {
        val c = campaign.criteria
        val jobs = (c.romeJobs.map { it.label } + c.freeJobTitles).filter(String::isNotBlank)
        if (jobs.isEmpty()) return null
        val contract = c.contracts.joinToString(", ") { it.label }
        val key = jobs.sorted().joinToString("|") + "#" + contract
        cache[key]?.let { return it }
        return ask(jobs, contract)?.also { cache[key] = it }
    }

    /** NAF subclasses of the given divisions, for the search API. */
    suspend fun subclasses(divisions: Collection<String>): List<String> =
        divisions.sorted().flatMap { referential.subclassesOfDivision(it) }
}
