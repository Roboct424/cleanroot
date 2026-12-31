package dev.roboct.cleanroot.am

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.ParcelFileDescriptor
import android.provider.Settings

/**
 * Pre-root shield: an always-on, allowlist-only VPN.
 *
 * Only Meta apps are added with addAllowedApplication(); every other app (and
 * the shell) bypasses the VPN and keeps normal internet.  Meta apps are routed
 * into a tun device with no forwarder, so their IPv4/IPv6/DNS traffic is
 * blackholed.  This works WITHOUT root and survives a failed root attempt.
 */
class ShieldVpnService : VpnService() {
    @Volatile private var tun: ParcelFileDescriptor? = null
    @Volatile private var allowedCount = 0

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Cleanroot pre-root shield", NotificationManager.IMPORTANCE_LOW)
        )
        try { startForeground(NOTE_ID, notification("starting pre-root shield")) } catch (_: Throwable) {}
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try { startForeground(NOTE_ID, notification("starting pre-root shield")) } catch (_: Throwable) {}
        if (!Quest488.enabled(this, "vpn_shield")) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (tun == null) {
            val ok = establishShield()
            val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
            runCatching {
                nm.notify(
                    NOTE_ID,
                    notification(
                        if (ok) "ON — $allowedCount Meta apps isolated (no root needed)"
                        else "not active — open Cleanroot to grant VPN permission"
                    )
                )
            }
        }
        return START_STICKY
    }

    private fun metaPackages(): List<String> {
        val out = LinkedHashSet<String>()
        runCatching {
            val pm = packageManager
            for (p in pm.getInstalledPackages(0)) {
                val n = p.packageName
                if (n == packageName) continue
                if ((n.startsWith("com.oculus.") || n.startsWith("com.oculus") ||
                    n.startsWith("com.meta.") || n.startsWith("com.facebook.") ||
                    n.startsWith("horizonos.")) && p.applicationInfo.uid >= 10000) {
                    out.add(n)
                }
            }
        }
        // Critical fallbacks if the package list is filtered (QUERY_ALL_PACKAGES).
        for (n in FALLBACK) {
            if (n == packageName) continue
            runCatching {
                val ai = packageManager.getApplicationInfo(n, 0)
                if (ai.uid >= 10000) out.add(n)
            }
        }
        return out.sorted()
    }

    private fun establishShield(): Boolean {
        val pkgs = metaPackages()
        if (pkgs.isEmpty()) return false
        return try {
            val b = Builder()
                .setSession("Cleanroot shield — Meta apps blocked")
                .setMtu(1500)
                .addAddress("10.88.0.1", 32)
                .addRoute("0.0.0.0", 0)
                .addAddress("fd00:dead:beef::1", 128)
                .addRoute("::", 0)
                .addDnsServer("10.88.0.53")
                .addDnsServer("fd00:dead:beef::53")
                .setBlocking(true)
                .setConfigureIntent(
                    PendingIntent.getActivity(
                        this, 0, Intent(this, MainActivity::class.java),
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                )
            var added = 0
            for (n in pkgs) {
                try { b.addAllowedApplication(n); added++ } catch (_: Throwable) {}
            }
            if (added == 0) return false
            tun = b.establish()
            allowedCount = added
            tun != null
        } catch (_: Throwable) {
            false
        }
    }

    override fun onRevoke() {
        runCatching { tun?.close() }
        tun = null
        stopSelf()
    }

    override fun onDestroy() {
        runCatching { tun?.close() }
        tun = null
        super.onDestroy()
    }

    private fun notification(text: String): Notification {
        val open = PendingIntent.getActivity(
            this, 1, Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(applicationInfo.icon)
            .setContentTitle("Cleanroot pre-root shield")
            .setContentText(text)
            .setOngoing(true)
            .setContentIntent(open)
            .build()
    }

    companion object {
        private const val CHANNEL = "cleanroot-shield"
        private const val NOTE_ID = 78
        private val FALLBACK = listOf(
            "com.oculus.updater", "com.oculus.horizon", "com.oculus.vrshell",
            "com.oculus.systemux", "com.oculus.store", "com.oculus.accountscenter",
            "com.oculus.ocms", "com.oculus.browser", "com.oculus.userserver2",
            "com.oculus.bugreportuploader", "com.oculus.bugreportservice",
            "com.oculus.ovrmonitormetricsservice", "com.oculus.identitymanagement.service",
            "com.oculus.q4b.mdm", "com.oculus.maintenanceboot",
            "com.meta.systemui", "com.meta.horizonadidservice",
            "com.meta.AccountsCenter.pwa", "com.facebook.horizon",
        )

        fun start(context: Context) {
            runCatching {
                context.startForegroundService(Intent(context, ShieldVpnService::class.java))
            }
        }

        fun stop(context: Context) {
            runCatching { context.stopService(Intent(context, ShieldVpnService::class.java)) }
        }

        /** Best-effort always-on settings; needs WRITE_SECURE_SETTINGS (granted
         *  by tools/preroot-shield.sh or by the post-root pm grant). */
        fun applyAlwaysOn(context: Context): Boolean = runCatching {
            val cr = context.contentResolver
            Settings.Secure.putString(cr, "always_on_vpn_app", context.packageName)
            Settings.Secure.putString(cr, "always_on_vpn_lockdown", "0")
            true
        }.getOrDefault(false)

        /** Remove always-on so the shield does not come back on the next boot. */
        fun clearAlwaysOn(context: Context): Boolean = runCatching {
            val cr = context.contentResolver
            Settings.Secure.putString(cr, "always_on_vpn_app", null)
            Settings.Secure.putString(cr, "always_on_vpn_lockdown", null)
            true
        }.getOrDefault(false)
    }
}
