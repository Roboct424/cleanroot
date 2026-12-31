package dev.roboct.cleanroot.am

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.VpnService
import dev.roboct.cleanroot.am.root.BootRootService
import java.io.File

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED ||
            intent.action == Intent.ACTION_USER_PRESENT ||
            intent.action == Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            // Always leave a tap-to-open notification, even when root_on_boot
            // and watchdog are off and auto-launch is blocked by the system.
            RescueService.start(context)
            // Pre-root shield: if VPN consent/always-on was configured, make
            // sure the blackhole VPN is up even when root fails or is off.
            runCatching {
                if (Quest488.enabled(context, "vpn_shield") &&
                    VpnService.prepare(context) == null
                ) ShieldVpnService.start(context)
            }
        }
        val settings = CleanrootSettings.load(context)
        if (intent.action == Intent.ACTION_USER_PRESENT) {
            if (settings.autoLaunch) launchMain(context, settings)
            return
        }
        if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            // After an in-place update the process is gone; reopen the app
            // (and its launcher trampoline if configured) automatically.
            if (settings.autoLaunch) launchMain(context, settings)
            return
        }
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        if (settings.autoLaunch) launchMain(context, settings)
        if (!settings.rootOnBoot) return
        val pending = File(context.filesDir, "run-pending")
        val runStart = File(context.filesDir, "run-start")
        val lastRunStart = if (runStart.exists())
            runStart.readText().trim().toLongOrNull() ?: 0L else 0L
        val now = System.currentTimeMillis()
        if (pending.exists() || lastRunStart in 1..(now - CRASH_WINDOW_MS)) {
            pending.delete()
            runStart.delete()
            var updated = settings.copy(crashStalls = settings.crashStalls + 1)
            if (updated.crashStalls >= CRASH_STALLS_BEFORE_OFF) {
                updated = updated.copy(rootOnBoot = false, crashStalls = 0)
            }
            updated.save(context)
            if (updated.crashStalls >= CRASH_STALLS_BEFORE_OFF - 1 && !updated.rootOnBoot) return
        } else if (settings.crashStalls != 0) {
            settings.copy(crashStalls = 0).save(context)
        }
        try {
            val svc = Intent(context, BootRootService::class.java)
                .setAction(BootRootService.ACTION_RUN)
            context.startForegroundService(svc)
        } catch (_: Throwable) {
            runCatching {
                context.startService(
                    Intent(context, BootRootService::class.java)
                        .setAction(BootRootService.ACTION_RUN)
                )
            }
        }
        if (Services.watchdogEnabled(context)) {
            WatchdogService.start(context)
        }
    }

    private fun launchMain(context: Context, settings: CleanrootSettings) {
        runCatching {
            val launch = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
                setClassName(context.packageName, "dev.roboct.cleanroot.am.MainActivity")
                // Android blocks launching another package from a background
                // receiver; let the foreground activity open Lightning instead.
                putExtra("open_launcher", settings.launcherOnBoot)
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                )
            }
            context.startActivity(launch)
        }
    }

    companion object {
        private const val CRASH_WINDOW_MS = 90_000L
        private const val CRASH_STALLS_BEFORE_OFF = 3
    }
}
