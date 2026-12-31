package dev.roboct.cleanroot.am

import android.content.Context
import android.content.SharedPreferences


data class CleanrootSettings(
    val rootOnBoot: Boolean = false,
    val autoLaunch: Boolean = true,
    val launcherOnBoot: Boolean = false,
    val uiScale: Int = 110,
    val themeId: String = "caramel",
    val autoOpenManager: Boolean = true,
    val keepScreenOn: Boolean = true,
    val crashStalls: Int = 0,
    val frida: Boolean = false,
    val allowUnsupportedRoot: Boolean = false,
    val devTimerAsset: String = "auto",
) {
    fun save(context: Context) {
        prefs(context).edit()
            .putBoolean("root_on_boot", rootOnBoot)
            .putBoolean("auto_launch", autoLaunch)
            .putBoolean("launcher_on_boot", launcherOnBoot)
            .putInt("ui_scale", uiScale)
            .putString("theme_id", themeId)
            .putBoolean("auto_open_manager", autoOpenManager)
            .putBoolean("keep_screen_on", keepScreenOn)
            .putInt("crash_stalls", crashStalls)
            .putBoolean("frida", frida)
            .putBoolean("allow_unsupported_root", allowUnsupportedRoot)
            .putString("dev_timer_asset", devTimerAsset)
            .apply()
    }

    companion object {
        fun prefs(context: Context): SharedPreferences =
            context.getSharedPreferences("cleanroot_settings", Context.MODE_PRIVATE)

        fun load(context: Context): CleanrootSettings {
            val p = prefs(context)
            return CleanrootSettings(
                rootOnBoot = p.getBoolean("root_on_boot", false),
                autoLaunch = p.getBoolean("auto_launch", true),
                launcherOnBoot = p.getBoolean("launcher_on_boot", false),
                uiScale = p.getInt("ui_scale", 110),
                themeId = p.getString("theme_id", "caramel") ?: "caramel",
                autoOpenManager = p.getBoolean("auto_open_manager", true),
                keepScreenOn = p.getBoolean("keep_screen_on", true),
                crashStalls = p.getInt("crash_stalls", 0),
                frida = p.getBoolean("frida", false),
                allowUnsupportedRoot = p.getBoolean("allow_unsupported_root", false),
                devTimerAsset = p.getString("dev_timer_asset", "auto") ?: "auto",
            )
        }
    }
}
