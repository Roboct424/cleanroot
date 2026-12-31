package dev.roboct.cleanroot.am

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder

/**
 * Always-available rescue entry point.
 *
 * The user must be able to open Cleanroot from the headset even after the
 * activity was closed, without Lightning Launcher and without a deep link.
 * This foreground service posts an ongoing, tap-to-open notification and is
 * started on boot, unlock, package replacement and whenever the UI opens.
 */
class RescueService : Service() {
    companion object {
        private const val CHANNEL = "rescue"
        private const val NOTE_ID = 43
        private const val CHANNEL_NAME = "Cleanroot quick access"

        /** Must match the activity declared in AndroidManifest. */
        private fun openIntent(context: Context): Intent =
            Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
                setClassName(context.packageName, "dev.roboct.cleanroot.am.MainActivity")
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                )
            }

        fun start(context: Context) {
            runCatching {
                val i = Intent(context, RescueService::class.java)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(i)
                } else {
                    context.startService(i)
                }
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, CHANNEL_NAME, NotificationManager.IMPORTANCE_DEFAULT)
                    .apply { description = "Tap to open Cleanroot 488" }
            )
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val pi = PendingIntent.getActivity(
            this, NOTE_ID, openIntent(this),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val open = Notification.Action.Builder(null, "Open Cleanroot", pi).build()
        val n = Notification.Builder(this, CHANNEL)
            .setSmallIcon(applicationInfo.icon)
            .setContentTitle("Cleanroot 488")
            .setContentText("Tap to open · root, tweaks, logs")
            .setContentIntent(pi)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_STATUS)
            .addAction(open)
            .build()
        startForeground(NOTE_ID, n)
        return START_STICKY
    }
}
