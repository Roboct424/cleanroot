package dev.roboct.cleanroot.am

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Single aggregated Cleanroot process journal.
 *
 * App-side processes write here via [write]: Runner / BootRootService (tag
 * ROOT, EXEC, OK, ERR...), Quest488 apply, OculusPrefs, guard/watchdog,
 * Navigator and actions.  The Log tab also tails the rootbeer/guard files in
 * /data/local/tmp so root-side processes report in the same screen.
 */
object TirLog {
    private val lock = Any()
    private val stamp = SimpleDateFormat("HH:mm:ss", Locale.US)
    private const val MAX_BYTES = 512 * 1024

    private fun logFile(context: Context): File = File(context.filesDir, "cleanroot.log")

    fun write(tag: String, message: String) {
        val context = Tweaks.appContext ?: return
        runCatching { android.util.Log.i("Cleanroot", "[$tag] $message") }
        runCatching {
            synchronized(lock) {
                val f = logFile(context)
                f.appendText("${stamp.format(Date())} [$tag] $message\n")
                if (f.length() > MAX_BYTES) {
                    val tail = f.readLines().takeLast(1200)
                    f.writeText(tail.joinToString("\n", postfix = "\n"))
                }
            }
        }
    }

    fun clear(context: Context) {
        runCatching { synchronized(lock) { logFile(context).delete() } }
    }

    private fun tailOf(path: String, tag: String, max: Int = 120): String? = runCatching {
        val f = File(path)
        if (!f.exists() || !f.canRead()) return null
        val lines = f.readLines().filter { it.isNotBlank() }.takeLast(max)
        if (lines.isEmpty()) return null
        "=== $tag · $path ===\n" + lines.joinToString("\n")
    }.getOrNull()

    /** App journal plus tails of root-side logs, newest last. */
    fun readAll(context: Context, includeExternal: Boolean = true): String {
        val sb = StringBuilder()
        val own = runCatching {
            val f = logFile(context)
            if (f.exists() && f.canRead()) f.readLines().takeLast(500) else emptyList()
        }.getOrDefault(emptyList())
        sb.append("=== Cleanroot events · ${own.size} lines ===\n")
        if (own.isEmpty()) {
            sb.append(
                if (includeExternal) "(no events yet — open Root / tweaks to generate them)\n"
                else "(journal cleared — new Cleanroot events will appear here; root logs hidden)\n"
            )
        }
        else sb.append(own.joinToString("\n")).append("\n")

        if (!includeExternal) return sb.toString()
        val external = listOf(
            "/data/local/tmp/cleanroom-root/rootd.log" to "cleanroot · rootd",
            "/data/local/tmp/cleanroom-root/launch.log" to "cleanroot · timer",
            "/data/local/tmp/auto488-adb.log" to "rootbeer · ADB session",
            "/data/local/tmp/auto488-local.log" to "rootbeer · local session",
            "/data/local/tmp/rootbeer_guard.log" to "guard",
            "/data/local/tmp/auto488.log" to "rootbeer · legacy",
        )
        for ((path, tag) in external) {
            tailOf(path, tag)?.let { sb.append("\n").append(it).append("\n") }
        }
        return sb.toString()
    }
}
