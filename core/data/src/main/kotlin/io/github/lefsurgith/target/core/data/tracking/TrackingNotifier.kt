package io.github.lefsurgith.target.core.data.tracking

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Replies, interview reminders and incoming calls (spec 7.5, 7.9, 7.10). */
@Singleton
class TrackingNotifier @Inject constructor(@ApplicationContext private val context: Context) {

    fun reply(applicationId: Long, company: String, label: String, summary: String) = post(
        REPLY_BASE + applicationId.toInt(),
        CHANNEL_REPLIES,
        "$label : $company",
        summary,
        siren = null,
    )

    fun interviewTomorrow(replyId: Long, company: String, text: String, siren: String) = post(
        INTERVIEW_BASE + replyId.toInt(),
        CHANNEL_REPLIES,
        "Entretien demain : $company",
        text,
        siren,
    )

    fun incomingCall(siren: String, title: String, text: String) = post(CALL_ID, CHANNEL_CALLS, title, text, siren)

    private fun post(id: Int, channel: String, title: String, text: String, siren: String?) {
        ensureChannels()
        val allowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        if (!allowed) return
        val builder = NotificationCompat.Builder(context, channel)
            .setSmallIcon(android.R.drawable.stat_notify_chat)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setPriority(
                if (channel ==
                    CHANNEL_CALLS
                ) {
                    NotificationCompat.PRIORITY_HIGH
                } else {
                    NotificationCompat.PRIORITY_DEFAULT
                },
            )
        openApp(siren)?.let { builder.setContentIntent(it) }
        if (siren != null) openApp(siren)?.let { builder.addAction(0, "Briefing", it) }
        NotificationManagerCompat.from(context).notify(id, builder.build())
    }

    /** Opens the app on the tracking tab; with a SIREN, on that company's interview sheet. */
    private fun openApp(siren: String?): PendingIntent? {
        val intent = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return null
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        intent.putExtra(EXTRA_OPEN, OPEN_TRACKING)
        siren?.let { intent.putExtra(EXTRA_SIREN, it) }
        return PendingIntent.getActivity(
            context,
            (siren ?: "tracking").hashCode(),
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    private fun ensureChannels() {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_REPLIES, "Réponses et entretiens", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Réponses positives, entretiens proposés et rappels la veille."
            },
        )
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_CALLS, "Appels d'entreprises", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Appel entrant d'une entreprise à laquelle vous avez écrit."
            },
        )
    }

    companion object {
        const val EXTRA_OPEN = "target.open"
        const val EXTRA_SIREN = "target.siren"
        const val OPEN_TRACKING = "tracking"
        const val CHANNEL_REPLIES = "replies"
        const val CHANNEL_CALLS = "calls"
        private const val REPLY_BASE = 5_000
        private const val INTERVIEW_BASE = 6_000
        private const val CALL_ID = 7_000
    }
}
