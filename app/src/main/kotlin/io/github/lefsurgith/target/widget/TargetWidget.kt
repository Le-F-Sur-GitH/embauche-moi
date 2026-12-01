package io.github.lefsurgith.target.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import io.github.lefsurgith.target.R
import io.github.lefsurgith.target.core.data.tracking.TrackingNotifier
import io.github.lefsurgith.target.core.data.tracking.WidgetSummary
import io.github.lefsurgith.target.core.data.tracking.WidgetSummaryProvider
import io.github.lefsurgith.target.core.model.mail.SendSchedule
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Home screen widget: today's sends, replies, next follow-up (L10). No personal data beyond counts. */
class TargetWidget : AppWidgetProvider() {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Deps {
        fun summary(): WidgetSummaryProvider
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == WidgetSummaryProvider.ACTION_REFRESH) {
            val manager = AppWidgetManager.getInstance(context)
            onUpdate(context, manager, manager.getAppWidgetIds(ComponentName(context, TargetWidget::class.java)))
        }
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        if (ids.isEmpty()) return
        val pending = goAsync()
        val deps = EntryPointAccessors.fromApplication(context.applicationContext, Deps::class.java)
        scope.launch {
            try {
                val summary = runCatching { deps.summary().summary() }.getOrNull()
                ids.forEach { manager.updateAppWidget(it, views(context, summary)) }
            } finally {
                pending.finish()
            }
        }
    }

    private fun views(context: Context, s: WidgetSummary?) =
        RemoteViews(context.packageName, R.layout.widget_target).apply {
            setTextViewText(
                R.id.widget_sent,
                if (s == null) "Target" else "Aujourd'hui : ${s.sentToday} envoyée(s), ${s.plannedToday} programmée(s)",
            )
            setTextViewText(
                R.id.widget_replies,
                if (s ==
                    null
                ) {
                    ""
                } else {
                    "Réponses : ${s.replies}, dont ${s.positive} positive(s)"
                },
            )
            setTextViewText(
                R.id.widget_follow_up,
                s?.nextFollowUp?.let {
                    "Prochaine relance : ${DAY.format(Instant.ofEpochMilli(it).atZone(SendSchedule.ZONE))}"
                }
                    ?: "Aucune relance prévue",
            )
            val open = context.packageManager.getLaunchIntentForPackage(context.packageName)
                ?.putExtra(TrackingNotifier.EXTRA_OPEN, TrackingNotifier.OPEN_TRACKING)
            if (open != null) {
                setOnClickPendingIntent(
                    R.id.widget_root,
                    PendingIntent.getActivity(
                        context,
                        1,
                        open,
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                    ),
                )
            }
        }

    private companion object {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val DAY: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.FRENCH)
    }
}
