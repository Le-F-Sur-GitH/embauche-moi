package io.github.lefsurgith.target.core.data.work

import android.content.Context
import android.content.pm.ServiceInfo
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import io.github.lefsurgith.target.core.data.repository.CampaignRepository
import io.github.lefsurgith.target.core.data.search.CompanySearchEngine
import io.github.lefsurgith.target.core.data.search.RetryableSearchException
import io.github.lefsurgith.target.core.data.search.RunState
import io.github.lefsurgith.target.core.data.search.SearchProgress
import io.github.lefsurgith.target.core.database.dao.CompanyDao
import timber.log.Timber

/**
 * Runs a campaign search in the background (spec 3.4). WorkManager restarts it after a reboot or
 * a killed process; the engine resumes from its saved page.
 */
@HiltWorker
class CompanySearchWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val engine: CompanySearchEngine,
    private val campaigns: CampaignRepository,
    private val companies: CompanyDao,
    private val notifier: SearchNotifier,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val campaignId = inputData.getLong(KEY_CAMPAIGN_ID, -1)
        val campaign = campaigns.get(campaignId) ?: return Result.failure()
        runCatching { setForeground(foregroundInfo(campaign.name, null)) }
            .onFailure { Timber.w("Search runs without foreground service") }
        return try {
            engine.run(campaignId) { progress ->
                setProgress(progress.toData())
                runCatching { setForeground(foregroundInfo(campaign.name, progress)) }
            }
            val run = companies.getRun(campaignId)
            if (run?.state == RunState.DONE.name) notifier.finished(campaignId, campaign.name, run.kept, run.collected)
            Result.success()
        } catch (e: RetryableSearchException) {
            if (runAttemptCount < MAX_ATTEMPTS) {
                Result.retry()
            } else {
                engine.fail(campaignId, "Sources de données injoignables. Relancez la recherche plus tard.")
                notifier.failed(campaignId, campaign.name, "sources de données injoignables")
                Result.failure()
            }
        }
    }

    override suspend fun getForegroundInfo(): ForegroundInfo = foregroundInfo("Target", null)

    private fun foregroundInfo(name: String, progress: SearchProgress?) = ForegroundInfo(
        SearchNotifier.PROGRESS_ID,
        notifier.progress(name, progress),
        ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
    )

    private fun SearchProgress.toData() = workDataOf(
        KEY_PHASE to phase.name,
        KEY_COLLECTED to collected,
        KEY_KEPT to kept,
        KEY_REJECTED to rejected,
    )

    companion object {
        const val KEY_CAMPAIGN_ID = "campaign_id"
        const val KEY_PHASE = "phase"
        const val KEY_COLLECTED = "collected"
        const val KEY_KEPT = "kept"
        const val KEY_REJECTED = "rejected"
        const val MAX_ATTEMPTS = 6

        fun uniqueName(campaignId: Long) = "company-search-$campaignId"
    }
}
