package dev.roboct.cleanroot.am

import android.content.Context
import dev.roboct.cleanroot.am.root.AdbBin
import java.io.File

/**
 * rootbeer-root cannot run /system_ext/bin/oculuspreferences: the binary's
 * getuid() gate refuses it ("root access is required").  We keep a patched
 * copy in /data/local/tmp (system binary itself is untouched):
 *   - at 0x4c18: cbz w0, root_path  ->  b root_path
 * and call `--set` (calling user) instead of `--setc` (which gets
 * PERMISSION_DENIED for the current-user preference service).
 *
 * This restores the controller/gamepad toggles and Navigator preferences.
 */
object OculusPrefs {
    private const val SRC = "/system_ext/bin/oculuspreferences"
    private const val PATCHED = "/data/local/tmp/oculuspreferences_patched"
    private const val SU = "/data/local/tmp/su"
    private const val PATCH_OFF = 0x4c18
    private val PATCH_OLD = byteArrayOf(0xc0.toByte(), 0x00, 0x00, 0x34)
    private val PATCH_NEW = byteArrayOf(0x18, 0x00, 0x00, 0x14)

    fun ensure(): Boolean = runCatching {
        val out = File(PATCHED)
        if (out.exists() && out.length() > PATCH_OFF + 4 &&
            out.readBytes().copyOfRange(PATCH_OFF, PATCH_OFF + 4).contentEquals(PATCH_NEW)
        ) return true
        var bytes = runCatching { File(SRC).readBytes() }.getOrNull()
        if (bytes == null || bytes.size <= PATCH_OFF + 4) {
            val tmp = File("/data/local/tmp/op_src.bin")
            Tweaks.runAsRoot("cp $SRC /data/local/tmp/op_src.bin; chmod 644 /data/local/tmp/op_src.bin")
            bytes = runCatching { tmp.readBytes() }.getOrNull()
        }
        if (bytes == null || bytes.size <= PATCH_OFF + 4) return false
        if (!bytes.copyOfRange(PATCH_OFF, PATCH_OFF + 4).contentEquals(PATCH_OLD)) return false
        System.arraycopy(PATCH_NEW, 0, bytes, PATCH_OFF, 4)
        out.writeBytes(bytes)
        out.setExecutable(true, false)
        out.setReadable(true, false)
        true
    }.getOrDefault(false)

    fun set(context: Context, key: String, value: String): Boolean {
        TirLog.write("oprefs", "set $key=$value (UID 1000)")
        if (!ensure()) return false
        // PreferencesService permits writes for UID 1000 (system); UID 0 gets
        // PERMISSION_DENIED for controller keys.  su 1000 works from root.
        val cmd = "$SU 1000 -c '$PATCHED --set $key $value'"
        val (ok, out) = Tweaks.runAsRootChecked(cmd)
        if (ok && out.contains("stored successfully")) return true
        // If the root shell has too few caps for a nested su, use the app's
        // local ADB shell (UID 2000) — su 1000 is allowed there.
        runCatching {
            AdbBin.startServer(context)
            var serial: String? = null
            for (attempt in 0 until 5) {
                serial = AdbBin.firstSerial(AdbBin.devices(context).out)
                if (serial != null) break
                runCatching { AdbBin.connect(context, "localhost:5555") }
                Thread.sleep(900)
                serial = AdbBin.firstSerial(AdbBin.devices(context).out)
                if (serial != null) break
                Thread.sleep(400)
            }
            if (serial != null) {
                val r = AdbBin.shell(
                    context, serial,
            "$SU 1000 -c '$PATCHED --set $key $value'",
                    timeoutSec = 20,
                )
                if (r.out.contains("stored successfully")) return true
            }
        }
        // Fallback for keys that root is allowed to write (e.g. navigator).
        val (rootOk, rootOut) = Tweaks.runAsRootChecked("$PATCHED --set $key $value")
        return rootOk && (rootOut.contains("stored successfully") || !rootOut.contains("PERMISSION_DENIED"))
    }

    fun get(key: String): String? {
        if (!ensure()) return null
        val out = Tweaks.runAsRootOutput("$PATCHED --get $key")
        return out.trim().ifEmpty { null }
    }

    /**
     * Restart zygote/VR shell.  Root (UID 0) is denied ctl.restart and often
     * lacks CAP_KILL, but system UID 1000 IS allowed:
     *   su 1000 -c "setprop ctl.restart zygote"   -> exit 0 and zygote respawns.
     * Used by Old Dock / soft reboot / spoof apply.
     */
    fun restartInterface(context: Context): Boolean {
        TirLog.write("oprefs", "restart interface (ctl.restart via UID 1000)")
        val cmd = "$SU 1000 -c 'setprop ctl.restart zygote'"
        val (ok, _) = Tweaks.runAsRootChecked(cmd)
        if (ok) return true
        runCatching {
            AdbBin.startServer(context)
            var serial: String? = null
            for (attempt in 0 until 5) {
                serial = AdbBin.firstSerial(AdbBin.devices(context).out)
                if (serial != null) break
                runCatching { AdbBin.connect(context, "localhost:5555") }
                Thread.sleep(900)
                serial = AdbBin.firstSerial(AdbBin.devices(context).out)
                if (serial != null) break
                Thread.sleep(400)
            }
            if (serial != null) {
                val r = AdbBin.shell(context, serial, cmd, timeoutSec = 20)
                if (r.code == 0) return true
            }
        }
        // property_service denies ctl.restart from the shell domain even for
        // uid 1000 on 488 (the timer only makes the kernel permissive; the
        // userspace policy cache stays enforcing).  Rootd has CAP_KILL, so
        // kill zygote directly; buildtype.sh already uses this fallback and
        // rootd/timer survive the respawn.
        if (Tweaks.runAsRoot("kill -9 $(pidof zygote64) $(pidof zygote) 2>/dev/null || true")) {
            return true
        }
        return false
    }

    private fun vrshellUid(): Int {
        // NOTE: `dumpsys package ... | grep -m1 userId=` is wrong: it can
        // match a granted-permission line ("userId=10") before the package
        // uid.  pm list packages -U gives "package:... uid:10105,1010105"
        // (first uid = user 0).  Wrong uid silently made --getc/--setc fail.
        val out = Tweaks.runAsRootOutput("pm list packages -U com.oculus.vrshell")
        return Regex("uid:(\\d+)").find(out)?.groupValues?.get(1)?.toIntOrNull() ?: 10105
    }

    private fun runAsUid(context: Context, uid: Int, cmd: String): Boolean {
        val full = "$SU $uid -c '$cmd'"
        val (ok, out) = Tweaks.runAsRootChecked(full)
        if (ok && out.contains("successfully")) return true
        runCatching {
            AdbBin.startServer(context)
            var serial: String? = null
            for (attempt in 0 until 5) {
                serial = AdbBin.firstSerial(AdbBin.devices(context).out)
                if (serial != null) break
                runCatching { AdbBin.connect(context, "localhost:5555") }
                Thread.sleep(900)
                serial = AdbBin.firstSerial(AdbBin.devices(context).out)
                if (serial != null) break
                Thread.sleep(400)
            }
            if (serial != null) {
                val r = AdbBin.shell(context, serial, full, timeoutSec = 20)
                if (r.out.contains("successfully")) return true
            }
        }
        return false
    }

    private fun runAsUidCmd(context: Context, uid: Int, cmd: String): Boolean {
        val full = "$SU $uid -c '$cmd'"
        val (ok, _) = Tweaks.runAsRootChecked(full)
        if (ok) return true
        runCatching {
            AdbBin.startServer(context)
            var serial: String? = null
            for (attempt in 0 until 5) {
                serial = AdbBin.firstSerial(AdbBin.devices(context).out)
                if (serial != null) break
                runCatching { AdbBin.connect(context, "localhost:5555") }
                Thread.sleep(900)
                serial = AdbBin.firstSerial(AdbBin.devices(context).out)
                if (serial != null) break
                Thread.sleep(400)
            }
            if (serial != null) {
                val r = AdbBin.shell(context, serial, full, timeoutSec = 20)
                if (r.code == 0) return true
            }
        }
        return false
    }

    /**
     * VrShell-owned preferences (display_evo_override etc.) only accept
     * --setc from the VrShell UID.  display_evo_override: 0=off (Old Dock),
     * 1=on (new Navigator), default -1.
     */
    fun setVrShell(context: Context, key: String, value: String): Boolean {
        TirLog.write("oprefs", "vrshell --setc $key=$value")
        return ensure() && runAsUid(context, vrshellUid(), "$PATCHED --setc $key $value")
    }

    /** Gatekeeper flag in VrShell's deviceconfig cache: false => Navigator off => Old Dock. */
    fun setGatekeeperNavigator(context: Context, enabled: Boolean): Boolean {
        TirLog.write("oprefs", "Gatekeeper navigator_enabled=${if (enabled) "true" else "false"}")
        if (!ensure()) return false
        val sh = File("/data/local/tmp/quest488_nav_gk.sh")
        sh.writeText(
            "#!/system/bin/sh\n" +
                "F=/data/user/0/com.oculus.vrshell/files/deviceconfig_cache_v2.txt\n" +
                "if [ \"\$1\" = \"1\" ]; then\n" +
                "  sed -i '/is_navigator_enabled/s/,false\$/,true/' \"\$F\"\n" +
                "else\n" +
                "  sed -i '/is_navigator_enabled/s/,true\$/,false/' \"\$F\"\n" +
                "fi\n"
        )
        sh.setExecutable(true, false)
        sh.setReadable(true, false)
        return runAsUidCmd(context, vrshellUid(), "sh /data/local/tmp/quest488_nav_gk.sh ${if (enabled) "1" else "0"}")
    }

    fun restartVrShell(context: Context): Boolean {
        TirLog.write("oprefs", "restart VrShell")
        return runAsUidCmd(context, 1000, "am force-stop com.oculus.vrshell")
    }

    /** dock=true => Old Dock (Navigator disabled, display_evo off); false => new Navigator. */
    fun applyNavigatorMode(context: Context, dock: Boolean): Boolean {
        TirLog.write("navigator", "apply ${if (dock) "Old Dock" else "new Navigator"}")
        // NOTE: never call the patched oculuspreferences binary for reading:
        // even `--getc` intermittently SIGSEGVs (observed 13:12:25), leaving
        // SYSTEM_TOMBSTONEs.  Manual mode switch always applies explicitly.
        val gk = setGatekeeperNavigator(context, enabled = !dock)
        val evo = setVrShell(context, "display_evo_override", if (dock) "0" else "1")
        val rs = restartVrShell(context)
        return gk && evo && rs
    }
}
