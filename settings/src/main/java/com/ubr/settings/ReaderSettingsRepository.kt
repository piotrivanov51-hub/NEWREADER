package com.ubr.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.ubr.core.ui.theme.ReaderThemePreset
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.readerSettingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "universal_reader_settings"
)

@Singleton
class ReaderSettingsRepository @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private object Keys {
        val APP_THEME = stringPreferencesKey("app_theme_mode")
        val READER_THEME = stringPreferencesKey("reader_theme_preset")
        val CUSTOM_BG = longPreferencesKey("custom_bg_argb")
        val CUSTOM_TEXT = longPreferencesKey("custom_text_argb")
        val CUSTOM_ACCENT = longPreferencesKey("custom_accent_argb")
        val FONT_FAMILY = stringPreferencesKey("font_family")
        val FONT_SIZE_SP = floatPreferencesKey("font_size_sp")
        val LINE_HEIGHT = floatPreferencesKey("line_height_multiplier")
        val PARAGRAPH_SPACING = intPreferencesKey("paragraph_spacing_dp")
        val HORIZONTAL_MARGIN = intPreferencesKey("horizontal_margin_dp")
        val VERTICAL_MARGIN = intPreferencesKey("vertical_margin_dp")
        val MAX_TEXT_WIDTH = intPreferencesKey("max_text_width_dp")
        val TEXT_ALIGN = stringPreferencesKey("text_align")
        val PAGE_TURN_MODE = stringPreferencesKey("page_turn_mode")
        val ORIENTATION_LOCK = stringPreferencesKey("orientation_lock")
        val FULLSCREEN = booleanPreferencesKey("fullscreen_immersive")
        val USE_SYSTEM_BRIGHTNESS = booleanPreferencesKey("use_system_brightness")
        val CUSTOM_BRIGHTNESS = floatPreferencesKey("custom_brightness")
        val APP_LANGUAGE = stringPreferencesKey("app_language_code")
    }

    val settingsFlow: Flow<ReaderSettings> = context.readerSettingsDataStore.data.map { prefs ->
        val defaults = ReaderSettings()
        ReaderSettings(
            appThemeMode = prefs[Keys.APP_THEME]?.let { runCatching { AppThemeMode.valueOf(it) }.getOrNull() }
                ?: defaults.appThemeMode,
            readerThemePreset = prefs[Keys.READER_THEME]?.let { runCatching { ReaderThemePreset.valueOf(it) }.getOrNull() }
                ?: defaults.readerThemePreset,
            customBackgroundArgb = prefs[Keys.CUSTOM_BG] ?: defaults.customBackgroundArgb,
            customTextArgb = prefs[Keys.CUSTOM_TEXT] ?: defaults.customTextArgb,
            customAccentArgb = prefs[Keys.CUSTOM_ACCENT] ?: defaults.customAccentArgb,
            fontFamily = prefs[Keys.FONT_FAMILY]?.let { runCatching { ReaderFontFamily.valueOf(it) }.getOrNull() }
                ?: defaults.fontFamily,
            fontSizeSp = (prefs[Keys.FONT_SIZE_SP] ?: defaults.fontSizeSp).coerceIn(11f, 36f),
            lineHeightMultiplier = (prefs[Keys.LINE_HEIGHT] ?: defaults.lineHeightMultiplier).coerceIn(1.1f, 2.4f),
            paragraphSpacingDp = (prefs[Keys.PARAGRAPH_SPACING] ?: defaults.paragraphSpacingDp).coerceIn(0, 32),
            horizontalMarginDp = (prefs[Keys.HORIZONTAL_MARGIN] ?: defaults.horizontalMarginDp).coerceIn(4, 64),
            verticalMarginDp = (prefs[Keys.VERTICAL_MARGIN] ?: defaults.verticalMarginDp).coerceIn(4, 64),
            maxTextWidthDp = (prefs[Keys.MAX_TEXT_WIDTH] ?: defaults.maxTextWidthDp).coerceIn(360, 1200),
            textAlign = prefs[Keys.TEXT_ALIGN]?.let { runCatching { TextAlignMode.valueOf(it) }.getOrNull() }
                ?: defaults.textAlign,
            pageTurnMode = prefs[Keys.PAGE_TURN_MODE]?.let { runCatching { PageTurnMode.valueOf(it) }.getOrNull() }
                ?: defaults.pageTurnMode,
            orientationLock = prefs[Keys.ORIENTATION_LOCK]?.let { runCatching { ScreenOrientationLock.valueOf(it) }.getOrNull() }
                ?: defaults.orientationLock,
            fullScreenImmersive = prefs[Keys.FULLSCREEN] ?: defaults.fullScreenImmersive,
            useSystemBrightness = prefs[Keys.USE_SYSTEM_BRIGHTNESS] ?: defaults.useSystemBrightness,
            customBrightness = (prefs[Keys.CUSTOM_BRIGHTNESS] ?: defaults.customBrightness).coerceIn(0.05f, 1.0f),
            appLanguageCode = prefs[Keys.APP_LANGUAGE] ?: defaults.appLanguageCode
        )
    }

    suspend fun update(transform: (ReaderSettings) -> ReaderSettings) {
        context.readerSettingsDataStore.edit { prefs ->
            val current = ReaderSettings(
                appThemeMode = prefs[Keys.APP_THEME]?.let { runCatching { AppThemeMode.valueOf(it) }.getOrNull() } ?: AppThemeMode.SYSTEM,
                readerThemePreset = prefs[Keys.READER_THEME]?.let { runCatching { ReaderThemePreset.valueOf(it) }.getOrNull() } ?: ReaderThemePreset.PAPER,
                customBackgroundArgb = prefs[Keys.CUSTOM_BG] ?: ReaderSettings().customBackgroundArgb,
                customTextArgb = prefs[Keys.CUSTOM_TEXT] ?: ReaderSettings().customTextArgb,
                customAccentArgb = prefs[Keys.CUSTOM_ACCENT] ?: ReaderSettings().customAccentArgb,
                fontFamily = prefs[Keys.FONT_FAMILY]?.let { runCatching { ReaderFontFamily.valueOf(it) }.getOrNull() } ?: ReaderFontFamily.SERIF,
                fontSizeSp = prefs[Keys.FONT_SIZE_SP] ?: 18f,
                lineHeightMultiplier = prefs[Keys.LINE_HEIGHT] ?: 1.5f,
                paragraphSpacingDp = prefs[Keys.PARAGRAPH_SPACING] ?: 10,
                horizontalMarginDp = prefs[Keys.HORIZONTAL_MARGIN] ?: 20,
                verticalMarginDp = prefs[Keys.VERTICAL_MARGIN] ?: 16,
                maxTextWidthDp = prefs[Keys.MAX_TEXT_WIDTH] ?: 720,
                textAlign = prefs[Keys.TEXT_ALIGN]?.let { runCatching { TextAlignMode.valueOf(it) }.getOrNull() } ?: TextAlignMode.JUSTIFY,
                pageTurnMode = prefs[Keys.PAGE_TURN_MODE]?.let { runCatching { PageTurnMode.valueOf(it) }.getOrNull() } ?: PageTurnMode.TAP_AND_SWIPE,
                orientationLock = prefs[Keys.ORIENTATION_LOCK]?.let { runCatching { ScreenOrientationLock.valueOf(it) }.getOrNull() } ?: ScreenOrientationLock.AUTO,
                fullScreenImmersive = prefs[Keys.FULLSCREEN] ?: true,
                useSystemBrightness = prefs[Keys.USE_SYSTEM_BRIGHTNESS] ?: true,
                customBrightness = prefs[Keys.CUSTOM_BRIGHTNESS] ?: 0.7f,
                appLanguageCode = prefs[Keys.APP_LANGUAGE] ?: "ru"
            )
            val updated = transform(current)
            prefs[Keys.APP_THEME] = updated.appThemeMode.name
            prefs[Keys.READER_THEME] = updated.readerThemePreset.name
            prefs[Keys.CUSTOM_BG] = updated.customBackgroundArgb
            prefs[Keys.CUSTOM_TEXT] = updated.customTextArgb
            prefs[Keys.CUSTOM_ACCENT] = updated.customAccentArgb
            prefs[Keys.FONT_FAMILY] = updated.fontFamily.name
            prefs[Keys.FONT_SIZE_SP] = updated.fontSizeSp
            prefs[Keys.LINE_HEIGHT] = updated.lineHeightMultiplier
            prefs[Keys.PARAGRAPH_SPACING] = updated.paragraphSpacingDp
            prefs[Keys.HORIZONTAL_MARGIN] = updated.horizontalMarginDp
            prefs[Keys.VERTICAL_MARGIN] = updated.verticalMarginDp
            prefs[Keys.MAX_TEXT_WIDTH] = updated.maxTextWidthDp
            prefs[Keys.TEXT_ALIGN] = updated.textAlign.name
            prefs[Keys.PAGE_TURN_MODE] = updated.pageTurnMode.name
            prefs[Keys.ORIENTATION_LOCK] = updated.orientationLock.name
            prefs[Keys.FULLSCREEN] = updated.fullScreenImmersive
            prefs[Keys.USE_SYSTEM_BRIGHTNESS] = updated.useSystemBrightness
            prefs[Keys.CUSTOM_BRIGHTNESS] = updated.customBrightness
            prefs[Keys.APP_LANGUAGE] = updated.appLanguageCode
        }
    }
}
