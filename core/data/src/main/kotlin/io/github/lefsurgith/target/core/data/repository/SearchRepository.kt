package io.github.lefsurgith.target.core.data.repository

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.lefsurgith.target.core.data.search.CompanySearchEngine
import io.github.lefsurgith.target.core.data.search.RunState
import io.github.lefsurgith.target.core.data.search.SearchPhase
import io.github.lefsurgith.target.core.data.work.CompanySearchWorker
import io.github.lefsurgith.target.core.database.dao.CompanyDao
import io.github.lefsurgith.target.core.database.entity.asModel
import io.github.lefsurgith.target.core.database.entity.establishment
import io.github.lefsurgith.target.core.model.company.Company
import io.github.lefsurgith.target.core.model.company.Establishment
import io.github.lefsurgith.target.core.model.company.RejectionReason
import io.github.lefsurgith.target.core.model.company.SourcedReason
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

data class SearchRunInfo(
    val campaignId: Long,
    val state: RunState,
    val phase: SearchPhase,
    val collected: Int,
    val kept: Int,
    val rejected: Int,
    val error: String?,
    val updatedAtEpochMillis: Long,
)

data class KeptCompany(val company: Company, val establishment: Establishment, val distanceKm: Double?)

/** A company the AI scored but did not propose, with why. */
data class ScoredOutCompany(
    val company: Company,
    val score: Int,
    val rejected: Boolean,
    /** Why it is out: the review issues if the cross-check refused it, otherwise the scorer's reasons. */
    val why: List<String>,
    val cause: ScoredOutCause,
)

enum class ScoredOutCause(val label: String) {
    FAILED("Notation impossible"),
    REJECTED("Jugée inadaptée par l'IA"),
    BELOW_THRESHOLD("Note sous le seuil"),
    REVIEW("Refusée par la contre-vérification"),
}

/** The search seen as one single step, from the first company found to the last one scored. */
data class PipelineProgress(
    val running: Boolean,
    val done: Boolean,
    /** 0 to 1. */
    val fraction: Float,
    /** Companies found by the search. */
    val found: Int,
    /** Companies already scored. */
    val scored: Int,
    /** Companies waiting in the sort. */
    val proposed: Int,
    /** Kept companies not scored yet: what "100 de plus" takes from. */
    val remaining: Int,
    val error: String?,
) {
    companion object {
        /** Share of the bar given to the search itself; scoring fills the rest. */
        private const val SEARCH_SHARE = 0.3f

        fun of(run: SearchRunInfo?, counts: Map<String, Int>, workRunning: Boolean): PipelineProgress {
            val scored = SCORED_STATES.sumOf { counts[it] ?: 0 }
            val waiting = counts["KEPT"] ?: 0
            val searchPhases = SearchPhase.entries.filter { it != SearchPhase.DONE && it != SearchPhase.SCORE }
            val fraction = when {
                run == null -> 0f

                run.phase == SearchPhase.SCORE || run.phase == SearchPhase.DONE -> {
                    // One batch at a time: the run keeps the waiting count it started from.
                    val batch = minOf(run.kept, BATCH).coerceAtLeast(1)
                    val done = (run.kept - waiting).coerceIn(0, batch)
                    SEARCH_SHARE + (1 - SEARCH_SHARE) * done / batch
                }

                else -> SEARCH_SHARE * searchPhases.indexOf(run.phase).coerceAtLeast(0) / searchPhases.size
            }
            val done = !workRunning && run?.state == RunState.DONE && run.phase == SearchPhase.SCORE
            return PipelineProgress(
                running = workRunning,
                done = done,
                fraction = if (done) 1f else fraction.coerceIn(0f, 0.99f),
                found = run?.collected ?: 0,
                scored = scored,
                proposed = counts["PROPOSED"] ?: 0,
                remaining = waiting,
                error = run?.error?.takeIf { run.state == RunState.FAILED },
            )
        }

        private val SCORED_STATES = listOf("SCORED", "PROPOSED", "SELECTED", "DISMISSED")
        private const val BATCH = io.github.lefsurgith.target.core.data.search.ScoringEngine.BATCH_SIZE
    }
}

/** Search launch and results for the UI. */
@Singleton
class SearchRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val engine: CompanySearchEngine,
    private val companies: CompanyDao,
    private val campaigns: CampaignRepository,
) {
    private val json = Json { ignoreUnknownKeys = true }

    val runs: Flow<Map<Long, SearchRunInfo>> =
        companies.observeRuns().map { runs -> runs.associate { it.campaignId to it.toInfo() } }

    fun run(campaignId: Long): Flow<SearchRunInfo?> = companies.observeRun(campaignId).map { it?.toInfo() }

    fun kept(campaignId: Long): Flow<List<KeptCompany>> = companies.observeKept(campaignId).map { rows ->
        rows.map { KeptCompany(it.company.asModel(), it.candidate.establishment(), it.candidate.distanceKm) }
    }

    fun scoredOut(campaignId: Long): Flow<List<ScoredOutCompany>> = kotlinx.coroutines.flow.combine(
        companies.observeScoredOut(campaignId),
        companies.observeScores(campaignId),
        campaigns.campaign(campaignId),
    ) { rows, scores, campaign ->
        val bySiren = scores.associateBy { it.siren }
        val threshold = campaign?.threshold ?: 0
        rows.mapNotNull { row ->
            val s = bySiren[row.company.siren] ?: return@mapNotNull null
            val issues = runCatching {
                json.decodeFromString<List<String>>(s.reviewIssuesJson)
            }.getOrDefault(emptyList())
            val reasons = runCatching { json.decodeFromString<List<SourcedReason>>(s.reasonsJson) }
                .getOrDefault(emptyList()).map { it.text }
            val flags = runCatching { json.decodeFromString<List<String>>(s.redFlagsJson) }.getOrDefault(emptyList())
            val cause = when {
                issues.any { it.startsWith("Notation impossible") } -> ScoredOutCause.FAILED
                s.verdict == "REJECT" -> ScoredOutCause.REJECTED
                s.score < threshold -> ScoredOutCause.BELOW_THRESHOLD
                else -> ScoredOutCause.REVIEW
            }
            ScoredOutCompany(
                company = row.company.asModel(),
                score = s.score,
                rejected = s.verdict == "REJECT",
                why = if (cause == ScoredOutCause.REVIEW || cause == ScoredOutCause.FAILED) issues else reasons + flags,
                cause = cause,
            )
        }
    }

    /** Count of rejected companies per reason (a company with two reasons counts in both). */
    fun rejectionCounts(campaignId: Long): Flow<Map<RejectionReason, Int>> =
        companies.observeRejectionCounts(campaignId).map { rows ->
            val counts = mutableMapOf<RejectionReason, Int>()
            rows.forEach { row ->
                row.reasons.split(',').filter(String::isNotBlank).forEach { name ->
                    runCatching { RejectionReason.valueOf(name) }.getOrNull()?.let {
                        counts[it] =
                            (counts[it] ?: 0) + row.count
                    }
                }
            }
            counts.toList().sortedByDescending { it.second }.toMap()
        }

    /**
     * One single step for the user: searches the companies of a ready campaign, then scores every
     * kept one, in the background. A running search of the same campaign is replaced.
     */
    suspend fun start(campaignId: Long) {
        engine.prepare(campaignId)
        val constraints = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
        val input = workDataOf(CompanySearchWorker.KEY_CAMPAIGN_ID to campaignId)
        val search = OneTimeWorkRequestBuilder<CompanySearchWorker>()
            .setInputData(input)
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        val scoring = OneTimeWorkRequestBuilder<io.github.lefsurgith.target.core.data.work.ScoringWorker>()
            .setInputData(input)
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context)
            .beginUniqueWork(CompanySearchWorker.uniqueName(campaignId), ExistingWorkPolicy.REPLACE, search)
            .then(scoring)
            .enqueue()
    }

    /** "100 de plus": scores the next best-ranked companies, without searching again. */
    fun more(campaignId: Long) {
        val request = OneTimeWorkRequestBuilder<io.github.lefsurgith.target.core.data.work.ScoringWorker>()
            .setInputData(workDataOf(CompanySearchWorker.KEY_CAMPAIGN_ID to campaignId))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        // Same unique name as the search: the progress screen follows it, and a running one is kept.
        WorkManager.getInstance(context)
            .enqueueUniqueWork(CompanySearchWorker.uniqueName(campaignId), ExistingWorkPolicy.KEEP, request)
    }

    /** Progress of the whole search (collect, filter, sites, scoring) as one bar. */
    fun pipeline(campaignId: Long): Flow<PipelineProgress> = kotlinx.coroutines.flow.combine(
        run(campaignId),
        companies.observeStatusCounts(campaignId),
        WorkManager.getInstance(context).getWorkInfosForUniqueWorkFlow(CompanySearchWorker.uniqueName(campaignId)),
    ) { run, counts, works ->
        PipelineProgress.of(run, counts.associate { it.status to it.count }, works.any { !it.state.isFinished })
    }

    suspend fun cancel(campaignId: Long) {
        WorkManager.getInstance(context).cancelUniqueWork(CompanySearchWorker.uniqueName(campaignId))
        engine.cancel(campaignId)
    }

    private fun io.github.lefsurgith.target.core.database.entity.SearchRunEntity.toInfo() = SearchRunInfo(
        campaignId = campaignId,
        state = runCatching { RunState.valueOf(state) }.getOrDefault(RunState.FAILED),
        phase = runCatching { SearchPhase.valueOf(phase) }.getOrDefault(SearchPhase.COLLECT),
        collected = collected,
        kept = kept,
        rejected = rejected,
        error = error,
        updatedAtEpochMillis = updatedAt,
    )
}
