package com.ubr.settings

import com.ubr.core.ui.theme.ReaderColorPalette
import com.ubr.core.ui.theme.ReaderThemePreset

enum class ReaderFontFamily(val displayNameRu: String, val cssName: String) {
    SERIF("Антиква (Serif)", "Georgia, serif"),
    SANS_SERIF("Гротеск (Sans-serif)", "Roboto, sans-serif"),
    MONOSPACE("Моноширинный", "monospace")
}

enum class TextAlignMode(val displayNameRu: String, val cssValue: String) {
    JUSTIFY("По ширине", "justify"),
    LEFT("По левому краю", "left"),
    CENTER("По центру", "center")
}

enum class PageTurnMode(val displayNameRu: String) {
    TAP_AND_SWIPE("Касание и свайп"),
    VERTICAL_SCROLL("Вертикальная прокрутка"),
    ONE_HANDED("Чтение одной рукой")
}

enum class ScreenOrientationLock(val displayNameRu: String) {
    AUTO("Автоповорот"),
    PORTRAIT("Портретная"),
    LANDSCAPE("Альбомная")
}

enum class AppThemeMode(val displayNameRu: String) {
    SYSTEM("Как в системе"),
    LIGHT("Светлая"),
    DARK("Тёмная")
}

data class ReaderSettings(
    val appThemeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val readerThemePreset: ReaderThemePreset = ReaderThemePreset.PAPER,
    val customBackgroundArgb: Long = ReaderColorPalette.Paper.backgroundArgb,
    val customTextArgb: Long = ReaderColorPalette.Paper.textArgb,
    val customAccentArgb: Long = ReaderColorPalette.Paper.accentArgb,
    val fontFamily: ReaderFontFamily = ReaderFontFamily.SERIF,
    val fontSizeSp: Float = 18f,
    val lineHeightMultiplier: Float = 1.5f,
    val paragraphSpacingDp: Int = 10,
    val horizontalMarginDp: Int = 20,
    val verticalMarginDp: Int = 16,
    val maxTextWidthDp: Int = 720,
    val textAlign: TextAlignMode = TextAlignMode.JUSTIFY,
    val pageTurnMode: PageTurnMode = PageTurnMode.TAP_AND_SWIPE,
    val orientationLock: ScreenOrientationLock = ScreenOrientationLock.AUTO,
    val fullScreenImmersive: Boolean = true,
    val useSystemBrightness: Boolean = true,
    val customBrightness: Float = 0.7f,
    val appLanguageCode: String = "ru"
) {
    fun resolvePalette(): ReaderColorPalette = ReaderColorPalette.forPreset(
        preset = readerThemePreset,
        customBg = customBackgroundArgb,
        customText = customTextArgb,
        customAccent = customAccentArgb
    )
}
