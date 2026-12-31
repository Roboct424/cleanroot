package dev.roboct.cleanroot.am

import android.content.Context
import android.content.Intent

/**
 * Bundled open-source launcher: Lightning Launcher+ 10.0.1 (GPL-3.0).
 * Source: https://github.com/threethan/LightningLauncher
 *
 * The APK is shipped unmodified in assets/launcher/LightningLauncher.apk;
 * LICENSE and NOTICE.txt are next to it.
 */
object Launcher {
    const val PKG = "com.threethan.launcher"
    const val NAME = "Lightning Launcher+"
    const val SOURCE = "https://github.com/threethan/LightningLauncher"
    private const val TMP_APK = "/data/local/tmp/LightningLauncher.apk"

    fun version(context: Context): String? = runCatching {
        context.packageManager.getPackageInfo(PKG, 0).versionName
    }.getOrNull()

    fun open(context: Context): Boolean {
        val intent = runCatching {
            context.packageManager.getLaunchIntentForPackage(PKG)
        }.getOrNull() ?: Intent().setClassName(PKG, "com.threethan.LightningLauncher")
        if (intent.component == null) return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    /**
     * Copies the bundled APK to /data/local/tmp and installs/updates it via
     * root.  Returns true when the package is installed/updated and visible.
     */
    fun install(context: Context): Boolean {
        return runCatching {
            val tmp = java.io.File(TMP_APK)
            context.assets.open("launcher/LightningLauncher.apk").use { input ->
                tmp.outputStream().use { output -> input.copyTo(output) }
            }
            tmp.setReadable(true, false)
            Tweaks.runAsRoot("pm install -r ${tmp.absolutePath}")
            version(context) != null
        }.getOrDefault(false)
    }
}
