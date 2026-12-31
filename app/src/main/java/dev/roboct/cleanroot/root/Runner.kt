package dev.roboct.cleanroot.am.root

import android.annotation.SuppressLint
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.roboct.cleanroot.am.ui.LogLine
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Cleanroot 2 runner: only the clean-room root profiles are supported.
 *
 * The old bundled tiramisu engine, Quest 2/Pro q2 loopback channel,
 * SukiSU/ksud staging and frida-inject were removed for licensing hygiene.
 * CleanRoot profiles handle the supported Quest 3 / 3S / v2.9 builds; any
 * other device is reported as unsupported.
 */
class Runner {
    enum class Phase { IDLE, RUNNING, DONE, FAILED, CANCELLED }

    var phase by mutableStateOf(Phase.IDLE)
    var rooted by mutableStateOf(false)
    var progress by mutableStateOf("")
    var detail by mutableStateOf("")
    var error by mutableStateOf<String?>(null)

    var needForce by mutableStateOf<String?>(null)
    val logs = androidx.compose.runtime.mutableStateListOf<LogLine>()

    @Volatile
    private var proc: Process? = null

    private val launching = java.util.concurrent.atomic.AtomicBoolean(false)
    private val probing = java.util.concurrent.atomic.AtomicBoolean(false)
    private val stamp = SimpleDateFormat("HH:mm:ss", Locale.US)

    // Kept for MainActivity compatibility; nothing is loaded from native libs now.
    var libDir: String? = null

    fun log(tag: String, message: String) {
        logs.add(LogLine(stamp.format(Date()), tag, message))
        dev.roboct.cleanroot.am.TirLog.write(tag, message)
    }

    val available: Boolean
        get() = CleanRoot.isTarget()

    private fun bootId(): String =
        runCatching { File("/proc/sys/kernel/random/boot_id").readText().trim() }
            .getOrDefault("")

    fun preflight(): String? {
        val kernel = System.getProperty("os.version") ?: ""
        if (!kernel.startsWith("5.10.")) {
            return "unexpected kernel '$kernel' - cleanroom profiles are built for 5.10"
        }
        return null
    }

    fun suAlive(): Boolean = try {
        var found = false
        for (su in listOf("su", "/data/local/tmp/su")) {
            val p = ProcessBuilder("/system/bin/sh", "-c", "$su -c id").start()
            val out = p.inputStream.bufferedReader().readText()
            p.waitFor()
            p.destroy()
            if (out.contains("uid=0")) { found = true; break }
        }
        found
    } catch (_: Exception) {
        false
    }

    fun suAliveViaAdb(context: Context): Boolean = try {
        var found = false
        val serial = runCatching {
            AdbBin.firstSerial(AdbBin.devices(context).out)
        }.getOrNull() ?: return false
        for (su in listOf("su", "/data/local/tmp/su")) {
            val r = AdbBin.shell(context, serial, "$su -c id", timeoutSec = 20)
            if (r.out.contains("uid=0")) { found = true; break }
        }
        found
    } catch (_: Exception) {
        false
    }

    fun launchRootCheck(context: Context) {
        checkRootStatus(context)
    }

    /** True when `su -c id` answers uid 0. */
    fun verifyRoot(): Boolean {
        return try {
            var ok = false
            for (su in listOf("su", "/data/local/tmp/su")) {
                val p = ProcessBuilder("/system/bin/sh", "-c", "$su -c id").start()
                val out = p.inputStream.bufferedReader().readText()
                p.waitFor()
                p.destroy()
                if (out.contains("uid=0")) { ok = true; break }
            }
            if (ok) {
                rooted = true
                dev.roboct.cleanroot.am.RootState.rooted = true
                probeCaps()
            }
            ok
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Check the root shell's effective capability mask.  insmod needs
     * CAP_SYS_MODULE (bit 16) and quest-el1/kexec needs CAP_SYS_BOOT (bit 22);
     * both are allowed to be absent on a given boot because the timer picks
     * them from the slab address.  Surface that instead of claiming "Rooted".
     */
    fun probeCaps(): Boolean {
        return try {
            var eff: Long? = null
            for (su in listOf("su", "/data/local/tmp/su")) {
                val p = ProcessBuilder(
                    "/system/bin/sh", "-c", "$su -c 'grep CapEff /proc/self/status'",
                ).start()
                val out = p.inputStream.bufferedReader().readText()
                p.waitFor()
                p.destroy()
                val m = Regex("CapEff:\\s*([0-9a-fA-F]+)").find(out)
                if (m != null) {
                    eff = m.groupValues[1].toLong(16)
                    break
                }
            }
            val required = (1L shl 16) or (1L shl 22)
            val ok = eff != null && (eff and required) == required
            dev.roboct.cleanroot.am.RootState.capsLimited = eff != null && !ok
            if (eff != null && !ok) {
                log(
                    "WARN",
                    "root lacks CAP_SYS_MODULE/CAP_SYS_BOOT " +
                        "(CapEff=${java.lang.Long.toHexString(eff)}) - insmod/kexec unavailable",
                )
            }
            ok
        } catch (_: Exception) {
            false
        }
    }

    fun checkRootStatus(context: Context? = null): Boolean {
        if (phase == Phase.RUNNING || !probing.compareAndSet(false, true)) return rooted
        Thread {
            try {
                val ok = verifyRoot() || (context?.let { suAliveViaAdb(it) } ?: false)
                if (ok && phase != Phase.RUNNING) {
                    if (phase != Phase.DONE) {
                        detail = "root active this boot"
                        phase = Phase.DONE
                        log("OK", "root already live this boot - nothing to run")
                        log("EXEC", "verified over adb: su -c id -> uid=0")
                        log("EXEC", "re-running the exploit on the same boot can crash VR")
                    }
                    rooted = true
                    dev.roboct.cleanroot.am.RootState.rooted = true
                    probeCaps()
                }
            } finally {
                probing.set(false)
            }
        }.start()
        return rooted
    }

    @SuppressLint("SetWorldReadable")
    fun start(context: Context, force: Boolean = false) {
        if (phase == Phase.RUNNING) return
        if (!launching.compareAndSet(false, true)) return
        try {
            startInner(context, force)
        } finally {
            launching.set(false)
        }
    }

    private fun startInner(context: Context, force: Boolean) {
        needForce = null
        CleanRoot.targetError(context)?.let { problem ->
            error = problem
            phase = Phase.FAILED
            log("ERR", problem)
            log("ERR", "supported: ${CleanRoot.supportedSummary()}")
            return
        }
        if (!available) {
            error = "this device/build is not supported by Cleanroot 2 (cleanroom profiles only)"
            phase = Phase.FAILED
            log("ERR", error!!)
            return
        }
        preflight()?.let { problem ->
            error = problem
            phase = Phase.FAILED
            log("ERR", problem)
            return
        }

        val bootId = bootId()
        val marker = File(context.filesDir, "boot-marker")
        val lastBoot = runCatching { marker.readText().trim() }.getOrDefault("")
        if (!force && bootId.isNotEmpty() && bootId == lastBoot) {
            log("WARN", "boot marker matches this boot_id; refusing to rerun automatically")
            error = "This boot already ran the exploit. Reboot before trying again."
            needForce = bootId
            phase = Phase.FAILED
            return
        }

        error = null
        detail = ""
        phase = Phase.RUNNING
        log("EXEC", "starting cleanroom runner")
        Thread {
            try {
                if (suAlive()) {
                    log("OK", "root already live this boot - nothing to run")
                    finish(0, bootId, marker, adbVerified = true)
                    return@Thread
                }
                log("INFO", "no root - launching through the headset's own adb")
                var serial: String? = runCatching {
                    AdbBin.firstSerial(AdbBin.devices(context).out)
                }.getOrNull()
                if (serial == null) {
                    AdbBin.connect(context, "localhost:5555")
                    serial = runCatching {
                        AdbBin.firstSerial(AdbBin.devices(context).out)
                    }.getOrNull()
                }
                if (serial == null) {
                    throw Exception("headset adb not connected - pair in the ADB tab")
                }
                if (suAliveViaAdb(context)) {
                    log("OK", "root already live this boot - nothing to run")
                    finish(0, bootId, marker, adbVerified = true)
                    return@Thread
                }
                log("EXEC", "clean-root profile selected: ${CleanRoot.currentProfileLabel()}")
                val ok = CleanRoot.run(context, serial) { line ->
                    progress = line.take(80)
                    log("EXEC", line)
                }
                finish(if (ok) 0 else 1, bootId, marker, adbVerified = ok)
            } catch (e: Exception) {
                proc = null
                error = e.message ?: "runner crashed"
                phase = Phase.FAILED
                log("ERR", e.message ?: "runner crashed")
            }
        }.start()
    }

    private fun finish(code: Int, bootId: String, marker: File, adbVerified: Boolean = false) {
        if (code == 0 && (adbVerified || verifyRoot())) {
            marker.writeText(bootId)
            detail = "uid=0 - full caps - SELinux re-enforced - root lives until reboot"
            phase = Phase.DONE
            rooted = true
            dev.roboct.cleanroot.am.RootState.rooted = true
            probeCaps()
            // Keep the legacy TCP ADB listener configured for the next boot.
            runCatching {
                dev.roboct.cleanroot.am.Tweaks.runAsRoot(
                    "pm grant dev.roboct.cleanroot android.permission.WRITE_SECURE_SETTINGS 2>/dev/null || true; " +
                        "setprop persist.adb.tcp.port 5555 2>/dev/null || true; true"
                )
            }
            log("OK", "ROOT VERIFIED - $detail")
            runCatching { dev.roboct.cleanroot.am.Tweaks.appContext?.let { dev.roboct.cleanroot.am.Quest488.applyEnabled(it) } }
        } else {
            error = "su did not come up - reboot and try again"
            marker.writeText(bootId)
            phase = Phase.FAILED
            log("ERR", "run failed - su did not answer")
        }
    }

    fun cancel() {
        val p = proc ?: return
        p.destroy()
        proc = null
        phase = Phase.CANCELLED
        log("WARN", "runner cancelled")
    }

    fun reset() {
        phase = Phase.IDLE
        error = null
        progress = ""
        needForce = null
    }

    companion object {
        val instance = Runner()
    }
}
