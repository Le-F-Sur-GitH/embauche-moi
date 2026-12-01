package io.github.lefsurgith.target.core.data.tracking

import android.content.Context
import android.content.Intent
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.lefsurgith.target.core.database.dao.MailDao
import io.github.lefsurgith.target.core.model.mail.ReplyClass
import io.github.lefsurgith.target.core.model.mail.ReplyRules
import io.github.lefsurgith.target.core.model.mail.SendSchedule
import java.time.Duration
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first

/** Home screen widget content (L10): today's sends, replies, next follow-up. */
data class WidgetSummary(
    val sentToday: Int,
    val plannedToday: Int,
    val replies: Int,
    val positive: Int,
    val nextFollowUp: Long?,
)

@Singleton
class WidgetSummaryProvider @Inject constructor(
    @ApplicationContext private val context: Context,
    private val mail: MailDao,
    private val settings: TrackingSettings,
) {
    var clock: () -> Long = System::currentTimeMillis

    suspend fun summary(): WidgetSummary {
        val now = Instant.ofEpochMilli(clock())
        val dayStart = SendSchedule.dayStart(now).toEpochMilli()
        val dayEnd = dayStart + Duration.ofDays(1).toMillis()
        val apps = mail.observeApplications().first()
        val replies = mail.observeReplies().first().map {
            runCatching { ReplyClass.valueOf(it.classification) }.getOrDefault(ReplyClass.OTHER)
        }
        val prefs = settings.current()
        val nextFollowUp = if (!prefs.followUpEnabled) {
            null
        } else {
            mail.followUpCandidates(sentBefore = Long.MAX_VALUE)
                .mapNotNull { a ->
                    a.sentAt?.let {
                        ReplyRules.addWorkdays(Instant.ofEpochMilli(it), prefs.followUpWorkdays).toEpochMilli()
                    }
                }
                .minOrNull()
        }
        return WidgetSummary(
            sentToday = apps.count { (it.sentAt ?: -1) in dayStart until dayEnd && it.messageId != null },
            plannedToday = apps.count { it.status == "QUEUED" && (it.scheduledAt ?: -1) in dayStart until dayEnd },
            replies = replies.count { it != ReplyClass.AUTO_REPLY && it != ReplyClass.BOUNCE },
            positive = replies.count { it.notifies },
            nextFollowUp = nextFollowUp,
        )
    }

    /** Asks the app's widget to redraw (the widget lives in the app module). */
    fun refresh() {
        context.sendBroadcast(Intent(ACTION_REFRESH).setPackage(context.packageName))
    }

    companion object {
        const val ACTION_REFRESH = "io.github.lefsurgith.target.WIDGET_REFRESH"
    }
}
