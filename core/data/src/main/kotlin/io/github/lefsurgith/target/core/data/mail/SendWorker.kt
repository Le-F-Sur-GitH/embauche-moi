package io.github.lefsurgith.target.core.data.mail

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

/** Sends the due mails, then plans its next run at the next scheduled mail (spec 7.2). */
@HiltWorker
class SendWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val outbox: Outbox,
    private val trackingSettings: io.github.lefsurgith.target.core.data.tracking.TrackingSettings,
    private val tracking: io.github.lefsurgith.target.core.data.tracking.TrackingScheduler,
    private val widget: io.github.lefsurgith.target.core.data.tracking.WidgetSummaryProvider,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val next = outbox.sendDue()
        // Once mails are out, replies are polled periodically (spec 7.5).
        tracking.schedule(trackingSettings.current().pollMinutes)
        widget.refresh()
        if (next != null) outbox.scheduleWork(maxOf(MIN_DELAY_MS, next - System.currentTimeMillis()))
        return Result.success()
    }

    companion object {
        const val NAME = "send-queue"
        private const val MIN_DELAY_MS = 30_000L
    }
}
