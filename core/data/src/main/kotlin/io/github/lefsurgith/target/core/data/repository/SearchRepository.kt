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
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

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

/** Search launch and results for the UI (spec 3.2 to 3.4). */
@Singleton
class SearchRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val engine: CompanySearchEngine,
    private val companies: CompanyDao,
) {
    val runs: Flow<Map<Long, SearchRunInfo>> =
        companies.observeRuns().map { runs -> runs.associate { it.campaignId to it.toInfo() } }

    fun run(campaignId: Long): Flow<SearchRunInfo?> = companies.observeRun(campaignId).map { it?.toInfo() }

    fun kept(campaignId: Long): Flow<List<KeptCompany>> = companies.observeKept(campaignId).map { rows ->
        rows.map { KeptCompany(it.company.asModel(), it.candidate.establishment(), it.candidate.distanceKm) }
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

    /** Starts a new search for a ready campaign (a running one is replaced). */
    suspend fun start(campaignId: Long) {
        engine.prepare(campaignId)
        val request = OneTimeWorkRequestBuilder<CompanySearchWorker>()
            .setInputData(workDataOf(CompanySearchWorker.KEY_CAMPAIGN_ID to campaignId))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context)
            .enqueueUniqueWork(CompanySearchWorker.uniqueName(campaignId), ExistingWorkPolicy.REPLACE, request)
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
