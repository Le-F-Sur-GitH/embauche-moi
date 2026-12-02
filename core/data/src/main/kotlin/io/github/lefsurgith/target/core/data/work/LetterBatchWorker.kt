package io.github.lefsurgith.target.core.data.work

import android.content.Context
import android.content.pm.ServiceInfo
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import io.github.lefsurgith.target.core.data.letter.LettersRepository
import io.github.lefsurgith.target.core.data.repository.CampaignRepository
import io.github.lefsurgith.target.core.data.search.SearchPhase
import io.github.lefsurgith.target.core.data.search.SearchProgress
import io.github.lefsurgith.target.core.database.dao.CompanyDao
import io.github.lefsurgith.target.core.model.campaign.LetterTone
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit

/**
 * Writes the letters of every selected company that has none yet, a few at a time, after a bulk
 * "Postuler". A company whose letter cannot be written (no site excerpt, blocked checks) is skipped
 * and keeps its reason; a missing setting stops the batch with a notification.
 */
@HiltWorker
class LetterBatchWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val letters: LettersRepository,
    private val campaigns: CampaignRepository,
    private val companies: CompanyDao,
    private val notifier: SearchNotifier,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val campaignId = inputData.getLong(CompanySearchWorker.KEY_CAMPAIGN_ID, -1)
        val campaign = campaigns.get(campaignId) ?: return Result.failure()
        val tone = campaign.tones.firstOrNull() ?: LetterTone.PRO_SOBRE
        val written = companies.observeAllLetters().first()
            .filter { it.campaignId == campaignId }
            .map { it.siren }
            .toSet()
        val preload = inputData.getBoolean(KEY_PRELOAD, false)
        val todo = if (preload) {
            // Ahead of the sort: the best-scored proposals get their letter before any tap.
            companies.observeProposed(campaignId).first()
                .map { it.candidate.siren }
                .filter { it !in written }
                .take(PRELOAD_COUNT)
        } else {
            companies.observeSelected().first()
                .filter { it.candidate.campaignId == campaignId && it.candidate.siren !in written }
                .map { it.candidate.siren }
        }
        if (todo.isEmpty()) return Result.success()

        val lock = Mutex()
        var done = 0
        var ready = 0
        var stop: String? = null
        runCatching { setForeground(info(campaign.name, 0, todo.size)) }
        val slots = Semaphore(PARALLEL)
        coroutineScope {
            todo.forEach { siren ->
                launch {
                    slots.withPermit {
                        if (stop != null) return@withPermit
                        val problem = letters.generate(campaignId, siren, tone)
                        lock.withLock {
                            done++
                            if (problem == null) ready++
                            if (problem != null && problem.isSetupProblem()) stop = problem
                            runCatching { setForeground(info(campaign.name, done, todo.size)) }
                        }
                    }
                }
            }
        }
        stop?.let {
            notifier.failed(campaignId, campaign.name, it)
            return Result.failure()
        }
        if (!preload) notifier.lettersReady(campaignId, ready)
        return Result.success()
    }

    /** Problems that concern every letter (profile, CV, AI), not one company. */
    private fun String.isSetupProblem(): Boolean =
        startsWith("Complète") || startsWith("Valide") || contains("modèle") || contains("Clé") || contains("crédit")

    override suspend fun getForegroundInfo(): ForegroundInfo = info("Embauche-moi", 0, 0)

    private fun info(name: String, done: Int, total: Int) = ForegroundInfo(
        SearchNotifier.PROGRESS_ID,
        notifier.progress(name, SearchProgress(SearchPhase.SCORE, total, 0, done)),
        ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
    )

    companion object {
        /** Letters written at the same time. */
        const val PARALLEL = 6

        /** Letters written ahead of the sort, for the best-scored companies. */
        const val PRELOAD_COUNT = 20
        const val KEY_PRELOAD = "preload"

        fun uniqueName(campaignId: Long) = "letter-batch-$campaignId"

        /** Writes the letters of the best proposals in the background, before the user sorts. */
        fun preload(context: Context, campaignId: Long) {
            val request = androidx.work.OneTimeWorkRequestBuilder<LetterBatchWorker>()
                .setInputData(
                    androidx.work.workDataOf(CompanySearchWorker.KEY_CAMPAIGN_ID to campaignId, KEY_PRELOAD to true),
                )
                .setConstraints(
                    androidx.work.Constraints.Builder().setRequiredNetworkType(
                        androidx.work.NetworkType.CONNECTED,
                    ).build(),
                )
                .build()
            androidx.work.WorkManager.getInstance(context)
                .enqueueUniqueWork(uniqueName(campaignId), androidx.work.ExistingWorkPolicy.APPEND_OR_REPLACE, request)
        }
    }
}
