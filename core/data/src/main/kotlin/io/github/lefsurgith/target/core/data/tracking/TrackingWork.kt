package io.github.lefsurgith.target.core.data.tracking

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.lefsurgith.target.core.database.dao.CompanyDao
import io.github.lefsurgith.target.core.database.dao.MailDao
import io.github.lefsurgith.target.core.model.mail.SendSchedule
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class TrackingScheduler @Inject constructor(@ApplicationContext private val context: Context) {

    /** Periodic IMAP polling (spec 7.5). Updating the period keeps a single job. */
    fun schedule(pollMinutes: Int) {
        val request = PeriodicWorkRequestBuilder<TrackingWorker>(pollMinutes.toLong(), TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(
            context,
        ).enqueueUniquePeriodicWork(TrackingWorker.NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    fun pollNow() {
        val request = OneTimeWorkRequestBuilder<TrackingWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(
            context,
        ).enqueueUniqueWork(TrackingWorker.NAME + "-now", ExistingWorkPolicy.KEEP, request)
    }

    /** Reminder the day before an interview (spec 7.10). */
    fun remind(replyId: Long, atEpochMillis: Long) {
        val request = OneTimeWorkRequestBuilder<InterviewReminderWorker>()
            .setInitialDelay(maxOf(0, atEpochMillis - System.currentTimeMillis()), TimeUnit.MILLISECONDS)
            .setInputData(workDataOf(InterviewReminderWorker.REPLY_ID to replyId))
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork("interview-$replyId", ExistingWorkPolicy.REPLACE, request)
    }
}

@HiltWorker
class TrackingWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val tracker: ReplyTracker,
    private val scheduler: TrackingScheduler,
    private val widget: WidgetSummaryProvider,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        tracker.scheduleReminder = scheduler::remind
        tracker.run()
        widget.refresh()
        return Result.success()
    }

    companion object {
        const val NAME = "reply-tracking"
    }
}

@HiltWorker
class InterviewReminderWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val mail: MailDao,
    private val companies: CompanyDao,
    private val notifier: TrackingNotifier,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val reply = mail.reply(inputData.getLong(REPLY_ID, -1)) ?: return Result.success()
        val app = mail.applicationById(reply.applicationId) ?: return Result.success()
        val at = reply.interviewAt ?: return Result.success()
        val company = companies.get(app.siren)?.legalName ?: app.siren
        val where = listOfNotNull(reply.interviewPlace, reply.interviewLink?.let { "visio" }).joinToString(", ")
        val text = "Le ${FORMAT.format(Instant.ofEpochMilli(at).atZone(SendSchedule.ZONE))}" +
            (if (where.isNotEmpty()) " ($where)" else "") + ". Relisez le briefing et votre pitch."
        notifier.interviewTomorrow(reply.id, company, text, app.siren)
        return Result.success()
    }

    companion object {
        const val REPLY_ID = "reply_id"
        private val FORMAT = DateTimeFormatter.ofPattern("EEEE d MMMM à HH:mm", Locale.FRENCH)
    }
}
