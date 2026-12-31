package dev.roboct.cleanroot.am.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.roboct.cleanroot.am.CleanrootSettings

@Composable
fun AppearanceScreen(
    settings: CleanrootSettings,
    onChange: (CleanrootSettings) -> Unit,
    onBack: () -> Unit = {},
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            "Внешний вид",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = TiraText,
        )
        Text(
            "Масштаб применяется сразу ко всему интерфейсу; темы меняют палитру Cleanroot.",
            style = MaterialTheme.typography.bodySmall,
            color = TiraTextDim,
        )

        Surface(
            shape = RoundedCornerShape(24.dp),
            color = TiraCard,
            border = BorderStroke(1.dp, TiraOutline),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Масштаб", color = TiraCaramel, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                    Text("  сейчас ${settings.uiScale}%", color = TiraTextDim, fontSize = 11.sp)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (value in listOf(100, 110, 120, 130, 140)) {
                        val selected = settings.uiScale == value
                        if (selected) {
                            Button(
                                onClick = { onChange(settings.copy(uiScale = value)) },
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
                                modifier = Modifier.width(64.dp).height(38.dp),
                            ) { Text("$value%", fontSize = 12.sp) }
                        } else {
                            OutlinedButton(
                                onClick = { onChange(settings.copy(uiScale = value)) },
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
                                modifier = Modifier.width(64.dp).height(38.dp),
                            ) { Text("$value%", fontSize = 12.sp, color = TiraText) }
                        }
                    }
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(24.dp),
            color = TiraCard,
            border = BorderStroke(1.dp, TiraOutline),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text("Тема", color = TiraCaramel, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                for ((groupName, ids) in TiraThemes.groups) {
                    Text(
                        groupName,
                        color = TiraTextDim,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(top = 4.dp, bottom = 1.dp),
                    )
                    for (id in ids) {
                        val palette = TiraThemes.get(id)
                        val name = TiraThemes.names[id] ?: id
                        val selected = settings.themeId == id
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(if (selected) palette.cardHigh else Color.Transparent)
                                .clickable { onChange(settings.copy(themeId = id)) }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(palette.accent),
                            )
                            Box(
                                modifier = Modifier
                                    .size(18.dp)
                                    .clip(CircleShape)
                                    .background(palette.secondary),
                            )
                            Box(
                                modifier = Modifier
                                    .size(14.dp)
                                    .clip(CircleShape)
                                    .background(palette.sidebar),
                            )
                            Column(modifier = Modifier.weight(1f).padding(start = 4.dp)) {
                                Text(
                                    name + if (id == "caramel") " · по умолчанию" else "",
                                    color = TiraText,
                                    fontSize = 14.sp,
                                )
                                Text(
                                    "акцент + вторичный + сайдбар",
                                    color = TiraTextDim,
                                    fontSize = 10.sp,
                                )
                            }
                            if (selected) {
                                Text("●", color = palette.accent, fontSize = 16.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}
