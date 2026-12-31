package dev.roboct.cleanroot.am

import android.content.Context
import android.content.Intent
import android.net.VpnService
import java.io.File

/**
 * Modern Quest 488 feature set.  Every command is explicit and visible.
 * Enabled toggles are re-applied after root and on app start ([applyEnabled]).
 *
 * Restored from the upstream tweak list with working 488 implementations:
 * No Meta, UI Switching, Navigator Fog, Teleport, Home Installer, Protect
 * Persist, Cleanup, Wireless ADB, USB Interceptor, Kill Switch, Gamepad /
 * Hands+Controllers / No Controller Requirement (via the patched
 * oculuspreferences helper).
 */
object Quest488 {
    data class Toggle(val id: String, val title: String, val desc: String)
    data class Action(val id: String, val title: String, val desc: String)


    private const val NO_META_OFF =
        "pkill -9 -f '[n]ometa.sh' 2>/dev/null; " +
            "/system/bin/pkill -9 -f '[n]ometa.sh' 2>/dev/null; " +
            "rm -f /dev/.nometa_running /dev/.nometa.pid /dev/.nometa_empty.rc; " +
            "umount /system_ext/priv-app/OSUpdater/OSUpdater.apk 2>/dev/null; " +
            "umount /product/priv-app/Q4BService/Q4BService.apk 2>/dev/null; " +
            "umount /system_ext/priv-app/CompanionServer/CompanionServer.apk 2>/dev/null; " +
            "pm enable com.oculus.updater; pm enable com.oculus.nux.ota; " +
            "pm enable com.oculus.ovrmonitormetricsservice; pm enable com.oculus.devicecheckinservice; " +
            "pm enable com.oculus.bugreportuploader; pm enable com.oculus.bugreportservice; " +
            "pm enable com.meta.federatedcomputing.oculus; pm enable com.oculus.q4b.mdm; " +
            "pm enable com.oculus.q4bservice; pm enable com.oculus.companion.server; " +
            "pm enable com.oculus.panelapp.devicepairing"

    val toggles: List<Toggle> = listOf(
        Toggle("ui_switching", "Old Dock (UI Switching)",
            "Old Dock / new Navigator; patches Navigator Gatekeeper flag and restarts VrShell"),
        Toggle("proximity", "Disable Proximity Sensor",
            "Keeps the headset awake; OFF restores the real proximity sensor"),
        Toggle("spoof_build", "Spoof Build Type",
            "ro.build.type=userdebug until disabled; restarts the interface"),
        Toggle("rainbow_led", "Rainbow LED",
            "Cycles the status LED through a clean-room RGB sweep"),
        Toggle("captive_portal", "Disable Captive Portal",
            "Allows Wi-Fi networks without internet access"),
        Toggle("guardian", "Disable Guardian",
            "Pauses the Guardian boundary system"),
        Toggle("no_meta", "No Meta",
            "Disables Meta metrics / bug-report / ads-ID packages and telemetry",
            ),
        Toggle("panel_scaling", "Fixed Panel Scaling",
            "Makes floating panels change size with distance"),
        Toggle("infinite_panels", "Raise Panel Limit",
            "Allows up to 12 floating panels instead of 3"),
        Toggle("navigator_fog", "Navigator Fog",
            "Enables the fog effect in Navigator"),
        Toggle("teleport", "Teleport Anywhere",
            "Enables teleporting anywhere in the home environment"),
        Toggle("gamepad", "Enable Gamepad Mode",
            "Unlocks the Xbox gamepad option; finish the tutorial in Meta Settings"),
        Toggle("multimodal", "Hands + Controllers",
            "Use hand tracking and controllers at the same time"),
        Toggle("controller_req", "No Controller Requirement",
            "Allows launching VR apps without controllers"),
        Toggle("wifi_adb", "Wireless ADB (TCP 5555)",
            "Keeps the legacy TCP ADB listener on port 5555"),
        Toggle("usb_interceptor", "USB Interceptor",
            "Automatically enables MTP when USB is connected"),
        Toggle("kill_switch", "Internet Kill Switch",
        "Blocks outgoing traffic: iptables REJECT; falls back to a blackhole default route when NET_RAW is unavailable (needs NET_ADMIN)"),
        Toggle("vpn_shield", "VPN Hole at Start (Meta Blackhole)",
            "Pre-root always-on VPN: only Meta apps are routed into a blackhole; all other apps stay online. Works without root and survives reboot/root failure."),
        Toggle("protect_persist", "Protect Persist",
            "Backs up persist to /sdcard and makes the partition read-only"),
    )

    val actions: List<Action> = listOf(
        Action("soft_reboot", "Restart Interface",
            "Restarts zygote / VR shell without a full reboot"),
        Action("home_installer", "Home Installer",
            "Re-installs hidden environment / duck / home packages"),
        Action("cleanup", "Services Patcher Cleanup",
            "Removes the legacy /data/adb/tiramisu/services folder"),
    )

    private val COMMANDS: Map<String, Pair<String, String>> = mapOf(
        "proximity" to (
            "am broadcast -a com.oculus.vrpowermanager.prox_close" to
                "am broadcast -a com.oculus.vrpowermanager.automation_disable"
            ),
        "guardian" to (
            "setprop debug.oculus.guardian_pause 1" to
                "setprop debug.oculus.guardian_pause 0"
            ),
        "captive_portal" to (
            "settings put global captive_portal_detection_enabled 0; " +
                "settings put global captive_portal_mode 0" to
                "settings put global captive_portal_detection_enabled 1; " +
                "settings put global captive_portal_mode 1"
            ),
        "panel_scaling" to (
            "setprop debug.oculus.forcePanelGeometry 1" to
                "setprop debug.oculus.forcePanelGeometry 0"
            ),
        "infinite_panels" to (
            "setprop debug.oculus.panels_limit 12" to
                "setprop debug.oculus.panels_limit 3"
            ),
        "navigator_fog" to (
            "setprop debug.oculus.navigator_fog 1" to
                "setprop debug.oculus.navigator_fog 0"
            ),
        "teleport" to (
            "setprop debug.oculus.teleport 1" to
                "setprop debug.oculus.teleport 0"
            ),
        "ui_switching" to (
            "setprop debug.oculus.navigatorUI dock" to
                "setprop debug.oculus.navigatorUI navigator"
            ),
  "wifi_adb" to (
    "sh /data/local/tmp/cleanroom-root/prop.sh persist.adb.tcp.port 5555 persist" to
    "sh /data/local/tmp/cleanroom-root/prop.sh persist.adb.tcp.port -1 persist"
  ),
  "usb_interceptor" to (
    ("sh /data/local/tmp/cleanroom-root/prop.sh persist.sys.usb.config mtp,adb persist; " +
      "sh /data/local/tmp/cleanroom-root/prop.sh sys.usb.config mtp,adb") to
    ("sh /data/local/tmp/cleanroom-root/prop.sh persist.sys.usb.config adb persist; " +
      "sh /data/local/tmp/cleanroom-root/prop.sh sys.usb.config adb")
  ),
        "kill_switch" to (
            ("iptables -I OUTPUT -j REJECT 2>/dev/null; " +
                "if iptables -C OUTPUT -j REJECT 2>/dev/null; then echo KS_IPTABLES; " +
                "else ip route add blackhole default metric 1000 2>/dev/null; " +
                "ip route show 2>/dev/null | grep -q 'blackhole default metric 1000' && echo KS_ROUTE; fi") to
            ("iptables -D OUTPUT -j REJECT 2>/dev/null; " +
                "ip route del blackhole default metric 1000 2>/dev/null; true")
        ),
        "protect_persist" to (
            "dd if=/dev/block/bootdevice/by-name/persist of=/sdcard/persist-backup.img bs=4M; " +
                "blockdev --setro /dev/block/bootdevice/by-name/persist" to
                "blockdev --setrw /dev/block/bootdevice/by-name/persist"
            ),
        "no_meta" to (
            "if ! ps -A -o ARGS 2>/dev/null | grep '[n]ometa.sh --loop' >/dev/null 2>&1; then " +
                "rm -f /dev/.nometa_running; setsid sh /data/local/tmp/nometa.sh " +
                "</dev/null >/dev/null 2>&1 3>&- 4>&- 5>&- 6>&- 7>&- 8>&- 9>&- & fi" to
                NO_META_OFF
            ),
    )

    fun enabled(context: Context, id: String): Boolean =
        Tweaks.prefs(context).getBoolean(id, id == "vpn_shield")

    fun set(context: Context, id: String, on: Boolean): Boolean {
        TirLog.write("toggle", "→ $id ${if (on) "ON" else "OFF"}")
        val t0 = System.currentTimeMillis()
        val ok = execute(context, id, on)
        val ms = System.currentTimeMillis() - t0
        if (ok) {
            Tweaks.prefs(context).edit().putBoolean(id, on).apply()
            if (id == "ui_switching") {
                Services.writeNavigatorSelection(context, if (on) "dock" else "new")
                OculusPrefs.restartVrShell(context)
            }
        }
        TirLog.write(
            "toggle",
            "${if (ok) "OK" else "FAIL"} ← $id ${if (on) "ON" else "OFF"} (${ms}ms, prefs ${if (ok) "saved" else "not saved"})",
        )
        return ok
    }

    private fun execute(context: Context, id: String, on: Boolean): Boolean = when (id) {
        "spoof_build" -> {
            Tweaks.ensureScripts(context)
            Tweaks.runAsRoot("/data/local/tmp/buildtype.sh ${if (on) "userdebug" else "user"}")
        }
        "rainbow_led" -> {
            Tweaks.ensureScripts(context)
            Tweaks.runAsRoot(rainbowCommand(on))
        }
        "no_meta" -> {
            Tweaks.ensureScripts(context)
            val pair = COMMANDS.getValue(id)
            Tweaks.runAsRoot(if (on) pair.first else pair.second)
        }
        "gamepad", "multimodal" ->
            OculusPrefs.set(context, "multimodal_hands_and_controllers_enabled", if (on) "true" else "false")
        "controller_req" ->
            OculusPrefs.set(
                context,
                "vrshell_skip_launchcheck_requires_controllers_enabled",
                if (on) "true" else "false",
            )
        "ui_switching" -> {
            // Only the Gatekeeper cache needs patching; display_evo is set by
            // the Navigator screen when switching.  This avoids an unnecessary
            // SIGSEGV-prone patched-oculuspreferences call on boot/apply.
            OculusPrefs.setGatekeeperNavigator(context, enabled = !on)
        }
        "vpn_shield" -> shieldToggle(context, on)
        else -> {
            val pair = COMMANDS[id] ?: return false
            Tweaks.runAsRoot(if (on) pair.first else pair.second)
        }
    }

    private fun shieldToggle(context: Context, on: Boolean): Boolean {
        if (on) {
            // Save first: the service checks this pref in onStartCommand.
            Tweaks.prefs(context).edit().putBoolean("vpn_shield", true).apply()
            ShieldVpnService.applyAlwaysOn(context)
            val prep = runCatching { VpnService.prepare(context) }.getOrNull()
            if (prep == null) {
                ShieldVpnService.start(context)
            } else {
                // One-time VPN consent; MainActivity shows the system dialog.
                runCatching {
                    context.startActivity(
                        Intent(context, MainActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            .putExtra("enable_shield", true)
                    )
                }
            }
            return true
        }
        // Save first: onStartCommand checks this pref and must not restart.
        Tweaks.prefs(context).edit().putBoolean("vpn_shield", false).apply()
        val cleared = ShieldVpnService.clearAlwaysOn(context)
        ShieldVpnService.stop(context)
        if (!cleared) {
            Tweaks.prefs(context).edit().putBoolean("vpn_shield", true).apply()
            return false
        }
        return true
    }

    /** Re-apply every enabled toggle after root / on app start. */
    fun applyEnabled(context: Context): Boolean {
        if (!applyLock.compareAndSet(false, true)) {
            TirLog.write("apply", "already running — skip concurrent call")
            return false
        }
        return try {
            applyEnabledInner(context)
        } finally {
            applyLock.set(false)
        }
    }

    private val applyLock = java.util.concurrent.atomic.AtomicBoolean(false)

    private fun applyEnabledInner(context: Context): Boolean {
        TirLog.write("apply", "start — re-applying persisted tweaks")
        val bootId = runCatching {
            File("/proc/sys/kernel/random/boot_id").readText().trim()
        }.getOrDefault("")
        val marker = File(context.filesDir, "quest488-applied")
        val spoofAlready = bootId.isNotEmpty() &&
            runCatching { marker.readText().trim() }.getOrNull() == bootId

        // Keep Navigator selection consistent after reboot.  Navigator screen
        // stores navigator_mode in services_prefs, while applyEnabled reads
        // ui_switching from cleanroot_tweaks — sync both and migrate old prefs.
        val dockMode = Services.navigatorMode(context) == "dock"
        Services.writeNavigatorSelection(context, if (dockMode) "dock" else "new")
        TirLog.write("apply", "navigator mode: ${if (dockMode) "Old Dock" else "new Navigator"}")
        val enabledNow = toggles.filter { enabled(context, it.id) }.joinToString(",") { it.id }
        TirLog.write("apply", "enabled toggles: ${enabledNow.ifEmpty { "(none)" }}")

        // cleanroot rootd already has wide caps; ensureWide is a no-op.
        runCatching { Tweaks.ensureWide() }
        // NOTE: do NOT block OCMS/Store network here.  Blocking uid 10063
        // (iptables/ip6tables) prevented OCMS from serving the official
        // catalog (OVRLibrary got "null cursor", library showed only 4 system
        // tiles).  The earlier "OCMS sync block ON" log was also unreliable
        // because the wide rb_su daemon is often unavailable and the command
        // ended in `; true`.

        // cleanroot rootd is the resident root process; startGuard() only logs.
        val guardMarker = File(context.filesDir, "quest488-guard-applied-v6")
        if (bootId.isNotEmpty() &&
            runCatching { guardMarker.readText().trim() }.getOrNull() != bootId
        ) {
            runCatching { guardMarker.writeText(bootId) }
            Tweaks.startGuard(context)
            TirLog.write("apply", "guard autostart requested")
        }

        var spoof = false
        for (t in toggles) {
            if (!enabled(context, t.id)) continue
            // These values live in PreferencesService DB and persist by
            // themselves; re-writing them on every boot would call the
            // patched oculuspreferences binary repeatedly (it SIGSEGVs after a
            // successful set, leaving system tombstones).  Only user toggles
            // write them.  ui_switching is handled by the nav block below.
            if (t.id in setOf("gamepad", "multimodal", "controller_req", "ui_switching")) {
                TirLog.write("apply", "skip ${t.id} (persisted; applied on toggle)")
                continue
            }
            if (t.id == "spoof_build") {
                spoof = true
                continue
            }
            execute(context, t.id, true)
        }
        // Spoof restarts zygote — keep it last.
        if (spoof && !spoofAlready) {
            runCatching { marker.writeText(bootId) }
            execute(context, "spoof_build", true)
        }
        // Do NOT call the patched oculuspreferences binary on boot: even
        // `--getc` intermittently SIGSEGVs (tombstone at 13:12:25).  New
        // Navigator is VrShell's default, so for it we skip everything (no GK
        // patch, no VrShell restart -> no boot UI freeze).  Old Dock still
        // needs the Gatekeeper sed + one VrShell restart per boot.
        if (!dockMode) {
            TirLog.write(
                "apply",
                "navigator desired New (default) — no GK patch, no VrShell restart, no patched-prefs read",
            )
        } else {
            OculusPrefs.setGatekeeperNavigator(context, enabled = false)
            val navMarker = File(context.filesDir, "quest488-nav-applied-v2")
            // At most one recovery restart per boot; repeated app starts must
            // not keep freezing the interface if the state cannot converge.
            val navRestartNeeded = bootId.isNotEmpty() &&
                runCatching { navMarker.readText().trim() }.getOrNull() != bootId
            if (navRestartNeeded) {
                runCatching { navMarker.writeText(bootId) }
                OculusPrefs.restartVrShell(context)
            }
        }
        TirLog.write("apply", "done")
        return true
    }

    fun run(context: Context, id: String): Boolean {
        TirLog.write("action", "run $id")
        return when (id) {
        "soft_reboot" -> OculusPrefs.restartInterface(context)
        "home_installer" -> Tweaks.runAsRoot(
            "pm list packages -d | grep -iE 'environ|quark|home' | cut -d: -f2 | " +
                "xargs -r -n1 pm install-existing --user 0"
        )
        "cleanup" -> Tweaks.runAsRoot("rm -rf /data/adb/tiramisu/services")
        else -> false
        }
    }

    private fun rainbowCommand(on: Boolean): String {
        val stop = "/dev/.cleanroot_rainbow_stop"
        val kill = "pkill -f '[r]ainbow.sh' 2>/dev/null"
        return if (on) {
            "$kill; rm -f $stop; " +
                "setsid sh /data/local/tmp/rainbow.sh </dev/null >/dev/null 2>&1 &"
        } else {
            "touch $stop; $kill; rm -f $stop; " +
                "echo 0 > /sys/class/leds/red/brightness; " +
                "echo 0 > /sys/class/leds/green/brightness; " +
                "echo 0 > /sys/class/leds/blue/brightness"
        }
    }

}
