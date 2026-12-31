package dev.roboct.cleanroot.am.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.roboct.cleanroot.am.CleanrootSettings

enum class SettingsPage { ROOT, AFTER_ROOT, ABOUT, APPEARANCE }


data class SettingsGroup(
    val label: String,
    val desc: String,
    val rows: List<SettingsRowSpec>,
)

data class SettingsRowSpec(
    val title: String,
    val desc: String,
    val kind: Kind,
) {
    enum class Kind { OPEN_MANAGER, KEEP_SCREEN_ON, AUTO_LAUNCH,
        VERSION, ROOT_TYPE, ABOUT_TEXT, ALLOW_UNSUPPORTED, DEV_TIMER }
}

private val BentoSpacing = 10.dp
private val BentoVPadTop = 4.dp
private val BentoVPadBottom = 18.dp

@Composable
fun SettingsScreen(
    settings: CleanrootSettings,
    onChange: (CleanrootSettings) -> Unit,
    page: SettingsPage?,
    onPageChange: (SettingsPage?) -> Unit,
    group: SettingsGroup?,
    onGroupChange: (SettingsGroup?) -> Unit,
) {

    val cat = page
    val currentGroup = group
    if (cat == SettingsPage.APPEARANCE) {
        AppearanceScreen(settings, onChange, onBack = { onPageChange(null) })
        return
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            AnimatedContent(
                targetState = Pair(cat, currentGroup),
                transitionSpec = {
                    val forward = depthOf(targetState) > depthOf(initialState)
                    (
                        if (forward) slideInHorizontally(tween(260)) { it / 4 }
                        else slideInHorizontally(tween(260)) { -it / 4 }
                    ) + fadeIn(tween(240)) togetherWith (
                        if (forward) slideOutHorizontally(tween(200)) { -it / 4 }
                        else slideOutHorizontally(tween(200)) { it / 4 }
                    ) + fadeOut(tween(150))
                },
                label = "settings",
            ) { nav ->
            val p = nav.first as SettingsPage?
            val g = nav.second as SettingsGroup?
            val level: Int = when { p == null -> 1; g == null -> 2; else -> 3 }
            val tiles: List<Any> = when (level) {
                1 -> categoryTiles
                2 -> groupsFor(p!!)
                else -> g!!.rows
            }
            val odd = tiles.size % 2 == 1
            // Compact bento tiles; do not stretch one/two settings tiles to
            // the full height of the panel.
            val tileHeight = when (level) {
                1, 2 -> 104.dp
                else -> 96.dp
            }

            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                horizontalArrangement = Arrangement.spacedBy(BentoSpacing),
                verticalArrangement = Arrangement.spacedBy(BentoSpacing),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = BentoVPadTop,
                    bottom = BentoVPadBottom,
                ),
                modifier = Modifier.fillMaxSize(),
            ) {
                when (level) {
                    1 -> items(tiles as List<Triple<SettingsPage, String, String>>, key = { it.first.name },
                        span = { if (odd && it == tiles.last()) GridItemSpan(2) else GridItemSpan(1) }) { (p, title, desc) ->
                        BentoCategoryTile(
                            title = title,
                            desc = desc,
                            modifier = Modifier.fillMaxWidth().height(tileHeight),
                            onClick = { onPageChange(p) },
                        )
                    }
                    2 -> items(tiles as List<SettingsGroup>, key = { it.label },
                        span = { if (odd && it == tiles.last()) GridItemSpan(2) else GridItemSpan(1) }) { g ->
                        BentoCategoryTile(
                            title = g.label,
                            desc = g.desc,
                            modifier = Modifier.fillMaxWidth().height(tileHeight),
                            onClick = { onGroupChange(g) },
                        )
                    }
                    else -> items(tiles as List<SettingsRowSpec>, key = { it.title.ifBlank { "about-text" } },
                        span = { GridItemSpan(2) }) { row ->
                        SettingsRowTile(row, settings, onChange, Modifier.fillMaxWidth().height(tileHeight))
                    }
                }
            }
            }
        }
}

private fun depthOf(nav: Pair<Any?, Any?>): Int =
    (if (nav.first != null) 1 else 0) + (if (nav.second != null) 1 else 0)

private val categoryTiles = listOf(
        Triple(SettingsPage.APPEARANCE, "Appearance", "Scale, color themes and rounded corners"),
        Triple(SettingsPage.AFTER_ROOT, "After Root", "Boot guards, wake, reboot"),
    Triple(SettingsPage.ABOUT, "About", "Version and behavior"),
)

private fun groupsFor(page: SettingsPage): List<SettingsGroup> = when (page) {
        SettingsPage.AFTER_ROOT -> listOf(
            SettingsGroup("System Behavior", "What happens right after the run", listOf(
            SettingsRowSpec("Keep Screen On", "Holds the display awake while rooting", SettingsRowSpec.Kind.KEEP_SCREEN_ON),
            SettingsRowSpec("Open on boot", "Opens Cleanroot automatically when the headset starts or the user signs in", SettingsRowSpec.Kind.AUTO_LAUNCH),
        )),
    )
    else -> listOf(
        SettingsGroup("Info", "Version and behavior", listOf(
            SettingsRowSpec("Version", "", SettingsRowSpec.Kind.VERSION),
            SettingsRowSpec("Root Type", "", SettingsRowSpec.Kind.ROOT_TYPE),
            SettingsRowSpec("", "Cleanroot roots the headset at runtime - nothing is written to the system partition, and a reboot clears root.", SettingsRowSpec.Kind.ABOUT_TEXT),
        )),
        SettingsGroup("Experimental (dev)", "Dangerous: use only for porting and manual scripts", listOf(
            SettingsRowSpec("Bypass firmware gate", "Allow starting timer on an unsupported kernel/build. A wrong profile can panic the kernel; reboot to recover. Default off.", SettingsRowSpec.Kind.ALLOW_UNSUPPORTED),
            SettingsRowSpec("Dev timer override", "Auto, timer (488), or timer_v29. Only used while the gate bypass is on; dev can apply an unverified profile manually.", SettingsRowSpec.Kind.DEV_TIMER),
        )),
    )
}

@Composable
private fun SettingsRowTile(
    row: SettingsRowSpec,
    settings: CleanrootSettings,
    onChange: (CleanrootSettings) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            when (row.kind) {
                SettingsRowSpec.Kind.ABOUT_TEXT -> {
                    Text(
                        text = row.desc,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                SettingsRowSpec.Kind.VERSION -> {
                    Text(row.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Text("0.9.1-cleanroot2-alpha", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                SettingsRowSpec.Kind.ROOT_TYPE -> {
                    Text(row.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    Text("Per-boot", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                SettingsRowSpec.Kind.OPEN_MANAGER,
                SettingsRowSpec.Kind.KEEP_SCREEN_ON,
                SettingsRowSpec.Kind.AUTO_LAUNCH,
                SettingsRowSpec.Kind.ALLOW_UNSUPPORTED,
                SettingsRowSpec.Kind.DEV_TIMER -> {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Text(row.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            Text(
                                row.desc,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        when (row.kind) {
                            SettingsRowSpec.Kind.OPEN_MANAGER -> RowToggle(settings.autoOpenManager) { onChange(settings.copy(autoOpenManager = it)) }
                            SettingsRowSpec.Kind.KEEP_SCREEN_ON -> RowToggle(settings.keepScreenOn) { onChange(settings.copy(keepScreenOn = it)) }
                            SettingsRowSpec.Kind.AUTO_LAUNCH -> RowToggle(settings.autoLaunch) { onChange(settings.copy(autoLaunch = it)) }
                            SettingsRowSpec.Kind.ALLOW_UNSUPPORTED -> RowToggle(settings.allowUnsupportedRoot) { onChange(settings.copy(allowUnsupportedRoot = it)) }
                            SettingsRowSpec.Kind.DEV_TIMER -> {
                                val next = when (settings.devTimerAsset) {
                                    "auto" -> "timer"
                                    "timer" -> "timer_v29"
                                    "timer_v29" -> "timer_public"
                                    "timer_public" -> "timer_public_3s"
                                    else -> "auto"
                                }
                                TextButton(onClick = { onChange(settings.copy(devTimerAsset = next)) }) {
                                    Text(settings.devTimerAsset)
                                }
                            }
                            else -> {}
                        }
                    }
                }
                else -> {}
            }
        }
    }
}

@Composable
private fun RowToggle(checked: Boolean, onChange: (Boolean) -> Unit) {
    Switch(colors = tiraSwitchColors(), checked = checked, onCheckedChange = onChange)
}
