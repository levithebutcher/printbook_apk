package io.github.zsozso01.platen.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/** One of PrintBook's 6 glassmorphic color themes (matching the approved UI preview). */
enum class PrintBookThemeId(val displayName: String) {
    OCEAN("Ocean Glass"),
    EMERALD("Emerald Mint"),
    SUNSET("Sunset Amber"),
    VIOLET("Royal Violet"),
    MONO("Monochrome Pro"),
    FROST("Light Frost"),
    ;

    companion object {
        fun fromKey(key: String?): PrintBookThemeId = entries.firstOrNull { it.name.equals(key, ignoreCase = true) } ?: OCEAN
    }
}

@Immutable
data class PrintBookPalette(
    val id: PrintBookThemeId,
    val isLight: Boolean,
    val accent1: Color,
    val accent2: Color,
    val background: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val glassCard: Color,
    val glassBorder: Color,
    val glassPill: Color,
    val glassPillBorder: Color,
    val textPrimary: Color,
    val textMuted: Color,
    val success: Color = Color(0xFF34D399),
    val error: Color = Color(0xFFFB7185),
) {
    val accentBrush: Brush get() = Brush.linearGradient(listOf(accent1, accent2))
    val activePillBrush: Brush get() = Brush.linearGradient(listOf(accent1.copy(alpha = 0.28f), accent2.copy(alpha = 0.28f)))
}

fun paletteFor(id: PrintBookThemeId): PrintBookPalette = when (id) {
    PrintBookThemeId.OCEAN -> PrintBookPalette(
        id = id,
        isLight = false,
        accent1 = Color(0xFF38BDF8),
        accent2 = Color(0xFF6366F1),
        background = Color(0xFF0D1117),
        surface = Color(0xFF111418),
        surfaceElevated = Color(0xFF1B1F26),
        glassCard = Color(0x0EFFFFFF),
        glassBorder = Color(0x1AFFFFFF),
        glassPill = Color(0xBD181C26),
        glassPillBorder = Color(0x24FFFFFF),
        textPrimary = Color(0xFFF1F5F9),
        textMuted = Color(0xFF94A3B8),
    )
    PrintBookThemeId.EMERALD -> PrintBookPalette(
        id = id,
        isLight = false,
        accent1 = Color(0xFF34D399),
        accent2 = Color(0xFF06B6D4),
        background = Color(0xFF0A1210),
        surface = Color(0xFF0E1714),
        surfaceElevated = Color(0xFF162420),
        glassCard = Color(0x0EFFFFFF),
        glassBorder = Color(0x1AFFFFFF),
        glassPill = Color(0xC20E1C18),
        glassPillBorder = Color(0x3334D399),
        textPrimary = Color(0xFFECFDF5),
        textMuted = Color(0xFF94A3B8),
    )
    PrintBookThemeId.SUNSET -> PrintBookPalette(
        id = id,
        isLight = false,
        accent1 = Color(0xFFFBBF24),
        accent2 = Color(0xFFF43F5E),
        background = Color(0xFF130E12),
        surface = Color(0xFF171115),
        surfaceElevated = Color(0xFF231A20),
        glassCard = Color(0x0FFFFFFF),
        glassBorder = Color(0x1AFFFFFF),
        glassPill = Color(0xC71E1418),
        glassPillBorder = Color(0x33FBBF24),
        textPrimary = Color(0xFFFFF7ED),
        textMuted = Color(0xFFA8A29E),
    )
    PrintBookThemeId.VIOLET -> PrintBookPalette(
        id = id,
        isLight = false,
        accent1 = Color(0xFFC084FC),
        accent2 = Color(0xFFEC4899),
        background = Color(0xFF110D18),
        surface = Color(0xFF14101C),
        surfaceElevated = Color(0xFF20192B),
        glassCard = Color(0x0FFFFFFF),
        glassBorder = Color(0x1CFFFFFF),
        glassPill = Color(0xC71A1226),
        glassPillBorder = Color(0x38C084FC),
        textPrimary = Color(0xFFFAF5FF),
        textMuted = Color(0xFFA1A1AA),
    )
    PrintBookThemeId.MONO -> PrintBookPalette(
        id = id,
        isLight = false,
        accent1 = Color(0xFFE4E4E7),
        accent2 = Color(0xFF71717A),
        background = Color(0xFF09090B),
        surface = Color(0xFF09090B),
        surfaceElevated = Color(0xFF18181B),
        glassCard = Color(0x0DFFFFFF),
        glassBorder = Color(0x1FFFFFFF),
        glassPill = Color(0xCC18181B),
        glassPillBorder = Color(0x2EFFFFFF),
        textPrimary = Color(0xFFFAFAFA),
        textMuted = Color(0xFFA1A1AA),
    )
    PrintBookThemeId.FROST -> PrintBookPalette(
        id = id,
        isLight = true,
        accent1 = Color(0xFF0284C7),
        accent2 = Color(0xFF4F46E5),
        background = Color(0xFFEEF2F7),
        surface = Color(0xFFF1F5F9),
        surfaceElevated = Color(0xFFFFFFFF),
        glassCard = Color(0xB8FFFFFF),
        glassBorder = Color(0x170F172A),
        glassPill = Color(0xC7FFFFFF),
        glassPillBorder = Color(0x1F0F172A),
        textPrimary = Color(0xFF0F172A),
        textMuted = Color(0xFF475569),
        success = Color(0xFF059669),
        error = Color(0xFFE11D48),
    )
}

val LocalPrintBookPalette = staticCompositionLocalOf { paletteFor(PrintBookThemeId.OCEAN) }

@Composable
fun PrintBookTheme(
    themeId: PrintBookThemeId = PrintBookThemeId.OCEAN,
    content: @Composable () -> Unit,
) {
    val palette = paletteFor(themeId)
    val colorScheme = if (palette.isLight) {
        lightColorScheme(
            primary = palette.accent1,
            onPrimary = Color.White,
            primaryContainer = palette.accent1.copy(alpha = 0.14f),
            onPrimaryContainer = palette.textPrimary,
            secondary = palette.accent2,
            onSecondary = Color.White,
            background = palette.background,
            onBackground = palette.textPrimary,
            surface = palette.surface,
            onSurface = palette.textPrimary,
            surfaceVariant = palette.surfaceElevated,
            onSurfaceVariant = palette.textMuted,
            surfaceContainerLow = palette.surfaceElevated,
            outlineVariant = palette.glassBorder,
            error = palette.error,
        )
    } else {
        darkColorScheme(
            primary = palette.accent1,
            onPrimary = Color(0xFF081018),
            primaryContainer = palette.accent1.copy(alpha = 0.18f),
            onPrimaryContainer = palette.textPrimary,
            secondary = palette.accent2,
            onSecondary = Color.White,
            background = palette.background,
            onBackground = palette.textPrimary,
            surface = palette.surface,
            onSurface = palette.textPrimary,
            surfaceVariant = palette.surfaceElevated,
            onSurfaceVariant = palette.textMuted,
            surfaceContainerLow = palette.surfaceElevated,
            outlineVariant = palette.glassBorder,
            error = palette.error,
        )
    }
    CompositionLocalProvider(LocalPrintBookPalette provides palette) {
        MaterialTheme(colorScheme = colorScheme, content = content)
    }
}

/** Backwards-compatible alias for any Platen preview helper. */
@Composable
fun PlatenTheme(
    darkTheme: Boolean = true,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    PrintBookTheme(
        themeId = if (darkTheme) PrintBookThemeId.OCEAN else PrintBookThemeId.FROST,
        content = content,
    )
}
