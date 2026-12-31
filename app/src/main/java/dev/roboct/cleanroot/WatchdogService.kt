package dev.roboct.cleanroot.am

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import dev.roboct.cleanroot.am.root.BootRootService
import dev.roboct.cleanroot.am.root.Runner

/**
 * Kotlin watchdog managed from Services.  It does not run any shell loop:
 * it checks whether root is alive and asks BootRootService to run the 488
 * rootbeer chain again if it is not.  When OTA blocking is enabled it also
 * restores the bind mount after a component died.
 */
class WatchdogService : Service() {
    @Volatile
    private var running = false
    private var thread: Thread? = null

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Cleanroot watchdog", NotificationManager.IMPORTANCE_LOW)
        )
        startForeground(NOTE_ID, notification("monitoring root and services"))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!running) {
            running = true
            isRunning = true
            thread = Thread({ loop() }, "cleanroot-watchdog").apply {
                isDaemon = true
                start()
            }
        }
        return START_STICKY
    }

    private fun loop() {
        while (running) {
            try {
                if (!Services.watchdogEnabled(this)) break
                val rooted = runCatching { Runner.instance.suAlive() }.getOrDefault(false)
                // Watchdog only watches/keeps an already-rooted setup healthy.
                // It must not start BootRootService while the user is pairing:
                // that restarted adbd and expired the pairing code.
                if (rooted && Services.otaEnabled(this) && !Services.otaBlocked()) {
                    Services.applyOta(true)
                }
                val ok = Services.otaEnabled(this) == false || Services.otaBlocked()
                val text = if (rooted) {
                    "root live" + if (ok) " · OTA guard ok" else " · OTA guard pending"
                } else "no root — open Cleanroot and press Root"
                (getSystemService(NOTIFICATION_SERVICE) as NotificationManager)
                    .notify(NOTE_ID, notification(text))
            } catch (_: Throwable) {
            }
            try {
                Thread.sleep(Services.watchdogInterval(this) * 1000L)
            } catch (_: InterruptedException) {
                break
            }
        }
        stopSelf()
    }

    private fun notification(text: String): Notification =
        Notification.Builder(this, CHANNEL)
            .setSmallIcon(applicationInfo.icon)
            .setContentTitle("Cleanroot watchdog")
            .setContentText(text)
            .setOngoing(true)
            // Tap the ongoing notification to bring Cleanroot back to front.
            .setContentIntent(
                PendingIntent.getActivity(
                    this,
                    0,
                    Intent(this, MainActivity::class.java).addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                    ),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
            )
            .build()

    override fun onDestroy() {
        running = false
        isRunning = false
        thread?.interrupt()
        thread = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val CHANNEL = "cleanroot-watchdog"
        private const val NOTE_ID = 77
        @Volatile
        var isRunning = false
            private set

        fun start(context: Context) {
            runCatching {
                context.startForegroundService(Intent(context, WatchdogService::class.java))
            }
        }

        fun stop(context: Context) {
            runCatching { context.stopService(Intent(context, WatchdogService::class.java)) }
        }
    }
}
