package com.ubr.settings.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.ubr.core.ui.theme.ReaderColorPalette
import com.ubr.core.ui.theme.ReaderThemePreset
import com.ubr.settings.AppThemeMode
import com.ubr.settings.PageTurnMode
import com.ubr.settings.ReaderFontFamily
import com.ubr.settings.ReaderSettings
import com.ubr.settings.ReaderSettingsRepository
import com.ubr.settings.ScreenOrientationLock
import com.ubr.settings.TextAlignMode
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.math.roundToInt

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val repository: ReaderSettingsRepository
) : ViewModel() {
    val settings: StateFlow<ReaderSettings> = repository.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ReaderSettings()
    )

    fun update(transform: (ReaderSettings) -> ReaderSettings) {
        viewModelScope.launch { repository.update(transform) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val palette = settings.resolvePalette()

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "Настройки читалки",
            style = MaterialTheme.typography.headlineMedium
        )

        // Предпросмотр темы и типографики в реальном времени
        Card(
            colors = CardDefaults.cardColors(containerColor = palette.backgroundColor),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(settings.horizontalMarginDp.dp.coerceAtMost(32.dp))) {
                Text(
                    text = "Предпросмотр страницы",
                    color = palette.accentColor,
                    style = MaterialTheme.typography.labelMedium
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Книга открывается мгновенно, без облаков и подписок. Шрифт, межстрочный интервал и поля применяются сразу ко всем форматам.",
                    color = palette.textColor,
                    fontSize = MaterialTheme.typography.bodyLarge.fontSize * (settings.fontSizeSp / 16f),
                    lineHeight = MaterialTheme.typography.bodyLarge.fontSize * (settings.fontSizeSp / 16f) * settings.lineHeightMultiplier
                )
            }
        }

        // Тема интерфейса
        SectionHeader("Тема интерфейса")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AppThemeMode.entries.forEach { mode ->
                FilterChip(
                    selected = settings.appThemeMode == mode,
                    onClick = { viewModel.update { it.copy(appThemeMode = mode) } },
                    label = { Text(mode.displayNameRu) }
                )
            }
        }

        // Тема чтения (5 обязательных + пользовательская)
        SectionHeader("Тема чтения")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ReaderThemePreset.entries.forEach { preset ->
                val swatch = ReaderColorPalette.forPreset(
                    preset = preset,
                    customBg = settings.customBackgroundArgb,
                    customText = settings.customTextArgb,
                    customAccent = settings.customAccentArgb
                )
                FilterChip(
                    selected = settings.readerThemePreset == preset,
                    onClick = { viewModel.update { it.copy(readerThemePreset = preset) } },
                    leadingIcon = {
                        Box(
                            modifier = Modifier
                                .size(14.dp)
                                .clip(CircleShape)
                                .background(swatch.backgroundColor)
                                .border(1.dp, swatch.textColor, CircleShape)
                        )
                    },
                    label = { Text(preset.titleRu) }
                )
            }
        }

        // Типографика
        SectionHeader("Типографика")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ReaderFontFamily.entries.forEach { family ->
                FilterChip(
                    selected = settings.fontFamily == family,
                    onClick = { viewModel.update { it.copy(fontFamily = family) } },
                    label = { Text(family.displayNameRu) }
                )
            }
        }

        SliderRow(
            label = "Размер шрифта: ${settings.fontSizeSp.roundToInt()} sp",
            value = settings.fontSizeSp,
            valueRange = 12f..34f,
            onValueChange = { v -> viewModel.update { it.copy(fontSizeSp = v) } }
        )

        SliderRow(
            label = "Межстрочный интервал: ${"%.1f".format(settings.lineHeightMultiplier)}x",
            value = settings.lineHeightMultiplier,
            valueRange = 1.1f..2.2f,
            onValueChange = { v -> viewModel.update { it.copy(lineHeightMultiplier = v) } }
        )

        SliderRow(
            label = "Боковые поля: ${settings.horizontalMarginDp} dp",
            value = settings.horizontalMarginDp.toFloat(),
            valueRange = 8f..48f,
            onValueChange = { v -> viewModel.update { it.copy(horizontalMarginDp = v.roundToInt()) } }
        )

        SectionHeader("Выравнивание текста")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextAlignMode.entries.forEach { align ->
                FilterChip(
                    selected = settings.textAlign == align,
                    onClick = { viewModel.update { it.copy(textAlign = align) } },
                    label = { Text(align.displayNameRu) }
                )
            }
        }

        SectionHeader("Навигация и ориентация")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PageTurnMode.entries.forEach { mode ->
                FilterChip(
                    selected = settings.pageTurnMode == mode,
                    onClick = { viewModel.update { it.copy(pageTurnMode = mode) } },
                    label = { Text(mode.displayNameRu) }
                )
            }
        }

        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ScreenOrientationLock.entries.forEach { lock ->
                FilterChip(
                    selected = settings.orientationLock == lock,
                    onClick = { viewModel.update { it.copy(orientationLock = lock) } },
                    label = { Text(lock.displayNameRu) }
                )
            }
        }

        ToggleRow(
            label = "Полноэкранный режим",
            checked = settings.fullScreenImmersive,
            onCheckedChange = { checked -> viewModel.update { it.copy(fullScreenImmersive = checked) } }
        )

        ToggleRow(
            label = "Системная яркость экрана",
            checked = settings.useSystemBrightness,
            onCheckedChange = { checked -> viewModel.update { it.copy(useSystemBrightness = checked) } }
        )

        if (!settings.useSystemBrightness) {
            SliderRow(
                label = "Яркость в читалке: ${(settings.customBrightness * 100).roundToInt()}%",
                value = settings.customBrightness,
                valueRange = 0.05f..1.0f,
                onValueChange = { v -> viewModel.update { it.copy(customBrightness = v) } }
            )
        }

        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary
    )
}

@Composable
private fun SliderRow(
    label: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(text = label, style = MaterialTheme.typography.bodyMedium)
        Slider(value = value, onValueChange = onValueChange, valueRange = valueRange)
    }
}

@Composable
private fun ToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = label, style = MaterialTheme.typography.bodyLarge)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
