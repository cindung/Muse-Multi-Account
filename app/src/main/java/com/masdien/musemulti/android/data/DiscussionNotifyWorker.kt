package com.masdien.musemulti.android.data

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.masdien.musemulti.android.MainActivity
import java.io.File
import java.util.concurrent.TimeUnit

class DiscussionNotifyWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val store = ConfigStore(File(applicationContext.filesDir, "muse_config"))
        if (!store.getConfig().discussionNotificationsEnabled) {
            return Result.success()
        }
        val driveClient = DriveOAuthClient(EncryptedTokenStore(applicationContext))
        if (!driveClient.isConnected()) {
            return Result.success()
        }

        val snapshot = runCatching { driveClient.fetchBridge() }.getOrElse {
            return Result.retry()
        }

        val prefs = applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val lastSeq = prefs.getInt(KEY_LAST_NOTIFIED_SEQ, 0)
        if (lastSeq == 0) {
            prefs.edit().putInt(KEY_LAST_NOTIFIED_SEQ, snapshot.counter).apply()
            return Result.success()
        }
        if (snapshot.counter <= lastSeq) {
            return Result.success()
        }

        val incoming = snapshot.messages.filter { it.seq > lastSeq && it.from != MuseConstants.DEFAULT_SENDER_ID }
        prefs.edit().putInt(KEY_LAST_NOTIFIED_SEQ, snapshot.counter).apply()
        if (incoming.isEmpty()) {
            return Result.success()
        }

        if (!hasNotificationPermission(applicationContext)) {
            return Result.success()
        }

        val latest = incoming.last()
        val senderName = DriveBridgeProtocol.PARTICIPANT_BY_ID[latest.from]?.name ?: latest.from.ifBlank { "Tim AI" }
        val title = if (incoming.size == 1) {
            "Pesan baru dari $senderName"
        } else {
            "${incoming.size} pesan baru di Ruang Diskusi"
        }
        val body = latest.text.take(140)

        ensureChannel(applicationContext)
        val openIntent = Intent(applicationContext, MainActivity::class.java).apply {
            putExtra(EXTRA_OPEN_DESTINATION, "discussion")
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val pi = PendingIntent.getActivity(
            applicationContext,
            NOTIF_ID,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notif = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_email)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()

        applicationContext.getSystemService(NotificationManager::class.java)?.notify(NOTIF_ID, notif)
        return Result.success()
    }

    companion object {
        const val EXTRA_OPEN_DESTINATION = "open_destination"
        private const val WORK_NAME = "muse_discussion_poll"
        private const val PREFS_NAME = "muse_notify_prefs"
        private const val KEY_LAST_NOTIFIED_SEQ = "last_notified_seq"
        private const val CHANNEL_ID = "muse_discussion_alerts"
        private const val NOTIF_ID = 4201

        fun hasNotificationPermission(context: Context): Boolean {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                    PackageManager.PERMISSION_GRANTED
            } else {
                true
            }
        }

        fun markSeenCounter(context: Context, counter: Int) {
            if (counter <= 0) return
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val prev = prefs.getInt(KEY_LAST_NOTIFIED_SEQ, 0)
            if (counter > prev) {
                prefs.edit().putInt(KEY_LAST_NOTIFIED_SEQ, counter).apply()
            }
        }

        fun syncSchedule(context: Context, enabled: Boolean) {
            runCatching {
                val wm = WorkManager.getInstance(context)
                if (!enabled) {
                    wm.cancelUniqueWork(WORK_NAME)
                } else {
                    val constraints = Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build()
                    val req = PeriodicWorkRequestBuilder<DiscussionNotifyWorker>(15, TimeUnit.MINUTES)
                        .setConstraints(constraints)
                        .build()
                    wm.enqueueUniquePeriodicWork(
                        WORK_NAME,
                        ExistingPeriodicWorkPolicy.UPDATE,
                        req,
                    )
                }
            }
        }

        private fun ensureChannel(context: Context) {
            val nm = context.getSystemService(NotificationManager::class.java) ?: return
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                val ch = NotificationChannel(
                    CHANNEL_ID,
                    "Pesan Baru Ruang Diskusi",
                    NotificationManager.IMPORTANCE_DEFAULT,
                ).apply {
                    description = "Notifikasi saat ada pesan baru dari tim AI di BRIDGE.json."
                }
                nm.createNotificationChannel(ch)
            }
        }
    }
}
