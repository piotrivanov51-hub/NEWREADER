package com.ubr.core.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import kotlinx.serialization.Serializable

/**
 * Пять обязательных тем чтения + полностью настраиваемая цветовая схема.
 */
@Serializable
enum class ReaderThemePreset(val titleRu: String) {
    LIGHT("Светлая"),
    DARK("Тёмная"),
    SEPIA("Сепия"),
    PAPER("Бумажная"),
    NIGHT("Ночная (AMOLED)"),
    CUSTOM("Пользовательская")
}

@Serializable
data class ReaderColorPalette(
    val preset: ReaderThemePreset,
    val backgroundArgb: Long,
    val textArgb: Long,
    val accentArgb: Long,
    val secondaryTextArgb: Long
) {
    val backgroundColor: Color get() = Color(backgroundArgb)
    val textColor: Color get() = Color(textArgb)
    val accentColor: Color get() = Color(accentArgb)
    val secondaryTextColor: Color get() = Color(secondaryTextArgb)

    companion object {
        val Light = ReaderColorPalette(
            preset = ReaderThemePreset.LIGHT,
            backgroundArgb = 0xFFFFFFFF,
            textArgb = 0xFF1A1C1E,
            accentArgb = 0xFF2D5DA1,
            secondaryTextArgb = 0xFF5F6368
        )
        val Dark = ReaderColorPalette(
            preset = ReaderThemePreset.DARK,
            backgroundArgb = 0xFF181A1D,
            textArgb = 0xFFE2E4E8,
            accentArgb = 0xFF8AB4F8,
            secondaryTextArgb = 0xFF9AA0A6
        )
        val Sepia = ReaderColorPalette(
            preset = ReaderThemePreset.SEPIA,
            backgroundArgb = 0xFFF4ECD8,
            textArgb = 0xFF3E2F1C,
            accentArgb = 0xFF8C5319,
            secondaryTextArgb = 0xFF6F5B43
        )
        val Paper = ReaderColorPalette(
            preset = ReaderThemePreset.PAPER,
            backgroundArgb = 0xFFF8F5EE,
            textArgb = 0xFF24221F,
            accentArgb = 0xFF4A6B53,
            secondaryTextArgb = 0xFF6A655D
        )
        val Night = ReaderColorPalette(
            preset = ReaderThemePreset.NIGHT,
            backgroundArgb = 0xFF000000,
            textArgb = 0xFFB0B3B8, // Пониженная контрастность для минимальной нагрузки на глаза
            accentArgb = 0xFF6B8E9B,
            secondaryTextArgb = 0xFF70757A
        )

        fun forPreset(
            preset: ReaderThemePreset,
            customBg: Long = Light.backgroundArgb,
            customText: Long = Light.textArgb,
            customAccent: Long = Light.accentArgb
        ): ReaderColorPalette = when (preset) {
            ReaderThemePreset.LIGHT -> Light
            ReaderThemePreset.DARK -> Dark
            ReaderThemePreset.SEPIA -> Sepia
            ReaderThemePreset.PAPER -> Paper
            ReaderThemePreset.NIGHT -> Night
            ReaderThemePreset.CUSTOM -> ReaderColorPalette(
                preset = ReaderThemePreset.CUSTOM,
                backgroundArgb = customBg,
                textArgb = customText,
                accentArgb = customAccent,
                secondaryTextArgb = customText
            )
        }
    }
}

private val UbrLightColors = lightColorScheme(
    primary = Color(0xFF2B547E),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD6E3FF),
    onPrimaryContainer = Color(0xFF001B3D),
    secondary = Color(0xFF565E71),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFDAE2F9),
    onSecondaryContainer = Color(0xFF131C2B),
    background = Color(0xFFFAF9F6),
    onBackground = Color(0xFF1A1C1E),
    surface = Color(0xFFFAF9F6),
    onSurface = Color(0xFF1A1C1E),
    surfaceVariant = Color(0xFFEAE7DF),
    onSurfaceVariant = Color(0xFF44474E),
    outline = Color(0xFF74777F)
)

private val UbrDarkColors = darkColorScheme(
    primary = Color(0xFFA9C7FF),
    onPrimary = Color(0xFF003063),
    primaryContainer = Color(0xFF0E4681),
    onPrimaryContainer = Color(0xFFD6E3FF),
    secondary = Color(0xFFBEC6DC),
    onSecondary = Color(0xFF283141),
    secondaryContainer = Color(0xFF3E4759),
    onSecondaryContainer = Color(0xFFDAE2F9),
    background = Color(0xFF121316),
    onBackground = Color(0xFFE3E2E6),
    surface = Color(0xFF121316),
    onSurface = Color(0xFFE3E2E6),
    surfaceVariant = Color(0xFF23252A),
    onSurfaceVariant = Color(0xFFC4C6D0),
    outline = Color(0xFF8E9099)
)

val UbrTypography = Typography(
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp,
        lineHeight = 32.sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        lineHeight = 22.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp
    )
)

@Composable
fun UniversalBookReaderTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) UbrDarkColors else UbrLightColors,
        typography = UbrTypography,
        content = content
    )
}
