package dev.roboct.cleanroot.am.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.roboct.cleanroot.am.Launcher
import dev.roboct.cleanroot.am.Quest488
import dev.roboct.cleanroot.am.Services
import dev.roboct.cleanroot.am.CleanrootSettings
import dev.roboct.cleanroot.am.WatchdogService

/**
 * Unified Tweaks hub for the Quest 488 fork: modern 488-native features,
 * watchdog/OTA, Meta services, Navigator and the bundled open-source
 * Lightning Launcher.  The old legacy tweak list is gone.
 */
@Composable
fun TweaksScreen(
    settings: CleanrootSettings,
    onSettingsChange: (CleanrootSettings) -> Unit,
    onOpenAdb: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var ota by remember { mutableStateOf(Services.otaEnabled(context)) }
    var watchdog by remember { mutableStateOf(Services.watchdogEnabled(context)) }
    var interval by remember { mutableStateOf(Services.watchdogInterval(context)) }
    var confirmOta by remember { mutableStateOf(false) }
    var navigator by remember { mutableStateOf(Services.navigatorMode(context)) }
    var disabled by remember { mutableStateOf<Set<String>>(emptySet()) }
    var note by remember { mutableStateOf("") }
    var launcherVersion by remember { mutableStateOf(Launcher.version(context)) }
    var launcherBusy by remember { mutableStateOf(false) }

    fun reloadMeta() {
        Thread {
            runCatching { disabled = Services.disabledPackages() }
        }.start()
    }

    LaunchedEffect(Unit) { reloadMeta() }

    fun applyOtaChoice(on: Boolean) {
        ota = on
        Thread {
            Services.setOtaEnabled(context, on)
            val blocked = Services.otaBlocked()
            note = when {
                on && blocked -> "OTA blocked"
                on -> "OTA: could not apply" + if (Services.otaEnabled(context)) "" else " (no root)"
                else -> "OTA block removed"
            }
            ota = Services.otaEnabled(context)
        }.start()
    }

    if (confirmOta) {
        AlertDialog(
            onDismissRequest = { confirmOta = false },
            title = { Text("Block OTA updates?") },
            text = {
                Text(
                    "This keeps the headset on the currently vulnerable 488 build " +
                        "and blocks Meta updates. OTA may later remove root or restore " +
                        "the update path. Enable only on your own test headset; " +
                        "disable this switch to undo."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmOta = false
                    applyOtaChoice(true)
                }) { Text("Enable OTA guard") }
            },
            dismissButton = {
                TextButton(onClick = { confirmOta = false }) { Text("Cancel") }
            },
        )
    }

    Box(
        modifier = modifier.fillMaxSize().background(TiraBackground),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 940.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Tweaks",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = TiraText,
                    )
                    Text(
                        "Quest 488 · modern features",
                        style = MaterialTheme.typography.bodySmall,
                        color = TiraTextDim,
                    )
                }
                CompactOutlineButton("ADB", selected = false, onClick = onOpenAdb)
            }

            if (note.isNotEmpty()) {
                Text(
                    note,
                    style = MaterialTheme.typography.bodySmall,
                    color = TiraCaramel,
                    modifier = Modifier.padding(horizontal = 2.dp),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    ServiceCard("Boot & service", "watchdog · OTA guard") {
                        ServiceRow("Watchdog", "Restarts BootRootService if root drops") {
                            CompactSwitch(watchdog) { on ->
                                watchdog = on
                                Services.setWatchdogEnabled(context, on)
                                if (on) WatchdogService.start(context) else WatchdogService.stop(context)
                                note = if (on) "Watchdog ON" else "Watchdog OFF"
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            for (sec in listOf(30, 60, 120)) {
                                CompactButton(
                                    text = "${sec}s",
                                    selected = interval == sec,
                                    onClick = {
                                        interval = sec
                                        Services.setWatchdogInterval(context, sec)
                                        note = "Watchdog interval: ${sec}s"
                                    },
                                )
                            }
                        }
                        ServiceRow("Block OTA updates", "update URL → localhost + force-stop (no APK bind-mount)") {
                            CompactSwitch(ota) { on ->
                                if (on) confirmOta = true else applyOtaChoice(false)
                            }
                        }
                    }

                    ServiceCard("System", "Quest 488-native") {
                        for (id in listOf(
                            "proximity", "spoof_build", "rainbow_led",
                            "captive_portal", "guardian", "no_meta",
                        )) {
                            val t = Quest488.toggles.first { it.id == id }
                            ModernToggle(t.id, t.title, t.desc) { note = it }
                        }
                    }

                    ServiceCard("Panels", "floating windows") {
                        for (id in listOf(
                            "panel_scaling", "infinite_panels",
                            "navigator_fog", "teleport", "ui_switching",
                        )) {
                            val t = Quest488.toggles.first { it.id == id }
                            ModernToggle(t.id, t.title, t.desc) { note = it }
                        }
                    }

                    ServiceCard("Controllers", "hands, gamepads & tracking") {
                        for (id in listOf("gamepad", "multimodal", "controller_req")) {
                            val t = Quest488.toggles.first { it.id == id }
                            ModernToggle(t.id, t.title, t.desc) { note = it }
                        }
                    }

                    ServiceCard("Network", "ADB, USB & Internet") {
                        for (id in listOf("vpn_shield", "wifi_adb", "usb_interceptor", "kill_switch")) {
                            val t = Quest488.toggles.first { it.id == id }
                            ModernToggle(t.id, t.title, t.desc) { note = it }
                        }
                    }

                    ServiceCard("Care", "storage & maintenance") {
                        for (id in listOf("protect_persist")) {
                            val t = Quest488.toggles.first { it.id == id }
                            ModernToggle(t.id, t.title, t.desc) { note = it }
                        }
                        for (a in Quest488.actions) {
                            ServiceRow(a.title, a.desc) {
                                CompactButton("Run", selected = false) {
                                    Thread {
                                        val ok = Quest488.run(context, a.id)
                                        note = if (ok) "${a.title}: done" else "${a.title}: failed (root?)"
                                    }.start()
                                }
                            }
                        }
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    ServiceCard("Launcher", "Lightning Launcher+ · GPL-3.0") {
                        Text(
                            if (launcherVersion != null) "Installed: $launcherVersion"
                            else "Not installed — bundled APK is ready",
                            style = MaterialTheme.typography.bodySmall,
                            color = TiraTextDim,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            CompactButton(
                                text = if (launcherBusy) "Installing…" else if (launcherVersion != null) "Update" else "Install",
                                selected = false,
                            ) {
                                if (!launcherBusy) {
                                    launcherBusy = true
                                    Thread {
                                        val ok = Launcher.install(context)
                                        launcherVersion = Launcher.version(context)
                                        note = if (ok) "Lightning Launcher installed" else "Launcher install failed (root?)"
                                        launcherBusy = false
                                    }.start()
                                }
                            }
                            CompactButton("Open", selected = true) {
                                if (!Launcher.open(context)) note = "Install Lightning Launcher first"
                            }
                        }
                        ServiceRow("Open launcher on boot", "Starts Lightning instead of Cleanroot at boot") {
                            CompactSwitch(settings.launcherOnBoot) { on ->
                                onSettingsChange(settings.copy(launcherOnBoot = on))
                                note = if (on) "Boot launcher: Lightning Launcher" else "Boot launcher: Cleanroot"
                            }
                        }
                        Text(
                            "Open source: github.com/threethan/LightningLauncher · GPL-3.0",
                            style = MaterialTheme.typography.labelSmall,
                            color = TiraTextDim,
                        )
                    }

                    ServiceCard("Navigator", "shell") {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            CompactButton(
                                text = "New Navigator",
                                selected = navigator == "new",
                                onClick = {
                                    navigator = "new"
                                    Thread {
                                        val ok = Services.setNavigator(context, "new")
                                        note = if (ok) "Navigator: new" else "Navigator failed (no root)"
                                    }.start()
                                },
                            )
                            CompactButton(
                                text = "Old Dock",
                                selected = navigator == "dock",
                                onClick = {
                                    navigator = "dock"
                                    Thread {
                                        val ok = Services.setNavigator(context, "dock")
                                        note = if (ok) "Navigator: old Dock" else "Navigator failed (no root)"
                                    }.start()
                                },
                            )
                        }
                        Text(
                            "You may need to restart the interface after switching.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TiraTextDim,
                        )
                    }

                    ServiceCard("Meta services", "pm disable / enable") {
                        for ((pkg, label) in Services.META_PACKAGES) {
                            ServiceRow(label, pkg) {
                                CompactSwitch(pkg in disabled) { disable ->
                                    Thread {
                                        Services.setMeta(pkg, disable)
                                        runCatching { disabled = Services.disabledPackages() }
                                        note = (if (disable) "Disabled " else "Enabled ") + label
                                    }.start()
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ModernToggle(id: String, title: String, desc: String, onNote: (String) -> Unit) {
    val context = LocalContext.current
    var on by remember(id) { mutableStateOf(Quest488.enabled(context, id)) }
    var pending by remember(id) { mutableStateOf(false) }
    val warning = DANGEROUS_WARNINGS[id]

    fun apply(want: Boolean) {
        Thread {
            val ok = Quest488.set(context, id, want)
            if (ok) on = want
            onNote(if (ok) "$title: ${if (want) "ON" else "OFF"}" else "$title: failed (root?)")
        }.start()
    }

    if (pending && warning != null) {
        AlertDialog(
            onDismissRequest = { pending = false },
            title = { Text("Enable \"$title\"?") },
            text = { Text("$warning\n\n$desc") },
            confirmButton = {
                TextButton(onClick = {
                    pending = false
                    apply(true)
                }) { Text("Enable") }
            },
            dismissButton = {
                TextButton(onClick = { pending = false }) { Text("Cancel") }
            },
        )
    }

    ServiceRow(title, desc) {
        CompactSwitch(on) { want ->
            if (want && warning != null) pending = true else apply(want)
        }
    }
}

private val DANGEROUS_WARNINGS = mapOf(
    "no_meta" to "Disables Meta telemetry/bugreport/services. This can break Store/Library and some system features; the official library is cloud-only. Test headset only; disable to undo.",
    "guardian" to "Disables the physical Guardian boundary. You can walk into real objects or lose tracking. Serious injury risk; test headset only, in a safe space.",
    "protect_persist" to "Experimental: makes the persist partition read-only. Can block updates or boot if used incorrectly. Not verified end-to-end; keep backups and a recovery path.",
    "kill_switch" to "Blocks network with wide-root iptables. Can cut connectivity for apps and updates; test headset only. Disable to restore.",
    "wifi_adb" to "Enables persistent TCP ADB on port 5555. Keep this off when not debugging; anyone with a trusted key can get shell access.",
    "usb_interceptor" to "Changes USB configuration and can break USB/ADB. Experimental; test headset only.",
)

@Composable
private fun ServiceCard(
    title: String,
    subtitle: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = TiraCard,
        border = BorderStroke(1.dp, TiraOutline),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = TiraText)
                Text(
                    "   $subtitle",
                    style = MaterialTheme.typography.labelSmall,
                    color = TiraTextDim,
                )
            }
            content()
        }
    }
}

@Composable
private fun ServiceRow(title: String, subtitle: String, control: @Composable () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = TiraText)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = TiraTextDim, fontSize = 11.sp, lineHeight = 14.sp)
        }
        control()
    }
}

@Composable
private fun CompactSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Switch(
        colors = tiraSwitchColors(),
        checked = checked,
        onCheckedChange = onCheckedChange,
    )
}

@Composable
private fun CompactButton(text: String, selected: Boolean, onClick: () -> Unit) {
    if (selected) {
        Button(
            onClick = onClick,
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
            modifier = Modifier.height(38.dp).widthIn(min = 72.dp),
        ) { Text(text, fontSize = 12.sp) }
    } else {
        CompactOutlineButton(text, selected = false, onClick = onClick)
    }
}

@Composable
private fun CompactOutlineButton(text: String, selected: Boolean, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
        modifier = Modifier.height(38.dp).widthIn(min = 72.dp),
    ) { Text(text, fontSize = 11.sp, color = if (selected) TiraCaramel else TiraText) }
}

@Composable
fun BentoCategoryTile(
    title: String,
    desc: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit = {},
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
        modifier = modifier.clickable(onClick = onClick),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                desc,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
