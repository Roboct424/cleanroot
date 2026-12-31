package dev.roboct.cleanroot.am.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import dev.roboct.cleanroot.am.TirLog
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Log filter tabs — one per task area. */
private enum class LogTab(val label: String) {
    ALL("All"),
    ROOT("Root"),
    TWEAKS("Tweaks"),
    PREFS("Prefs"),
    ERRORS("Errors"),
}

private val TAG_RE = Regex("\\[(\\w+)]")
private val ERR_RE = Regex("(?i)(\\bERR\\b|FAIL|failed|denied|not permitted|no such|exception|error)")

private fun lineTag(line: String): String =
    TAG_RE.find(line)?.groupValues?.get(1)?.takeIf { it.length <= 24 } ?: ""

private fun isErrorLine(line: String): Boolean =
    !line.startsWith("===") && ERR_RE.containsMatchIn(line)

/**
 * Filter a journal that may contain app events plus rootbeer/guard sections.
 * External section lines are only included in All / Root / Errors.
 */
private fun filterLines(lines: List<String>, tab: LogTab): List<String> {
    if (tab == LogTab.ALL) return lines
    val out = ArrayList<String>()
    var external = false
    for (line in lines) {
        val header = line.startsWith("===")
        if (header) external = !line.startsWith("=== Cleanroot events")
        val tag = if (external) "" else lineTag(line)
        val include = when (tab) {
            LogTab.ALL -> true
            LogTab.ROOT -> external || tag in setOf(
                "root", "rootbeer", "watchdog", "guard", "EXEC", "OK", "ERR", "WARN", "INFO",
            )
            LogTab.TWEAKS -> !external && tag in setOf("toggle", "action", "apply")
            LogTab.PREFS -> !external && tag in setOf("oprefs", "navigator", "apply")
            LogTab.ERRORS -> if (external) isErrorLine(line) else isErrorLine(line)
        }
        if (include && (!header || external || tab == LogTab.ALL)) out.add(line)
    }
    return out
}

/**
 * Aggregated process journal with task tabs.  Clear clears the app journal AND
 * hides rootbeer/guard tails until "Root logs" is turned back on; "Auto" pauses
 * the 1.5 s refresh.
 */
@Composable
fun LogScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var text by remember { mutableStateOf("") }
    var reload by remember { mutableIntStateOf(0) }
    var autoRefresh by remember { mutableStateOf(true) }
    var showRootLogs by remember { mutableStateOf(true) }
    var tab by remember { mutableStateOf(LogTab.ALL) }
    var lastUpdated by remember { mutableStateOf("—") }
    var flash by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    val clock = remember { SimpleDateFormat("HH:mm:ss", Locale.US) }

    val allLines = remember(text) { text.lines() }
    val visible = remember(text, tab) { filterLines(allLines, tab) }
    val counts = remember(text) {
        LogTab.values().associateWith { t -> filterLines(allLines, t).size }
    }

    LaunchedEffect(Unit) {
        autoRefresh = true
        showRootLogs = true
    }
    LaunchedEffect(reload, autoRefresh, showRootLogs) {
        while (true) {
            text = TirLog.readAll(context, includeExternal = showRootLogs)
            lastUpdated = clock.format(Date())
            if (!autoRefresh) break
            delay(1500)
        }
    }
    LaunchedEffect(visible.size, tab) {
        if (visible.isNotEmpty()) listState.scrollToItem(visible.lastIndex)
    }

    Column(
        modifier = modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Process log",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "Root flow, rootbeer, tweaks, prefs and guard report here · tabs filter by task",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            OutlinedButton(onClick = {
                reload++
                flash = "Refreshed ${clock.format(Date())}"
            }) { Text("Refresh") }
            TextButton(onClick = {
                TirLog.clear(context)
                showRootLogs = false
                tab = LogTab.ALL
                flash = "Cleared ${clock.format(Date())}"
                reload++
            }) { Text("Clear") }
            TextButton(onClick = {
                autoRefresh = !autoRefresh
                flash = if (autoRefresh) "Auto refresh ON" else "Auto refresh OFF"
            }) { Text(if (autoRefresh) "Auto: ON" else "Auto: OFF") }
            TextButton(onClick = {
                showRootLogs = !showRootLogs
                flash = if (showRootLogs) "Root logs shown" else "Root logs hidden"
            }) { Text(if (showRootLogs) "Root logs: ON" else "Root logs: OFF") }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        ) {
            LogTab.values().forEach { t ->
                LogTabChip(t.label, counts[t] ?: 0, tab == t) { tab = t }
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = "Updated $lastUpdated · ${visible.size} lines · ${tab.label}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (flash.isNotEmpty()) {
                Text(
                    text = "· $flash",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = TiraCaramel,
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .background(Color(0xFF171310), RoundedCornerShape(14.dp))
                .border(1.dp, Color(0xFF3A2E26), RoundedCornerShape(14.dp))
                .padding(12.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (visible.isEmpty() || (visible.size == 1 && visible[0].isBlank())) {
                Text(
                    text = "No lines in ${tab.label}",
                    color = Color(0xFFB8A898),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                )
            } else {
                LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                    items(visible.size) { i ->
                        val line = visible[i]
                        val color = when {
                            line.startsWith("===") -> Color(0xFFE9B77A)
                            isErrorLine(line) -> Color(0xFFFF8A80)
                            line.contains("[OK]") || line.contains("stored successfully") || line.contains(" OK ") -> Color(0xFF9BE28F)
                            else -> Color(0xFFE6D8C6)
                        }
                        Text(
                            text = line,
                            color = color,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            lineHeight = 15.sp,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 1.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LogTabChip(label: String, count: Int, selected: Boolean, onClick: () -> Unit) {
    val bg = if (selected) MaterialTheme.colorScheme.primaryContainer
    else MaterialTheme.colorScheme.surfaceContainerHigh
    val fg = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
    else MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 6.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = fg,
        )
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.labelSmall,
            color = fg.copy(alpha = 0.7f),
        )
    }
}
