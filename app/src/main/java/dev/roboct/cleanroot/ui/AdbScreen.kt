package dev.roboct.cleanroot.am.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.roboct.cleanroot.am.CleanrootSettings
import dev.roboct.cleanroot.am.root.AdbBin
import dev.roboct.cleanroot.am.root.AdbWifi
import dev.roboct.cleanroot.am.root.Runner




@Composable
fun AdbScreen(settings: CleanrootSettings) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("cleanroot_settings", 0) }

    var rooted by remember { mutableStateOf(Runner.instance.rooted) }
    var paired by remember { mutableStateOf(prefs.getBoolean("paired", false)) }
    var serial by remember { mutableStateOf<String?>(null) }
    var endpoints by remember { mutableStateOf<List<AdbWifi.Endpoint>>(emptyList()) }
    var code by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    val log = remember { androidx.compose.runtime.mutableStateListOf<String>() }

    fun addLog(s: String) {
        log.add(0, s)
        if (log.size > 8) log.removeAt(log.size - 1)
    }

    val discovery = remember { AdbWifi.Discovery(context) }

    fun refreshSerial() {
        Thread {
            val d = AdbBin.devices(context)
            val s = AdbBin.firstSerial(d.out)
            serial = s
            rooted = Runner.instance.suAlive()
        }.start()
    }

    LaunchedEffect(Unit) {
        discovery.addListener { upd -> endpoints = upd.endpoints }
        discovery.start()
        refreshSerial()
    }

    val pairEp = endpoints.firstOrNull { it.pairing }
    val connectEp = endpoints.firstOrNull { !it.pairing }

    fun pairAndConnect() {
        val ep = endpoints.firstOrNull { it.pairing }
        if (ep == null) {
            note = "nothing yet, open the pairing dialog on the headset"
            return
        }
        if (code.trim().length != 6) {
            note = "type the 6 digit code shown on the headset"
            return
        }
        busy = true
        note = null
        Thread {
            try {
                addLog("pairing to ${ep.host}:${ep.port} ...")
                val r = AdbBin.pair(context, "${ep.host}:${ep.port}", code.trim())
                addLog(r.out.trim())
                if (!r.out.contains("Successfully paired")) {
                    note = "pairing did not take, open the dialog again and retry"
                    return@Thread
                }
                prefs.edit().putBoolean("paired", true).apply()
                paired = true
                addLog("paired - restarting local adb server")
                AdbBin.killServer(context)
                AdbBin.startServer(context)
                
                val target = endpoints.firstOrNull { !it.pairing }?.let { "${it.host}:${it.port}" }
                    ?: "localhost:5555"
                addLog("connecting $target ...")
                val c = AdbBin.connect(context, target)
                addLog(c.out.trim().ifEmpty { "(no output)" })
                refreshSerial()
                note = if (serial != null) "connected" else "paired, waiting for connect"
            } catch (e: Exception) {
                note = e.message ?: "pairing crashed"
            } finally {
                busy = false
            }
        }.start()
    }

    fun connectOnly() {
        busy = true
        note = null
        Thread {
            try {
                val targets = mutableListOf("localhost:5555")
                endpoints.firstOrNull { !it.pairing }?.let { targets.add(0, "${it.host}:${it.port}") }
                for (target in targets) {
                    addLog("connecting $target ...")
                    val c = AdbBin.connect(context, target)
                    addLog(c.out.trim().ifEmpty { "(no output)" })
                    refreshSerial()
                    if (serial != null) break
                }
                note = if (serial != null) "connected" else "could not connect, check wireless debugging on the headset"
            } catch (e: Exception) {
                note = e.message ?: "connect crashed"
            } finally {
                busy = false
            }
        }.start()
    }

    LaunchedEffect(paired) {
        while (true) {
            kotlinx.coroutines.delay(5000)
            if (serial == null && paired && !busy) connectOnly()
        }
    }

    // If a key is already authorised, connect automatically without asking
    // the user to press "Connect without pairing" again.
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(1200)
        if (serial == null && !busy) connectOnly()
    }

fun openAndroidSettingsAppInfo() {
    // Same intent Singularity uses on Quest: App info for the Settings package.
    // It is exported and therefore visible without root; from there "Открыть"
    // opens the real Settings app (and its Developer options).
    Handler(Looper.getMainLooper()).post {
        Toast.makeText(context, "Открываю настройки Android…", Toast.LENGTH_SHORT).show()
    }
    val started = runCatching {
        val intent = Intent("android.settings.APPLICATION_DETAILS_SETTINGS")
            .setData(android.net.Uri.parse("package:com.android.settings"))
            .setPackage("com.android.settings")
            .addFlags(402653184) // 0x18000000, same flags as Singularity
        context.startActivity(intent)
        true
    }.getOrDefault(false)
    if (!started) {
        Thread {
            runCatching {
                dev.roboct.cleanroot.am.Tweaks.runAsRoot(
                    "am start -a android.settings.APPLICATION_DETAILS_SETTINGS " +
                        "-d package:com.android.settings -p com.android.settings -f 0x18000000"
                )
            }
        }.start()
    }
}

fun openDevSettingsRoot() {
    Handler(Looper.getMainLooper()).post {
        Toast.makeText(context, "Открываю настройки разработчика…", Toast.LENGTH_SHORT).show()
    }
    Thread {
        // Root-first: the normal startActivity() attempts can "succeed" but
        // silently do nothing on Quest (Settings is not exported).
        val cmd = "am start -n 'com.android.settings/com.android.settings.Settings\$DevelopmentSettingsDashboardActivity'"
        val ok = runCatching { dev.roboct.cleanroot.am.Tweaks.runAsRoot(cmd) }.getOrDefault(false)
        if (ok) return@Thread
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(
                context,
                "Не удалось открыть: подтверди root в Magisk и повтори",
                Toast.LENGTH_LONG,
            ).show()
            val flags = Intent.FLAG_ACTIVITY_NEW_TASK
            for (i in listOf(
                Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).addFlags(flags),
                Intent().setClassName(
                    "com.android.settings",
                    "com.android.settings.Settings\$DevelopmentSettingsDashboardActivity",
                ).addFlags(flags),
            )) {
                try {
                    context.startActivity(i)
                    return@post
                } catch (_: Throwable) {
                }
            }
        }
    }.start()
}

fun openDevSettings() {
    // Quest hides its Settings activities from normal apps (not exported), so
    // startActivity() silently fails there. Fall back to a root `am start`.
    Handler(Looper.getMainLooper()).post {
        Toast.makeText(context, "Открываю настройки разработчика…", Toast.LENGTH_SHORT).show()
    }
    val flags = Intent.FLAG_ACTIVITY_NEW_TASK
    val attempts = listOf(
        Intent().setClassName("com.android.settings",
                "com.android.settings.Settings\$WirelessDebuggingActivity").addFlags(flags),
            Intent().setClassName("com.android.settings",
                "com.android.settings.Settings\$DevelopmentSettingsDashboardActivity").addFlags(flags),
            Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).addFlags(flags),
        )
    for (i in attempts) {
        try {
            context.startActivity(i)
            return
        } catch (_: ActivityNotFoundException) {
        } catch (_: Exception) {
        }
    }
    Thread {
        val ok = runCatching {
            dev.roboct.cleanroot.am.Tweaks.runAsRoot(
                "am start -n 'com.android.settings/com.android.settings.Settings\$DevelopmentSettingsDashboardActivity'"
            )
        }.getOrDefault(false)
        if (!ok) {
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(
                    context,
                    "Не удалось открыть настройки: нужен root или открой Settings вручную",
                    Toast.LENGTH_LONG,
                ).show()
            }
        }
    }.start()
}

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "Первая настройка: pairing по коду",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Text(
            "Настройки Android → «Открыть» → Для разработчиков → Wireless debugging → Pair device with pairing code. Если пункта Wireless debugging нет — pairing по коду на этом ROM недоступен.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(
            onClick = { openAndroidSettingsAppInfo() },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                "Открыть настройки Android",
                style = MaterialTheme.typography.labelLarge,
            )
        }

        Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceVariant,
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    when {
                        serial != null -> "headset connected"
                        paired -> "paired, waiting for the headset to come online"
                        else -> "not paired yet"
                    },
                    style = MaterialTheme.typography.titleSmall,
                    color = Color.White,
                )
                Text(
                    if (AdbBin.present(context)) "adb is bundled and ready to pair"
                        else "adb is missing from this install, reinstall the app",
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = Color.White,
                )
            }
        }

        if (!paired) {
            Text("Pair with the headset", style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold, color = Color.White)
            Text(
                when {
                    pairEp != null -> "headset found, type the code below"
                    connectEp != null -> "headset reachable, no pairing needed"
                    else -> "searching for the headset, open Pair device on it"
                },
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                color = Color.White,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                OutlinedTextField(
                    value = code,
                    onValueChange = { code = it.filter { ch -> ch.isDigit() }.take(6) },
                    label = { Text("code") },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                )
                Button(onClick = { pairAndConnect() }, enabled = !busy) {
                    Text(if (busy) "pairing..." else "Pair")
                }
            }
            if (connectEp != null) {
                OutlinedButton(onClick = { connectOnly() }, enabled = !busy) {
                    Text("Connect without pairing")
                }
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = { connectOnly() }, enabled = !busy && serial == null) {
                    Text(if (serial != null) "Connected" else "Connect")
                }
                OutlinedButton(onClick = {
                    prefs.edit().putBoolean("paired", false).apply()
                    paired = false
                    code = ""
                }) {
                    Text("Reset pairing")
                }
            }
        }

        note?.let {
            Text(it, color = if (it.startsWith("pairing failed") || it.contains("failed"))
                WarnAmber else OkGreen, style = MaterialTheme.typography.bodyMedium)
        }

        if (log.isNotEmpty()) {
            Text(
                log.take(4).joinToString("\n"),
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                color = Color.White,
            )
        }
    }
}
