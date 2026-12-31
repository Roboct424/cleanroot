package dev.roboct.cleanroot.am.root

import android.content.Context
import android.os.Build
import dev.roboct.cleanroot.am.CleanrootSettings
import dev.roboct.cleanroot.am.Tweaks
import java.io.File

/**
 * Clean-room root for Quest 3: 488 profile and v2.9 (526…) profile.
 *
 * No rootbeer files are used.  The MIT timer primitive (timer_clean_488.c)
 * gives uid 0; our own `cleanroot daemon` (GPL-3.0) then serves su over a
 * Unix socket.  A copy of our binary at /data/local/tmp/su makes the rest of
 * the app's existing `su ... -c` calls work unchanged.
 */
object CleanRoot {
    const val SU = "/data/local/tmp/su"
    const val DIR = "/data/local/tmp/cleanroom-root"
    const val SUPPORTED_DEVICE = "eureka"
    private const val REMOTE_SU = "$DIR/su"

    data class Profile(
        val label: String,
        val device: String,
        val kernels: Set<String>,
        val builds: Set<String>,
        val timerAsset: String,
    )

    val PROFILE_488 = Profile(
        label = "488",
        device = "eureka",
        kernels = setOf("5.10.246-gd018cc32fc4f"),
        builds = setOf("52433670048800520"),
        timerAsset = "timer",
    )

    // OCT-V29-PORT.md: g74b2 = 8 builds, g069 = 1 build; same three link
    // addresses for both, one timer_v29 binary covers both kernels.
    val PROFILE_V29 = Profile(
        label = "v29 (526…)",
        device = "eureka",
        kernels = setOf("5.10.252-g74b2e12baa96", "5.10.252-g069503b55c4a"),
        builds = setOf(
            "52641960013400520", "52641960018200520", "52641960020000520",
            "52641960021500520", "52641960026500520", "52641960028000520",
            "52641960030600520", "52641960031600520", "52641960034500520",
        ),
        timerAsset = "timer_v29",
    )

    // Public Lantern profile (g6deb/g5f77) for Quest 3 and Quest 3S.
    val PROFILE_PUBLIC_Q3 = Profile(
        label = "public 531… (Q3)",
        device = "eureka",
        kernels = setOf("5.10.252-g6deb404545b9", "5.10.252-g5f77d6a0d7d3"),
        builds = setOf("53145330026600520", "53145330033300520", "53145330037100520"),
        timerAsset = "timer_public",
    )

    val PROFILE_PUBLIC_Q3S = Profile(
        label = "public 418… (Q3S)",
        device = "panther",
        kernels = setOf(
            "5.10.252-g6deb404545b9", "5.10.252-g5f77d6a0d7d3", "5.10.252-g3da587732ff5"
        ),
        builds = setOf("4183210021300610", "4183210012200610", "4183210024500610"),
        timerAsset = "timer_public_3s",
    )

    val PROFILES = listOf(PROFILE_488, PROFILE_V29, PROFILE_PUBLIC_Q3, PROFILE_PUBLIC_Q3S)
    private val COMMON_ASSETS =
        listOf("capfix_488", "cleanroot", "start-rootd.sh", "resetprop", "prop.sh")
    private val STAGE_FILES = listOf("timer") + COMMON_ASSETS

    fun kernelRelease(): String = (System.getProperty("os.version") ?: "").trim().ifEmpty {
        try {
            File("/proc/version").readText().trim()
        } catch (_: Throwable) {
            ""
        }
    }

    fun profileFor(kernel: String, device: String, build: String): Profile? {
        return PROFILES.firstOrNull { it.device == device && kernel in it.kernels && build in it.builds }
    }

    /** Pure gate + dev bypass. allowUnsupported is only ever true from the
     *  experimental Settings toggle; devTimerAsset can force an asset. */
    fun resolveProfile(
        kernel: String,
        device: String,
        build: String,
        allowUnsupported: Boolean = false,
        devTimerAsset: String = "auto",
    ): Profile? {
        if (device != "eureka" && device != "panther" && !allowUnsupported) return null
        profileFor(kernel, device, build)?.let { return it }
        if (!allowUnsupported) return null
        val asset = when (devTimerAsset) {
            "timer", "timer_v29" -> devTimerAsset
            else -> when {
                kernel.startsWith("5.10.246") -> "timer"
                kernel.contains("g6deb") || kernel.contains("g5f77") ->
                    if (device == "panther") "timer_public_3s" else "timer_public"
                kernel.startsWith("5.10.252") -> "timer_v29"
                else -> "timer_v29"
            }
        }
        return Profile("dev-bypass ($asset)", device, setOf(kernel), setOf(build), asset)
    }

    private fun allowBypass(): Boolean {
        val ctx = Tweaks.appContext ?: return false
        return runCatching { CleanrootSettings.load(ctx).allowUnsupportedRoot }.getOrDefault(false)
    }

    private fun devAssetSetting(): String {
        val ctx = Tweaks.appContext ?: return "auto"
        return runCatching { CleanrootSettings.load(ctx).devTimerAsset }.getOrDefault("auto")
    }

    fun supportedSummary(): String =
        "Quest 3 (eureka): 488 build 52433670048800520 / 5.10.246-gd018cc32fc4f (stable); " +
            "9 v2.9 builds 526419600134..31600520 + 52641960034500520 / 5.10.252-g74b2e12baa96|g069503b55c4a (alpha); " +
            "public 53145330026600520/53145330033300520/53145330037100520 / 5.10.252-g6deb404545b9|g5f77d6a0d7d3 (alpha); " +
            "Quest 3S (panther): 4183210021300610/4183210012200610 (g6deb/g5f77), " +
            "4183210024500610 (g3da, CVE-2026-52910) (alpha)"

    /** Gate: device eureka + known (kernel, build) pair. */
    fun targetError(context: Context? = null): String? {
        val device = Build.DEVICE
        val build = Build.VERSION.INCREMENTAL
        val kernel = kernelRelease()
        val bypass = if (context != null) {
            runCatching { CleanrootSettings.load(context).allowUnsupportedRoot }.getOrDefault(false)
        } else {
            allowBypass()
        }
        if (device != "eureka" && device != "panther" && !bypass)
            return "unsupported device '$device': this build supports Quest 3 (eureka) and Quest 3S (panther)"
        if (resolveProfile(kernel, device, build, bypass, devAssetSetting()) == null)
            return "unsupported build/kernel '$build' / '$kernel'; supported: ${supportedSummary()}"
        return null
    }

    fun isTarget(): Boolean = targetError() == null

    fun currentProfileLabel(): String =
        resolveProfile(kernelRelease(), Build.DEVICE, Build.VERSION.INCREMENTAL, allowBypass(), devAssetSetting())?.label
            ?: "unsupported"

    private fun bootId(): String = try {
        File("/proc/sys/kernel/random/boot_id").readText().trim()
    } catch (_: Throwable) {
        ""
    }

    private fun stage(context: Context, profile: Profile): File {
        val dir = File(context.cacheDir, "cleanroom").apply { mkdirs() }
        for (name in COMMON_ASSETS) {
            val out = File(dir, name)
            context.assets.open("cleanroom/$name").use { input ->
                out.outputStream().use { output -> input.copyTo(output) }
            }
            out.setReadable(true, false)
            out.setExecutable(true, false)
        }
        val timer = File(dir, "timer")
        context.assets.open("cleanroom/${profile.timerAsset}").use { input ->
            timer.outputStream().use { output -> input.copyTo(output) }
        }
        timer.setReadable(true, false)
        timer.setExecutable(true, false)
        return dir
    }

    private fun push(context: Context, serial: String, dir: File, onLine: (String) -> Unit): Boolean {
        AdbBin.shell(
            context, serial,
            "mkdir -p $DIR; chmod 777 $DIR; " +
                "rm -f $DIR/rootd.sock $DIR/rootd.log $DIR/launch.log $DIR/su 2>/dev/null; true",
            20,
        )
        for (name in STAGE_FILES) {
            val r = AdbBin.push(context, serial, File(dir, name).absolutePath, "$DIR/$name")
            if (!r.ok()) {
                onLine("cleanroot push failed: $name: ${r.oneLine()}")
                return false
            }
        }
        // /data/local/tmp/su + $DIR/su are copies of our own cleanroot
        // binary; su mode is selected by argv[0].
        val r1 = AdbBin.push(context, serial, File(dir, "cleanroot").absolutePath, SU)
        val r2 = AdbBin.push(context, serial, File(dir, "cleanroot").absolutePath, REMOTE_SU)
        if (!r1.ok() || !r2.ok()) {
            onLine("cleanroot su shim push failed")
            return false
        }
        val chmod = AdbBin.shell(
            context, serial,
            "chmod 755 $DIR/timer $DIR/capfix_488 $DIR/cleanroot $DIR/start-rootd.sh $DIR/resetprop $DIR/prop.sh $DIR/su $SU 2>/dev/null; " +
                "chmod 777 $DIR; echo OK",
            30,
        )
        if (!chmod.out.contains("OK")) {
            onLine("cleanroot chmod failed: ${chmod.oneLine()}")
            return false
        }
        return true
    }

    /** Stage the clean-room binaries and start rootd through the MIT timer. */
    fun run(context: Context, serial: String, onLine: (String) -> Unit): Boolean {
        dev.roboct.cleanroot.am.TirLog.write("cleanroot", "start ADB session serial=$serial")
        return try {
            targetError()?.let { problem ->
                onLine("cleanroot: $problem")
                return false
            }
            // Rootbeer rule (RootSession.kt:861-871): a failed/parked timer
            // must never be followed by another plant in the same boot.
            val live = AdbBin.shell(context, serial, "$SU -c id 2>/dev/null", 15).out
            if (live.contains("uid=0")) {
                onLine("clean root already live (uid=0) — no new timer")
                return true
            }
            val timers = AdbBin.shell(context, serial, "pidof timer 2>/dev/null", 10).out.trim()
            if (timers.isNotEmpty()) {
                onLine(
                    "REFUSED: a timer process from an earlier attempt is still alive (pid " +
                        "${timers.take(32)}). It is parked deliberately after a failed plant " +
                        "and must not be run again in this boot. Reboot the headset, reconnect " +
                        "ADB, then tap Retry."
                )
                return false
            }
            val daemons = AdbBin.shell(context, serial, "pidof cleanroot 2>/dev/null", 10).out.trim()
            if (daemons.isNotEmpty()) {
                onLine(
                    "REFUSED: a cleanroot daemon from an earlier attempt is still alive (pid " +
                        "${daemons.take(32)}) but su is not answering. Do not start a second " +
                        "plant; reboot the headset and tap Retry."
                )
                return false
            }
            val bid = bootId()
            val marker = File(context.filesDir, "cleanroot-attempt-boot")
            if (bid.isNotEmpty() && marker.exists() && marker.readText().trim() == bid) {
                onLine(
                    "REFUSED: this boot already attempted cleanroot once. A second plant in " +
                        "one boot can crash the kernel; reboot the headset before retrying."
                )
                return false
            }
            val profile = resolveProfile(
                kernelRelease(), Build.DEVICE, Build.VERSION.INCREMENTAL, allowBypass(), devAssetSetting()
            )
                ?: run {
                    onLine("cleanroot: no profile for this kernel/build")
                    return false
                }
            val dir = stage(context, profile)
            onLine("staging clean-root ${profile.label} (${profile.timerAsset} + cleanroot)")
            if (!push(context, serial, dir, onLine)) return false
            // Mark only after staging/push succeeded, immediately before the
            // single timer launch of this boot.
            if (bid.isNotEmpty()) runCatching { marker.writeText(bid) }
            AdbBin.shell(
                context, serial,
                "nohup setsid $DIR/timer caps run $DIR/start-rootd.sh " +
                    "> $DIR/launch.log 2>&1 </dev/null & echo STARTED",
                30,
            )
            onLine("cleanroot dispatched")
            var shown = 0
            for (i in 1..90) {
                Thread.sleep(2000)
                val su = AdbBin.shell(
                    context, serial,
                    "$SU -c id 2>/dev/null",
                    15,
                ).out
                if (su.contains("uid=0")) {
                    onLine("clean root live (uid=0)")
                    return true
                }
                if (i == 10 || i == 25 || i == 45) {
                    val logOut = AdbBin.shell(
                        context, serial,
                        "tail -n 4 $DIR/launch.log 2>/dev/null; tail -n 2 $DIR/rootd.log 2>/dev/null",
                        10,
                    ).out
                    val lines = logOut.lines().map { it.trim() }.filter { it.isNotEmpty() }
                    if (lines.size > shown) {
                        for (line in lines.takeLast(minOf(3, lines.size - shown))) onLine(line.take(120))
                        shown = lines.size
                    }
                }
            }
            onLine("cleanroot did not reach su in time — check $DIR/launch.log")
            false
        } catch (t: Throwable) {
            onLine("cleanroot failed: ${t.message ?: t}")
            false
        }
    }
}
