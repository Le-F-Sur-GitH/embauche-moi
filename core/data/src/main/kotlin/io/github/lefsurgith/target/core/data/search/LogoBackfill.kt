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
import io.github.lefsurgith.target.core.network.source.WikidataLogoClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.HttpUrl.Companion.toHttpUrl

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
    private val wikidata: WikidataLogoClient,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val todo = companies.companiesWithoutLogoCheck(BATCH)
        if (todo.isEmpty()) return Result.success()
        // One Wikidata request for the whole batch: known companies, found by SIREN.
        val known = runCatching { wikidata.lookup(todo.map { it.siren }) }.getOrDefault(emptyMap())
        val slots = Semaphore(PARALLEL)
        coroutineScope {
            todo.forEach { company ->
                launch {
                    slots.withPermit {
                        try {
                            val site = company.validatedSite?.takeIf {
                                company.siteStatus?.startsWith("VALIDATED") ==
                                    true
                            }
                            // 1. The official site's own logo.
                            if (logos.file(company.siren) == null && site != null) {
                                runCatching {
                                    crawler.home(site)?.let { home ->
                                        crawler.logo(home) { logos.save(company.siren, it) }
                                    }
                                }
                            }
                            // 2. The logo registered on Wikidata for this SIREN.
                            val entry = known[company.siren]
                            if (logos.file(company.siren) == null && entry?.logoUrl != null) {
                                wikidata.download(entry.logoUrl!!)?.let { logos.save(company.siren, it) }
                            }
                            // 3. The public icon service on the known website; blurry answers are refused.
                            val website = site?.let { runCatching { it.toHttpUrl() }.getOrNull() } ?: entry?.website
                            if (logos.file(company.siren) == null && website != null) {
                                val icon = WikidataLogoClient.iconService(website)
                                wikidata.download(icon)?.let { logos.save(company.siren, it) }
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
