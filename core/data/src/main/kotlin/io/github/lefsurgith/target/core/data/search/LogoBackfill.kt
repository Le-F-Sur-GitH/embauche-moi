package io.github.lefsurgith.target.core.data.search

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import io.github.lefsurgith.target.core.database.dao.CompanyDao
import io.github.lefsurgith.target.core.network.crawl.SiteCrawler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * Fetches the missing logos of companies whose site was validated before logos existed, or whose
 * logo lookup never ran. Light: home page plus a few small images per company, in the background.
 */
@HiltWorker
class LogoBackfillWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val companies: CompanyDao,
    private val crawler: SiteCrawler,
    private val logos: LogoStore,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val todo = companies.companiesNeedingLogo(BATCH)
        if (todo.isEmpty()) return Result.success()
        val slots = Semaphore(PARALLEL)
        coroutineScope {
            todo.forEach { company ->
                launch {
                    slots.withPermit {
                        try {
                            if (logos.file(company.siren) == null) {
                                crawler.home(company.validatedSite!!)?.let { home ->
                                    crawler.logo(home) { logos.save(company.siren, it) }
                                }
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            // Unreachable site: the initials stay; not retried at every start.
                        }
                        companies.setLogoChecked(company.siren, System.currentTimeMillis())
                    }
                }
            }
        }
        // More left: another round, so a long list never blocks the device for long.
        if (todo.size == BATCH) schedule(applicationContext)
        return Result.success()
    }

    companion object {
        private const val NAME = "logo-backfill"
        private const val BATCH = 200
        private const val PARALLEL = 8

        fun schedule(context: Context) {
            val request = OneTimeWorkRequestBuilder<LogoBackfillWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(NAME, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
        }
    }
}
