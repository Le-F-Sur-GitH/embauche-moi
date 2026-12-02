package io.github.lefsurgith.target.core.data.work

import android.content.Context
import android.content.pm.ServiceInfo
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import io.github.lefsurgith.target.core.data.repository.CampaignRepository
import io.github.lefsurgith.target.core.data.search.RetryableSearchException
import io.github.lefsurgith.target.core.data.search.ScoringEngine
import io.github.lefsurgith.target.core.data.search.ScoringStopped
import io.github.lefsurgith.target.core.data.search.SearchPhase
import io.github.lefsurgith.target.core.data.search.SearchProgress
import io.github.lefsurgith.target.core.database.dao.CompanyDao
import io.github.lefsurgith.target.core.model.company.CandidateStatus

/** Scores the kept companies of a campaign in the background. */
@HiltWorker
class ScoringWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val engine: ScoringEngine,
    private val campaigns: CampaignRepository,
    private val companies: CompanyDao,
    private val notifier: SearchNotifier,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val campaignId = inputData.getLong(CompanySearchWorker.KEY_CAMPAIGN_ID, -1)
        val campaign = campaigns.get(campaignId) ?: return Result.failure()
        runCatching { setForeground(info(campaign.name, null)) }
        return try {
            engine.run(campaignId) { scored, proposed, left ->
                runCatching {
                    setForeground(
                        info(campaign.name, SearchProgress(SearchPhase.SCORE, scored + left, proposed, scored)),
                    )
                }
            }
            val proposed = companies.countByStatus(campaignId, CandidateStatus.PROPOSED)
            notifier.readyToSwipe(campaignId, campaign.name, proposed)
            if (proposed > 0) LetterBatchWorker.preload(applicationContext, campaignId)
            Result.success()
        } catch (e: ScoringStopped) {
            notifier.failed(campaignId, campaign.name, e.message.orEmpty())
            Result.failure()
        } catch (e: RetryableSearchException) {
            if (runAttemptCount < CompanySearchWorker.MAX_ATTEMPTS) {
                Result.retry()
            } else {
                // Never stop silently: the user must know why scoring ended.
                notifier.failed(
                    campaignId,
                    campaign.name,
                    e.message ?: "Service d'IA indisponible. Relance plus tard.",
                )
                Result.failure()
            }
        }
    }

    override suspend fun getForegroundInfo(): ForegroundInfo = info("Target", null)

    private fun info(name: String, progress: SearchProgress?) = ForegroundInfo(
        SearchNotifier.PROGRESS_ID,
        notifier.progress(name, progress),
        ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
    )

    companion object {
        fun uniqueName(campaignId: Long) = "company-scoring-$campaignId"
    }
}
