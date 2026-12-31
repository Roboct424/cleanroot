package dev.roboct.cleanroot.am.root

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import dev.roboct.cleanroot.am.CleanrootSettings

class BootRootService : Service() {

    companion object {
        const val ACTION_RUN = "dev.roboct.cleanroot.am.root.action.BOOT_RUN"
        private const val CHANNEL = "boot-root"
        private const val NOTE_ID = 42
        private const val WINDOW_MS = 25L * 60L * 1000L
        @Volatile
        var active = false
    }

    private val io = java.util.concurrent.Executors.newSingleThreadExecutor()
    private var wake: PowerManager.WakeLock? = null
    private var lastKick = 0L
    private var lastToggle = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        // BootRootService logs through Runner/TirLog/apply without any UI;
        // the context must be set here or Cleanroot's journal stays empty.
        dev.roboct.cleanroot.am.Tweaks.appContext = applicationContext
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "root on boot", NotificationManager.IMPORTANCE_LOW)
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null || intent.action != ACTION_RUN) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (!CleanrootSettings.load(this).rootOnBoot) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (active) {
            stopSelf()
            return START_NOT_STICKY
        }
        active = true
        startForeground(NOTE_ID, note("root on boot", "preparing this boot's run"))
        try {
            val pm = getSystemService(POWER_SERVICE) as PowerManager
            wake = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "cleanroot:boot").apply {
                setReferenceCounted(false)
                acquire(WINDOW_MS + 5L * 60L * 1000L)
            }
        } catch (_: Throwable) {
        }
        io.execute { run() }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        if (wake?.isHeld == true) {
            runCatching { wake?.release() }
        }
        io.shutdown()
        active = false
        super.onDestroy()
    }

    private fun note(title: String, text: String): Notification =
        Notification.Builder(this, CHANNEL)
            .setSmallIcon(applicationInfo.icon)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .build()

    private fun updateNote(title: String, text: String) {
        runCatching {
            (getSystemService(NOTIFICATION_SERVICE) as NotificationManager)
                .notify(NOTE_ID, note(title, text))
        }
    }

    private fun canWriteSecure(): Boolean =
        checkSelfPermission(android.Manifest.permission.WRITE_SECURE_SETTINGS) ==
            PackageManager.PERMISSION_GRANTED

    private fun sh(serial: String, cmd: String, timeoutSec: Int = 20): String =
        runCatching {
            AdbBin.shell(this, serial, cmd, timeoutSec = timeoutSec).out
        }.getOrDefault("")

    private fun suAlive(serial: String): Boolean {
        for (su in listOf("su", "/data/local/tmp/su")) {
            if (sh(serial, "$su -c id 2>/dev/null", 20).contains("uid=0")) return true
        }
        return false
    }

    private fun serialAfterConnect(): String? {
        val devs = AdbBin.devices(this).out
        return AdbBin.firstSerial(devs)
    }

    private fun connectEndpoints(): List<String> {
        val eps = mutableListOf("localhost:5555")
        runCatching {
            val mdns = AdbBin.mdnsServices(this).out
            mdns.lineSequence()
                .filter { it.contains("_adb-tls-connect") }
                .forEach { line ->
                    Regex("\\d+\\.\\d+\\.\\d+\\.\\d+:\\d+").findAll(line)
                        .forEach { eps.add(it.value) }
                }
        }
        return eps.distinct()
    }

    private fun awaitSerial(timeoutMs: Long, onProgress: (String) -> Unit): String? {
        val started = SystemClock.elapsedRealtime()
        while (active && SystemClock.elapsedRealtime() - started < timeoutMs) {
            for (ep in connectEndpoints()) {
                runCatching { AdbBin.connect(this, ep) }
                val serial = serialAfterConnect()
                if (serial != null) return serial
            }
            Thread.sleep(1500)
        }
        return serialAfterConnect()
    }

    private fun recoverLink(): String? {
        runCatching { AdbBin.killServer(this) }
        runCatching { AdbBin.startServer(this) }
        return awaitSerial(30_000) { }
    }

    private fun run() {
        val r = Runner.instance
        var title = "root on boot"
        var text = "did not start"
        var ok = false
        var serial = ""
        try {
            r.phase = Runner.Phase.RUNNING
            r.needForce = null
            r.log("EXEC", "boot root service started")
            if (Runner.instance.suAlive()) {
                ok = true
                title = "root active"
                text = "root is live (uid 0)"
                return
            }
            if (!AdbBin.present(this)) {
                text = "adb client missing from the apk"
                return
            }
            AdbBin.startServer(this)

            updateNote("root on boot", "waiting for adb")
            serial = awaitSerial(180_000) { p -> r.log("WARN", p) } ?: ""
            if (serial.isEmpty()) {
                text = "adb did not come up in 3 min"
                return
            }
            r.log("INFO", "adb connected: $serial")

        if (suAlive(serial)) {
            ok = true
            title = "root active"
            text = "root is live (uid 0)"
            return
        }

        if (CleanRoot.isTarget()) {
            updateNote("rooting", "clean-root ${CleanRoot.currentProfileLabel()}")
            r.log("EXEC", "clean-root ${CleanRoot.currentProfileLabel()} selected")
            val ok488 = CleanRoot.run(this, serial) { line -> r.log("EXEC", line) }
            if (ok488) {
                ok = true
                title = "root active"
                text = "root is live (uid 0)"
            } else {
                title = "no root this boot"
                text = "clean-root failed — see /data/local/tmp/cleanroom-root/launch.log"
            }
            return
        }

        // Cleanroot 2 supports only cleanroom profiles; legacy engine/Q2/
        // SukiSU bootstrap was removed (unlicensed upstream code).
        title = "not supported"
        text = "unsupported device/build — Cleanroot 2 supports cleanroom profiles only"
        return
        } catch (t: Throwable) {
            text = "error: $t"
        } finally {
            runCatching {
                if (serial != null) {
                    sh(serial, "cmd power set-fixed-performance-mode-enabled false 2>/dev/null")
                }
            }
            if (ok) {
                runCatching { Runner.instance.probeCaps() }
                r.phase = Runner.Phase.DONE
                r.detail = if (dev.roboct.cleanroot.am.RootState.capsLimited) {
                    "uid=0 - LIMITED CAPS (no CAP_SYS_MODULE/CAP_SYS_BOOT) - root lives until reboot"
                } else {
                    "uid=0 - full caps - SELinux re-enforced - root lives until reboot"
                }
                r.rooted = true
                dev.roboct.cleanroot.am.RootState.rooted = true
                runCatching { dev.roboct.cleanroot.am.Quest488.applyEnabled(this) }
            } else if (r.phase == Runner.Phase.RUNNING) {
                r.phase = Runner.Phase.FAILED
                r.error = text
            }
            r.log(if (ok) "OK" else "ERR", "boot root: $text")
            updateNote(title, text)
            active = false
            stopSelf()
        }
    }
}
