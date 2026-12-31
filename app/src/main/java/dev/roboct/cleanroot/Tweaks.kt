package dev.roboct.cleanroot.am

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Root state shared by the UI (kept here for the existing callers). */
object RootState {
    var rooted by mutableStateOf(false)
    /** True when root is live but CapEff lacks CAP_SYS_MODULE or CAP_SYS_BOOT. */
    var capsLimited by mutableStateOf(false)
}

/**
 * Thin root-execution helper for the 488-only fork.
 *
 * There is deliberately no command rewriting here: the modern tweak/helper
 * commands live explicitly in [Quest488] and [Launcher].  This object only
 * runs a command as root and stages helper scripts into /data/local/tmp.
 */
object Tweaks {
    @Volatile
    var appContext: Context? = null

    private val HELPER_SCRIPTS = listOf("rainbow.sh", "buildtype.sh", "nometa.sh")

    fun prefs(context: Context): android.content.SharedPreferences =
        context.getSharedPreferences("cleanroot_tweaks", Context.MODE_PRIVATE)

    /**
     * Copy helper scripts to the app dir (legacy location) and to
     * /data/local/tmp.  rootbeer's root can read /data/local/tmp even when
     * CAP_DAC_OVERRIDE is absent; rootShell itself never rewrites paths.
     */
    fun ensureScripts(context: Context) {
        for (name in HELPER_SCRIPTS) {
            try {
                val out = java.io.File(context.filesDir, name)
                context.assets.open("scripts/$name").use { input ->
                    out.outputStream().use { output -> input.copyTo(output) }
                }
                out.setExecutable(true, false)
                val pub = java.io.File("/data/local/tmp/$name")
                runCatching { pub.delete() }
                context.assets.open("scripts/$name").use { input ->
                    pub.outputStream().use { output -> input.copyTo(output) }
                }
                pub.setExecutable(true, false)
                pub.setReadable(true, false)
            } catch (_: Exception) {
            }
        }
    }

    private fun rootShell(context: Context, cmd: String): Pair<Boolean, String> {
        // clean-room: no rb_su/asuid/rootbeer.  /data/local/tmp/su is our own
        // cleanroot binary (su mode); rootd runs with wide caps already.
        val su = dev.roboct.cleanroot.am.root.CleanRoot.SU
        val script = java.io.File(context.cacheDir, "cr_cmd_${System.nanoTime()}.sh")
        runCatching {
            script.writeBytes(cmd.toByteArray())
            script.setReadable(true, false)
            script.setExecutable(true, false)
            val pb = ProcessBuilder(su, "-c", "sh ${script.absolutePath}")
            pb.redirectErrorStream(true)
            val p = pb.start()
            val out = p.inputStream.bufferedReader().readText()
            val code = p.waitFor()
            runCatching { script.delete() }
            if (code == 0) return true to out
        }
        runCatching { script.delete() }
        val serial = runCatching {
            dev.roboct.cleanroot.am.root.AdbBin.firstSerial(dev.roboct.cleanroot.am.root.AdbBin.devices(context).out)
        }.getOrNull()
        if (serial != null) {
            val b64 = android.util.Base64.encodeToString(
                cmd.toByteArray(), android.util.Base64.NO_WRAP,
            )
            val r = dev.roboct.cleanroot.am.root.AdbBin.shell(
                context, serial,
                "echo $b64 | base64 -d > /data/local/tmp/.tcmd; $su -c 'sh /data/local/tmp/.tcmd'",
                timeoutSec = 30,
            )
            if (r.code == 0) return true to r.out
        }
        return false to ""
    }

    fun ensureWide() {
        // cleanroot rootd already runs as uid 0 with wide CapEff; no rb_su.
    }

    fun startGuard(context: Context) {
        // The cleanroot rootd is itself the resident root process; there is
        // no separate guard.sh / su-mirror to start.
        TirLog.write("guard", "cleanroot rootd is resident — no separate guard")
    }

    fun runAsRoot(cmd: String): Boolean {
        val ctx = appContext ?: return false
        RootState.rooted = false
        val one = cmd.replace('\n', ' ').take(180)
        TirLog.write("root", "→ $one")
        return try {
            val (ok, _) = rootShell(ctx, cmd)
            RootState.rooted = ok
            TirLog.write("root", "${if (ok) "OK" else "FAIL"} ← $one")
            ok
        } catch (_: Throwable) {
            RootState.rooted = false
            TirLog.write("root", "FAIL ← $one (exception)")
            false
        }
    }

    fun runAsRootOutput(cmd: String): String {
        val (ok, out) = runAsRootChecked(cmd)
        return if (ok) out else ""
    }

    fun runAsRootChecked(cmd: String): Pair<Boolean, String> {
        val ctx = appContext ?: return false to ""
        RootState.rooted = false
        val one = cmd.replace('\n', ' ').take(180)
        TirLog.write("root", "→ $one")
        return try {
            val (ok, out) = rootShell(ctx, cmd)
            RootState.rooted = ok
            TirLog.write("root", "${if (ok) "OK" else "FAIL"} ← $one")
            ok to out
        } catch (_: Throwable) {
            RootState.rooted = false
            TirLog.write("root", "FAIL ← $one (exception)")
            false to ""
        }
    }
}
