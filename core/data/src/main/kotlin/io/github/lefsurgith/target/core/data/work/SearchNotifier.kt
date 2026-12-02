package io.github.lefsurgith.target.core.data.work

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.lefsurgith.target.core.data.search.SearchPhase
import io.github.lefsurgith.target.core.data.search.SearchProgress
import javax.inject.Inject
import javax.inject.Singleton

/** Search notifications: progress while running, then the result. */
@Singleton
class SearchNotifier @Inject constructor(@ApplicationContext private val context: Context) {
    fun ensureChannels() {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_PROGRESS, "Recherche en cours", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Avancement des recherches d'entreprises."
            },
        )
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_RESULT,
                "Résultats de recherche",
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = "Fin d'une recherche d'entreprises."
            },
        )
    }

    fun progress(campaignName: String, progress: SearchProgress?): android.app.Notification {
        ensureChannels()
        val text = when {
            progress == null -> "Préparation…"

            progress.phase == SearchPhase.COLLECT -> "${progress.collected} entreprises collectées"

            progress.phase == SearchPhase.SCORE ->
                "${progress.rejected} notées sur ${progress.collected}, ${progress.kept} proposées"

            else -> "${progress.phase.label} (${progress.collected} entreprises)"
        }
        return NotificationCompat.Builder(context, CHANNEL_PROGRESS)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Recherche : $campaignName")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(0, 0, true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    fun finished(campaignId: Long, campaignName: String, kept: Int, analyzed: Int) {
        post(
            campaignId,
            NotificationCompat.Builder(context, CHANNEL_RESULT)
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle("$kept entreprises retenues")
                .setContentText("$campaignName : $analyzed analysées, $kept passent tous les filtres.")
                .setAutoCancel(true)
                .build(),
        )
    }

    /** "X entreprises prêtes à swiper". */
    fun readyToSwipe(campaignId: Long, campaignName: String, count: Int) {
        post(
            campaignId,
            NotificationCompat.Builder(context, CHANNEL_RESULT)
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle("C'est prêt, grand fou !")
                .setContentText("$count entreprises t'attendent dans le tri.")
                .setContentIntent(open(OPEN_SORT))
                .addAction(0, "Voir le tri", open(OPEN_SORT))
                .setAutoCancel(true)
                .build(),
        )
    }

    /** End of a bulk "Postuler": the letters wait for a read. */
    fun lettersReady(campaignId: Long, count: Int) {
        post(
            campaignId,
            NotificationCompat.Builder(context, CHANNEL_RESULT)
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle("$count lettres prêtes, grand fou")
                .setContentText("Relis-les et envoie-les depuis Candidatures.")
                .setContentIntent(open(OPEN_APPLICATIONS))
                .addAction(0, "Envoyer", open(OPEN_APPLICATIONS))
                .setAutoCancel(true)
                .build(),
        )
    }

    fun failed(campaignId: Long, campaignName: String, message: String) {
        post(
            campaignId,
            NotificationCompat.Builder(context, CHANNEL_RESULT)
                .setContentIntent(open(OPEN_HOME))
                .setSmallIcon(android.R.drawable.stat_notify_error)
                .setContentTitle("Recherche interrompue")
                .setContentText("$campaignName : $message")
                .setAutoCancel(true)
                .build(),
        )
    }

    /** Opens the app on [target] (see MainActivity). */
    private fun open(target: String): android.app.PendingIntent {
        val intent = requireNotNull(context.packageManager.getLaunchIntentForPackage(context.packageName))
            .putExtra(io.github.lefsurgith.target.core.data.tracking.TrackingNotifier.EXTRA_OPEN, target)
            .addFlags(android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP or android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP)
        return android.app.PendingIntent.getActivity(
            context,
            target.hashCode(),
            intent,
            android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    private fun post(campaignId: Long, notification: android.app.Notification) {
        ensureChannels()
        val allowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        if (allowed) NotificationManagerCompat.from(context).notify(RESULT_ID_BASE + campaignId.toInt(), notification)
    }

    companion object {
        const val CHANNEL_PROGRESS = "search_progress"
        const val OPEN_SORT = "sort"
        const val OPEN_APPLICATIONS = "applications"
        const val OPEN_HOME = "home"
        const val CHANNEL_RESULT = "search_result"
        const val PROGRESS_ID = 4_100
        private const val RESULT_ID_BASE = 4_200
    }
}
