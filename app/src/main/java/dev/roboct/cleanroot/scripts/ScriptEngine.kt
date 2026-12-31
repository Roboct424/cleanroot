// SPDX-License-Identifier: GPL-3.0-or-later
package dev.roboct.cleanroot.am.scripts

import android.content.Context
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import dev.roboct.cleanroot.am.ui.LogLine
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Frida script injection is NOT part of Cleanroot 2.
 *
 * The old engine/SukiSU/frida-inject build hooks and the bundled
 * libfrida-inject.so were removed for licensing hygiene.  The scripts UI
 * remains visible for its local script library, but the injector is a
 * deliberate no-op with an explicit "unavailable" status.
 */
object ScriptEngine {
    val running = mutableStateOf(false)
    val liveCount = mutableStateOf(0)
    val events = mutableStateListOf<LogLine>()

    private val stamp = SimpleDateFormat("HH:mm:ss", Locale.US)

    fun start(context: Context) {
        // Removed in Cleanroot 2: no injector binary is bundled or staged.
        if (events.none { it.message.contains("Frida injector removed") }) {
            events.add(
                LogLine(
                    stamp.format(Date()),
                    "WARN",
                    "Frida injector removed in Cleanroot 2 — script injection is unavailable",
                )
            )
        }
    }
}
