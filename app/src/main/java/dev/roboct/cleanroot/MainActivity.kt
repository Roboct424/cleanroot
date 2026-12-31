package dev.roboct.cleanroot.am

import dev.roboct.cleanroot.R
import android.app.Activity
import android.content.Intent
import android.net.VpnService
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.roboct.cleanroot.am.root.Runner
import dev.roboct.cleanroot.am.ui.AdbScreen
import dev.roboct.cleanroot.am.ui.Dest
import dev.roboct.cleanroot.am.ui.LogScreen
import dev.roboct.cleanroot.am.ui.OkGreen
import dev.roboct.cleanroot.am.ui.RootScreen
import dev.roboct.cleanroot.am.ui.RootAppsScreen
import dev.roboct.cleanroot.am.ui.ScriptsScreen
import dev.roboct.cleanroot.am.ui.TerminalScreen
import dev.roboct.cleanroot.am.ui.SettingsScreen
import dev.roboct.cleanroot.am.ui.TiraCaramel
import dev.roboct.cleanroot.am.ui.CleanrootTheme
import dev.roboct.cleanroot.am.ui.TweaksScreen

class MainActivity : ComponentActivity() {
    private var shieldPrompted = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Tweaks.appContext = applicationContext
        // Persistent tap-to-open notification: the headset has no app drawer,
        // so this is the rescue entry when Lightning is absent and the
        // activity was closed / auto-launch was blocked by Horizon OS.
        RescueService.start(this)
        ensureShield()
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            runCatching {
                requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 4301)
            }
        }
        // Do NOT enable the modern "wireless debugging" setting: it pops the
        // system Wi-Fi-debugging permission alert.  Root/ADB uses the legacy
        // TCP listener below (persist.adb.tcp.port=5555), which needs no
        // network permission and no Wi-Fi at all.
        enableEdgeToEdge()

        val runner = Runner.instance
        runner.libDir = applicationInfo.nativeLibraryDir
        Tweaks.appContext = applicationContext
setContent {
            val context = LocalContext.current
            var settings by remember { mutableStateOf(CleanrootSettings.load(context)) }
            CleanrootTheme(
                themeId = settings.themeId,
                uiScale = settings.uiScale / 100f,
            ) {
                val openLauncherOnStart = remember {
                    intent?.getBooleanExtra("open_launcher", false) == true
                }
                LaunchedEffect(Unit) {
                    if (openLauncherOnStart) {
                        kotlinx.coroutines.delay(250)
                        if (Launcher.open(context)) finish()
                    }
                }
                var loading by remember { mutableStateOf(true) }
                if (loading) {
                    dev.roboct.cleanroot.am.ui.LoadingScreen { loading = false }
                    return@CleanrootTheme
                }
                var dest by rememberSaveable { mutableStateOf(Dest.ROOT) }




                LaunchedEffect(Unit) {
                    Thread {
                        runCatching {
                            val d = dev.roboct.cleanroot.am.root.AdbBin.devices(context)
                            val s = dev.roboct.cleanroot.am.root.AdbBin.firstSerial(d.out)
                            if (s == null && !dev.roboct.cleanroot.am.root.Runner.instance.suAlive()) dest = Dest.ADB
                        }
                    }.start()
                }
                var quickJumpOpen by remember { mutableStateOf(false) }

                var settingsPage by remember { mutableStateOf<dev.roboct.cleanroot.am.ui.SettingsPage?>(null) }
                var settingsGroup by remember { mutableStateOf<dev.roboct.cleanroot.am.ui.SettingsGroup?>(null) }

                val drilled = when (dest) {
                    Dest.SETTINGS -> settingsPage != null
                    Dest.TERMINAL -> true
                    else -> false
                }
                fun popDrill() {
                    when (dest) {
                        Dest.SETTINGS -> if (settingsGroup != null) settingsGroup = null
                        else if (settingsPage != null) settingsPage = null
                        Dest.TERMINAL -> dest = Dest.ROOT
                        else -> {}
                    }
                }
                androidx.activity.compose.BackHandler(enabled = drilled) { popDrill() }

                fun changeSettings(s: CleanrootSettings) {
                    settings = s
                    s.save(context)
                }

                LaunchedEffect(Unit) {
                    if (intent?.getBooleanExtra("force_root", false) == true &&
                        runner.phase != Runner.Phase.RUNNING
                    ) {
                        runner.start(context, force = true)
                    }
                    runner.launchRootCheck(context)
                    if (runner.rooted) {
                        Thread { dev.roboct.cleanroot.am.Quest488.applyEnabled(context) }.start()
                    }
                    var tries = 0
                    while (!runner.rooted) {
                        kotlinx.coroutines.delay(3000)
                        runner.launchRootCheck(context)
                        tries++
                        if (tries > 60) break
                    }
                    // launchRootCheck is asynchronous: rooted becomes true only
                    // later.  Re-apply persisted tweaks now that root is live.
                    if (runner.rooted) {
                        Thread { dev.roboct.cleanroot.am.Quest488.applyEnabled(context) }.start()
                    }
                }


                Box(modifier = Modifier.fillMaxSize()) {
                Row(modifier = Modifier.fillMaxSize()) {
                    Sidebar(
                        dest = dest,
                        onSelect = { dest = it },
                        onQuickJump = { quickJumpOpen = true },
                        onOpenTerminal = { dest = Dest.TERMINAL },
                        rooted = runner.rooted,
                        rooting = runner.phase == Runner.Phase.RUNNING,
                    )


                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    ) {
                        ContentHeader(
                            dest = dest,
                            showBack = true,
                            onBack = {
                                if (drilled) popDrill()
                                else if (dest != Dest.ROOT) dest = Dest.ROOT
                                else finish()
                            },
                            onQuickJump = { quickJumpOpen = true },
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                        ) {
                            AnimatedContent(
                                targetState = dest,
                                transitionSpec = {
                                    val forward = targetState.ordinal > initialState.ordinal
                                    (
                                        if (forward) slideInHorizontally(tween(260)) { it / 4 }
                                        else slideInHorizontally(tween(260)) { -it / 4 }
                                    ) + fadeIn(tween(240)) togetherWith (
                                        if (forward) slideOutHorizontally(tween(200)) { -it / 4 }
                                        else slideOutHorizontally(tween(200)) { it / 4 }
                                    ) + fadeOut(tween(150))
                                },
                                label = "pane",
                            ) { d ->
                                when (d) {
                                    Dest.ROOT -> RootScreen(
                                        runner = runner,
                                        settings = settings,
                                        onSettingsChange = { changeSettings(it) },
                                    )
                                    Dest.ROOTAPPS -> RootAppsScreen(
                                        modifier = Modifier.fillMaxSize(),
                                        rooted = runner.rooted || RootState.rooted,
                                    )
                                    Dest.SCRIPTS -> ScriptsScreen(
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                    Dest.TWEAKS -> TweaksScreen(
                                        settings = settings,
                                        onSettingsChange = { changeSettings(it) },
                                        onOpenAdb = { dest = Dest.ADB },
                                        modifier = Modifier.fillMaxSize(),
                                    )
Dest.TERMINAL -> TerminalScreen(
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                    Dest.SETTINGS -> SettingsScreen(
                                        settings = settings,
                                        onChange = { changeSettings(it) },
                                        page = settingsPage,
                                        onPageChange = { settingsPage = it },
                                        group = settingsGroup,
                                        onGroupChange = { settingsGroup = it },
                                    )
                                    Dest.LOG -> LogScreen(modifier = Modifier.fillMaxSize())
                                    Dest.ADB -> AdbScreen(settings = settings)
                                }
                            }
                        }
                    }
                }
                }

                if (quickJumpOpen) {
                    QuickJumpDialog(
                        onNavigate = { dest = it },
                        onOpenTerminal = { dest = Dest.TERMINAL },
                        onDismiss = { quickJumpOpen = false },
                    )
                }
            }
        }
    }

    private fun ensureShield() {
        if (!Quest488.enabled(this, "vpn_shield")) return
        runCatching {
            val prep = VpnService.prepare(this)
            if (prep == null) {
                ShieldVpnService.start(this)
                ShieldVpnService.applyAlwaysOn(this)
            } else if (!shieldPrompted) {
                shieldPrompted = true
                startActivityForResult(prep, SHIELD_REQ)
            }
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == SHIELD_REQ && resultCode == Activity.RESULT_OK) {
            ShieldVpnService.start(this)
            runCatching { ShieldVpnService.applyAlwaysOn(this) }
        } else if (requestCode == SHIELD_REQ) {
            // Declined/cancelled: reflect that in the Tweaks toggle.
            Tweaks.prefs(this).edit().putBoolean("vpn_shield", false).apply()
        }
    }

    private fun openSukiSu(context: android.content.Context) {
        // The root manager on this headset is Magisk (com.singularity.magisk);
        // other builds may ship SukiSU Nova / KernelSU. Open whichever exists.
        val candidates = listOf(
            "com.sukisu.nova",
            "com.singularity.magisk",
            "com.topjohnwu.magisk",
            "me.weishu.kernelsu",
            "com.sukisu.ultra",
        )
        for (pkg in candidates) {
            val intent = runCatching {
                context.packageManager.getLaunchIntentForPackage(pkg)
            }.getOrNull() ?: continue
            val started = runCatching {
                context.startActivity(intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
            }.isSuccess
            if (started) return
        }
        // Last resort: ask root to launch the first installed manager package.
        Thread {
            for (pkg in candidates) {
                val ok = runCatching { dev.roboct.cleanroot.am.Tweaks.runAsRoot("monkey -p $pkg -c android.intent.category.LAUNCHER 1") }
                    .getOrDefault(false)
                if (ok) return@Thread
            }
        }.start()
    }

    companion object {
        private const val SHIELD_REQ = 4310
    }
}

@Composable
private fun Sidebar(
    dest: Dest,
    onSelect: (Dest) -> Unit,
    onQuickJump: () -> Unit,
    onOpenTerminal: () -> Unit,
    rooted: Boolean,
    rooting: Boolean,
) {
    Column(
        modifier = Modifier
            .width(200.dp)
            .fillMaxHeight()
            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
            .padding(horizontal = 10.dp, vertical = 14.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 8.dp, bottom = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "Cleanroot",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = TiraCaramel,
            )
            Image(
                painter = painterResource(R.mipmap.ic_launcher),
                contentDescription = "Cleanroot logo",
                modifier = Modifier.size(30.dp),
            )
        }

        SidebarItem(
            label = "Root",
            icon = Icons.Rounded.Security,
            selected = dest == Dest.ROOT,
            onClick = { onSelect(Dest.ROOT) },
        )
        SidebarItem(
            label = "Root apps",
            icon = Icons.Rounded.AdminPanelSettings,
            selected = dest == Dest.ROOTAPPS,
            onClick = { onSelect(Dest.ROOTAPPS) },
        )
        SidebarItem(
            label = "ADB",
            icon = Icons.Rounded.Wifi,
            selected = dest == Dest.ADB,
            onClick = { onSelect(Dest.ADB) },
        )
SidebarItem(
label = "Tweaks",
icon = Icons.Rounded.Tune,
selected = dest == Dest.TWEAKS,
onClick = { onSelect(Dest.TWEAKS) },
)
SidebarItem(
label = "Settings",
            icon = Icons.Rounded.Settings,
            selected = dest == Dest.SETTINGS,
            onClick = { onSelect(Dest.SETTINGS) },
        )

        SidebarItem(
label = "Terminal",
icon = Icons.Rounded.Terminal,
selected = dest == Dest.TERMINAL,
enabled = rooted,
onClick = onOpenTerminal,
)
        SidebarItem(
            label = "Log",
            icon = Icons.Rounded.ReceiptLong,
            selected = dest == Dest.LOG,
            onClick = { onSelect(Dest.LOG) },
        )
        Spacer(Modifier.weight(1f))

        Text(
            text = "Cleanroot 2 · 0.9.0",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 10.dp, top = 6.dp, bottom = 3.dp),
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(start = 10.dp, bottom = 4.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .background(
                        when {
                            rooted && RootState.capsLimited -> TiraCaramel
                            rooted -> OkGreen
                            rooting -> TiraCaramel
                            else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                        },
                        CircleShape,
                    ),
            )
            Text(
                text = when {
                    rooted && RootState.capsLimited -> "Rooted · limited caps"
                    rooted -> "Rooted"
                    rooting -> "Rooting"
                    else -> "Not rooted"
                },
                style = MaterialTheme.typography.labelSmall,
                color = when {
                    rooted && RootState.capsLimited -> TiraCaramel
                    rooted -> OkGreen
                    rooting -> TiraCaramel
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
    }
}

@Composable
private fun SidebarItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(
                when {
                    selected -> MaterialTheme.colorScheme.primaryContainer
                    else -> androidx.compose.ui.graphics.Color.Transparent
                },
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = when {
                !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                selected -> MaterialTheme.colorScheme.onPrimaryContainer
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = when {
                !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                selected -> MaterialTheme.colorScheme.onPrimaryContainer
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
    }
}

@Composable
private fun ContentHeader(
    dest: Dest,
    showBack: Boolean,
    onBack: () -> Unit,
    onQuickJump: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (showBack) {
                IconButton(onClick = onBack) {
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                        tint = TiraCaramel,
                    )
                }
            }
            Text(
                text = dest.label,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = TiraCaramel,
            )
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onQuickJump) {
                Icon(Icons.Rounded.Search, contentDescription = "Quick jump", tint = TiraCaramel)
            }
        }
    }
}

@Composable
private fun QuickJumpDialog(
    onNavigate: (Dest) -> Unit,
    onOpenTerminal: () -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val items = remember {
        listOf(
            Triple("Root", "Runtime root flow", Icons.Rounded.Security) to 0,
            Triple("Tweaks", "Modern 488 tweaks, services & launcher", Icons.Rounded.Tune) to 1,
            Triple("Settings", "Boot guards & behavior", Icons.Rounded.Settings) to 2,
            Triple("Terminal", "Open a root shell", Icons.Rounded.Terminal) to 3,
            Triple("Log", "Process journal: every Cleanroot component reports", Icons.Rounded.ReceiptLong) to 4,
            Triple("ADB", "Pairing & wireless debugging", Icons.Rounded.Wifi) to 5,
        )
    }
    val filtered = if (query.isBlank()) items else items.filter { (meta, _) ->
        meta.first.contains(query, ignoreCase = true) ||
            meta.second.contains(query, ignoreCase = true)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Quick jump") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Filter screens & tools…") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Column(
                    modifier = Modifier
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    filtered.forEach { (meta, action) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onDismiss()
                                    when (action) {
                                        0 -> onNavigate(Dest.ROOT)
1 -> onNavigate(Dest.TWEAKS)
2 -> onNavigate(Dest.SETTINGS)
3 -> onOpenTerminal()
4 -> onNavigate(Dest.ADB)
                                    }
                                }
                                .padding(horizontal = 8.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                meta.third,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    meta.first,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                )
                                Text(
                                    meta.second,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
    )
}
