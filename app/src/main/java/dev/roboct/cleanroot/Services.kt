package dev.roboct.cleanroot.am

import android.content.Context

/**
 * User-controlled services.  Nothing here is started by a background shell
 * script: each action is invoked by the app (or by WatchdogService when the
 * user enabled it) and uses the app's root shell.
 */
object Services {
    private fun prefs(context: Context) =
        context.getSharedPreferences("services_prefs", Context.MODE_PRIVATE)

    fun otaEnabled(context: Context): Boolean = prefs(context).getBoolean("ota_enabled", false)

    fun setOtaEnabled(context: Context, on: Boolean): Boolean {
        prefs(context).edit().putBoolean("ota_enabled", on).apply()
        return applyOta(on)
    }

    fun applyOta(on: Boolean): Boolean {
        val cmd = if (on) {
            // Do NOT bind-mount the APK to /system/bin/true: com.oculus.updater
            // is protected (pm disable-user fails) and crash-loops with
            // Resources.getAssets() NPE, leaving system tombstones.  Point its
            // update URLs to localhost and stop it instead (no crash loop).
            "am force-stop com.oculus.updater 2>/dev/null; " +
                "settings put global ota_update_server_url http://127.0.0.1/; " +
                "settings put global ota_download_url http://127.0.0.1/"
  } else {
    // Clear the URLs first: `pm enable com.oculus.updater` is rejected
    // (protected package) on 488 and must not prevent the URL cleanup.
  "umount /system_ext/priv-app/OSUpdater/OSUpdater.apk 2>/dev/null; " +
  "settings put global ota_update_server_url ''; " +
  "settings put global ota_download_url ''; " +
  "pm enable com.oculus.updater 2>/dev/null || true"
  }
        return Tweaks.runAsRoot(cmd)
    }

    fun otaBlocked(): Boolean =
        Tweaks.runAsRootOutput("settings get global ota_update_server_url").contains("127.0.0.1")

    fun watchdogEnabled(context: Context): Boolean =
        prefs(context).getBoolean("watchdog_enabled", false)

    fun setWatchdogEnabled(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean("watchdog_enabled", on).apply()
    }

    fun watchdogInterval(context: Context): Int =
        prefs(context).getInt("watchdog_interval", 45).coerceIn(10, 600)

    fun setWatchdogInterval(context: Context, seconds: Int) {
        prefs(context).edit().putInt("watchdog_interval", seconds.coerceIn(10, 600)).apply()
    }

    fun navigatorMode(context: Context): String {
        val p = prefs(context)
        // Migration: older builds only had ui_switching (true = Old Dock).
        return p.getString("navigator_mode", null)
            ?: if (p.getBoolean("ui_switching", false)) "dock" else "new"
    }

    /**
     * Single source of truth for the navigator selection:
     *   services_prefs     : navigator_mode = "dock" | "new"  (Navigator screen)
     *   cleanroot_tweaks    : ui_switching  = true | false     (applyEnabled)
     * Both must always be written together.
     */
    fun writeNavigatorSelection(context: Context, mode: String) {
        val dock = mode == "dock"
        prefs(context).edit().putString("navigator_mode", mode).apply()
        Tweaks.prefs(context).edit().putBoolean("ui_switching", dock).apply()
    }

    fun setNavigator(context: Context, mode: String): Boolean {
        val dock = mode == "dock"
        writeNavigatorSelection(context, mode)
        TirLog.write("navigator", "setNavigator($mode)")
        // Old Dock = Navigator disabled via its Gatekeeper flag in VrShell's
        // deviceconfig cache, plus display_evo_override=0, then restart VrShell.
        return OculusPrefs.applyNavigatorMode(context, dock = dock)
    }

    val META_PACKAGES: List<Pair<String, String>> = listOf(
        "com.oculus.updater" to "OTA updater",
        "com.oculus.nux.ota" to "NUX OTA",
        "com.oculus.ovrmonitormetricsservice" to "Metrics service",
        "com.oculus.devicecheckinservice" to "Check-in service",
        "com.oculus.bugreportuploader" to "Bug report uploader",
        "com.oculus.bugreportservice" to "Bug report service",
        "com.meta.federatedcomputing.oculus" to "Federated computing",
        "com.oculus.q4b.mdm" to "Q4B MDM",
        "com.oculus.q4bservice" to "Q4B service",
        "com.oculus.companion.server" to "Companion server",
        "com.oculus.panelapp.devicepairing" to "Device pairing",
    )

    fun disabledPackages(): Set<String> =
        Tweaks.runAsRootOutput("pm list packages -d")
            .lineSequence()
            .map { it.trim() }
            .filter { it.startsWith("package:") }
            .map { it.removePrefix("package:") }
            .toSet()

    fun setMeta(pkg: String, disabled: Boolean): Boolean =
        Tweaks.runAsRoot(if (disabled) "pm disable-user --user 0 $pkg" else "pm enable $pkg")
}
