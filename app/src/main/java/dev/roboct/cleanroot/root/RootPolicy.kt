// SPDX-License-Identifier: GPL-3.0-or-later
package dev.roboct.cleanroot.am.root

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import dev.roboct.cleanroot.am.Tweaks

/**
 * Installed-app metadata plus the root access policy.
 *
 * The rootd authorizes by SO_PEERCRED + package name (resolved from
 * /data/system/packages.list); the UID shown here is for display and is
 * never trusted by rootd.  The allowlist lives in a root-owned file managed
 * through `cleanroot policy ...`, not in SharedPreferences.
 */
data class RootApp(
    val packageName: String,
    val label: String,
    val uid: Int,
    val allowed: Boolean,
    val sharedUidCount: Int,
    val isSystem: Boolean = false,
)

object RootPolicy {
    private const val CR = CleanRoot.DIR + "/cleanroot"
    private val PACKAGE_RE = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+$")

    /** All installed apps (own Cleanroot package excluded), user apps first. */
    fun loadInstalledApps(context: Context): List<RootApp> {
        val pm = context.packageManager
        val infos = try {
            pm.getInstalledApplications(0)
        } catch (_: Throwable) {
            emptyList()
        }
        val uidCounts = infos.groupingBy { it.uid }.eachCount()
        return infos
            .filter { it.packageName != context.packageName }
            .map { info ->
                val label = runCatching { pm.getApplicationLabel(info).toString() }
                    .getOrNull()
                    ?.takeIf { it.isNotBlank() }
                    ?: info.packageName
                RootApp(
                    packageName = info.packageName,
                    label = label,
                    uid = info.uid,
                    allowed = false,
                    sharedUidCount = uidCounts[info.uid] ?: 1,
                    isSystem = (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0,
                )
            }
            .sortedWith(compareBy<RootApp> { it.isSystem }.thenBy { it.label.lowercase() })
    }

    /** Package names currently allowed to request uid 0 (empty if rootd is down). */
    fun loadAllowed(): Set<String> {
        val out = Tweaks.runAsRootOutput("$CR policy list")
        return out.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && PACKAGE_RE.matches(it) }
            .toSet()
    }

    /** Allow/deny one package via the trusted root shell.  Returns true on exit 0. */
    fun setAllowed(packageName: String, allow: Boolean): Boolean {
        if (!PACKAGE_RE.matches(packageName)) return false
        val action = if (allow) "allow" else "deny"
        val (ok, _) = Tweaks.runAsRootChecked("$CR policy $action $packageName")
        return ok
    }

    /** Revoke every allowlist entry (rootd keeps trusted callers untouched). */
    fun clearAll(): Boolean {
        val (ok, _) = Tweaks.runAsRootChecked("$CR policy clear")
        return ok
    }

    /** Merge policy into installed-app rows. */
    fun withPolicy(apps: List<RootApp>, allowed: Set<String>): List<RootApp> =
        apps.map { it.copy(allowed = it.packageName in allowed) }
}
