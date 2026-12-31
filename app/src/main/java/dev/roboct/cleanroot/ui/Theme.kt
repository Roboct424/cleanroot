package dev.roboct.cleanroot.am.ui

import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density

/**
 * Colour groups are deliberately separate: background, sidebar, low/high
 * surfaces, primary accent, secondary (amber/labels), tertiary (info/links),
 * status colours and outlines.  Themes redistribute these groups differently
 * instead of only changing one accent colour.
 */
data class TiraPalette(
    val accent: Color,
    val accentDim: Color,
    val accentSoft: Color,
    val onAccent: Color,
    val background: Color,
    val sidebar: Color,
    val card: Color,
    val cardHigh: Color,
    val outline: Color,
    val text: Color,
    val textDim: Color,
    val cocoa: Color,
    val cocoaHigh: Color,
    val secondary: Color,
    val tertiary: Color,
    val success: Color,
    val warning: Color,
    val danger: Color,
)

object TiraThemes {
    val caramel = TiraPalette(
        accent = Color(0xFFECC291), accentDim = Color(0xFFB98F5E), accentSoft = Color(0xFF3D2E1C), onAccent = Color(0xFF241708),
        background = Color(0xFF14100C), sidebar = Color(0xFF0E0A07), card = Color(0xFF1D1710), cardHigh = Color(0xFF281E14),
        outline = Color(0xFF3A2D1E), text = Color(0xFFFFFFFF), textDim = Color(0xFFD6CCBE),
        cocoa = Color(0xFF171210), cocoaHigh = Color(0xFF2A2117), secondary = Color(0xFFF0B85A), tertiary = Color(0xFF6FB3E0),
        success = Color(0xFF66BB6A), warning = Color(0xFFFDD663), danger = Color(0xFFEF6C6C),
    )
    val rose = TiraPalette(
        accent = Color(0xFFFFB3C7), accentDim = Color(0xFFC7778F), accentSoft = Color(0xFF3D1E29), onAccent = Color(0xFF2A1018),
        background = Color(0xFF150C10), sidebar = Color(0xFF0D0609), card = Color(0xFF21141A), cardHigh = Color(0xFF301B25),
        outline = Color(0xFF4A2B37), text = Color(0xFFFFFFFF), textDim = Color(0xFFE6CCD4),
        cocoa = Color(0xFF1B1016), cocoaHigh = Color(0xFF2B1822), secondary = Color(0xFFFFD08A), tertiary = Color(0xFF8AC7FF),
        success = Color(0xFF7ED6A5), warning = Color(0xFFF7D774), danger = Color(0xFFFF7B86),
    )
    val ember = TiraPalette(
        accent = Color(0xFFFFA36B), accentDim = Color(0xFFC97548), accentSoft = Color(0xFF4A2A1C), onAccent = Color(0xFF2A1308),
        background = Color(0xFF160D0A), sidebar = Color(0xFF0E0705), card = Color(0xFF241510), cardHigh = Color(0xFF362018),
        outline = Color(0xFF4E2D22), text = Color(0xFFFFFFFF), textDim = Color(0xFFE8CFC0),
        cocoa = Color(0xFF1A0F0B), cocoaHigh = Color(0xFF2E1B14), secondary = Color(0xFFFFD166), tertiary = Color(0xFF73C7E8),
        success = Color(0xFF84D68D), warning = Color(0xFFFFD166), danger = Color(0xFFFF6B5E),
    )
    val mint = TiraPalette(
        accent = Color(0xFF8FE3C0), accentDim = Color(0xFF5FA88A), accentSoft = Color(0xFF1D3A30), onAccent = Color(0xFF062018),
        background = Color(0xFF0B1411), sidebar = Color(0xFF06100C), card = Color(0xFF12201B), cardHigh = Color(0xFF1B342B),
        outline = Color(0xFF2A463C), text = Color(0xFFFFFFFF), textDim = Color(0xFFC7DED5),
        cocoa = Color(0xFF0F1B17), cocoaHigh = Color(0xFF1B3029), secondary = Color(0xFFFFB86B), tertiary = Color(0xFF6FB3E0),
        success = Color(0xFF7BD88F), warning = Color(0xFFF5D76E), danger = Color(0xFFF07178),
    )
    val azure = TiraPalette(
        accent = Color(0xFF9AC8FF), accentDim = Color(0xFF5F8FC7), accentSoft = Color(0xFF1B2C46), onAccent = Color(0xFF071A2E),
        background = Color(0xFF09111D), sidebar = Color(0xFF050A11), card = Color(0xFF111C2C), cardHigh = Color(0xFF1B2D45),
        outline = Color(0xFF2B405C), text = Color(0xFFFFFFFF), textDim = Color(0xFFC7D4E6),
        cocoa = Color(0xFF0D1725), cocoaHigh = Color(0xFF182A40), secondary = Color(0xFFFFC46B), tertiary = Color(0xFF9C8CFF),
        success = Color(0xFF6FD6A8), warning = Color(0xFFF5D76E), danger = Color(0xFFFF7A7A),
    )
    val violet = TiraPalette(
        accent = Color(0xFFC8B5FF), accentDim = Color(0xFF8D75C9), accentSoft = Color(0xFF2B2140), onAccent = Color(0xFF160D2E),
        background = Color(0xFF100D18), sidebar = Color(0xFF090610), card = Color(0xFF191424), cardHigh = Color(0xFF271E3A),
        outline = Color(0xFF392E52), text = Color(0xFFFFFFFF), textDim = Color(0xFFD4CCE6),
        cocoa = Color(0xFF14101E), cocoaHigh = Color(0xFF221A33), secondary = Color(0xFFF3C76B), tertiary = Color(0xFF75D7D0),
        success = Color(0xFF8FE0A8), warning = Color(0xFFF4D772), danger = Color(0xFFFF7E8E),
    )
    val neon = TiraPalette(
        accent = Color(0xFF60F5D0), accentDim = Color(0xFF3DB99C), accentSoft = Color(0xFF123B35), onAccent = Color(0xFF041A16),
        background = Color(0xFF08080F), sidebar = Color(0xFF050508), card = Color(0xFF11111D), cardHigh = Color(0xFF1D1D32),
        outline = Color(0xFF2E2E4D), text = Color(0xFFFFFFFF), textDim = Color(0xFFC9D4E8),
        cocoa = Color(0xFF0B0B14), cocoaHigh = Color(0xFF1B1B30), secondary = Color(0xFFFF5FD0), tertiary = Color(0xFF8AB4FF),
        success = Color(0xFF60F5A8), warning = Color(0xFFFFD166), danger = Color(0xFFFF5F7A),
    )
    val graphite = TiraPalette(
        accent = Color(0xFFB8E986), accentDim = Color(0xFF7EAA5A), accentSoft = Color(0xFF2A3620), onAccent = Color(0xFF13200A),
        background = Color(0xFF0E1010), sidebar = Color(0xFF080A0A), card = Color(0xFF171B1B), cardHigh = Color(0xFF232C2C),
        outline = Color(0xFF364242), text = Color(0xFFFFFFFF), textDim = Color(0xFFC8D2CC),
        cocoa = Color(0xFF111515), cocoaHigh = Color(0xFF212828), secondary = Color(0xFFE8C46A), tertiary = Color(0xFF7BC8D9),
        success = Color(0xFFA2E08F), warning = Color(0xFFE8C46A), danger = Color(0xFFF27878),
    )

    val names: Map<String, String> = linkedMapOf(
        "caramel" to "Карамель", "rose" to "Роза", "ember" to "Закат",
        "mint" to "Мята", "azure" to "Лазурь", "violet" to "Аметист",
        "neon" to "Неон", "graphite" to "Графит",
    )
    val groups: List<Pair<String, List<String>>> = listOf(
        "Тёплые" to listOf("caramel", "rose", "ember"),
        "Холодные" to listOf("mint", "azure", "violet"),
        "Контрастные" to listOf("neon", "graphite"),
    )

    fun get(id: String): TiraPalette = when (id) {
        "mint" -> mint
        "azure" -> azure
        "rose" -> rose
        "ember" -> ember
        "violet" -> violet
        "neon" -> neon
        "graphite" -> graphite
        else -> caramel
    }
}

private var paletteState by mutableStateOf(TiraThemes.caramel)

val TiraCaramel: Color get() = paletteState.accent
val TiraCaramelDim: Color get() = paletteState.accentDim
val TiraCaramelSoft: Color get() = paletteState.accentSoft
val TiraBackground: Color get() = paletteState.background
val TiraCard: Color get() = paletteState.card
val TiraCardHigh: Color get() = paletteState.cardHigh
val TiraOutline: Color get() = paletteState.outline
val TiraText: Color get() = paletteState.text
val TiraTextDim: Color get() = paletteState.textDim
val TiraCocoa: Color get() = paletteState.cocoa
val TiraCocoaHigh: Color get() = paletteState.cocoaHigh
val TiraAmber: Color get() = paletteState.secondary
val TiraRed: Color get() = paletteState.danger
val TiraBlue: Color get() = paletteState.tertiary
val OkGreen: Color get() = paletteState.success
val WarnAmber: Color get() = paletteState.warning
val ErrRed: Color get() = paletteState.danger

private val NoIndication: IndicationNodeFactory =
    object : IndicationNodeFactory {
        override fun create(source: InteractionSource): Modifier.Node = NoOpNode
        override fun equals(other: Any?) = other === this
        override fun hashCode() = javaClass.hashCode()
    }

private object NoOpNode : Modifier.Node()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CleanrootTheme(
    themeId: String = "caramel",
    uiScale: Float = 1.1f,
    content: @Composable () -> Unit,
) {
    val palette = TiraThemes.get(themeId)
    SideEffect {
        if (paletteState != palette) paletteState = palette
    }
    val baseDensity = LocalDensity.current
    val density = Density(
        density = baseDensity.density * uiScale.coerceIn(0.7f, 1.6f),
        fontScale = baseDensity.fontScale * uiScale.coerceIn(0.7f, 1.6f),
    )
    CompositionLocalProvider(
        LocalIndication provides NoIndication,
        LocalRippleConfiguration provides null,
        LocalDensity provides density,
    ) {
        MaterialTheme(
            colorScheme = darkColorScheme(
                primary = palette.accent,
                onPrimary = palette.onAccent,
                primaryContainer = palette.accentSoft,
                onPrimaryContainer = palette.text,
                secondary = palette.secondary,
                onSecondary = palette.onAccent,
                secondaryContainer = palette.cardHigh,
                onSecondaryContainer = palette.text,
                tertiary = palette.tertiary,
                onTertiary = palette.onAccent,
                background = palette.background,
                onBackground = palette.text,
                surface = palette.cocoa,
                onSurface = palette.text,
                surfaceVariant = palette.cardHigh,
                onSurfaceVariant = palette.textDim,
                surfaceContainerLowest = palette.sidebar,
                surfaceContainerLow = palette.card,
                surfaceContainer = palette.cardHigh,
                surfaceContainerHigh = palette.cardHigh,
                surfaceContainerHighest = palette.outline,
                outline = palette.outline,
                outlineVariant = palette.outline,
                error = palette.danger,
                onError = Color(0xFF2A0A08),
            ),
            content = content,
        )
    }
}
