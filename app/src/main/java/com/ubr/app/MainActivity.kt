package com.ubr.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.CollectionsBookmark
import androidx.compose.material.icons.outlined.LibraryBooks
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ubr.core.ui.theme.UniversalBookReaderTheme
import com.ubr.library.ui.CollectionsScreen
import com.ubr.library.ui.LibraryFilterTab
import com.ubr.library.ui.LibraryScreen
import com.ubr.reader.ui.ReaderScreen
import com.ubr.settings.AppThemeMode
import com.ubr.settings.ReaderSettings
import com.ubr.settings.ReaderSettingsRepository
import com.ubr.settings.ui.SettingsScreen
import com.ubr.statistics.ui.StatisticsScreen
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

private enum class RootDestination(
    val labelRu: String,
    val icon: ImageVector
) {
    LIBRARY("Библиотека", Icons.Outlined.LibraryBooks),
    READING("Читаю", Icons.Outlined.AutoStories),
    COLLECTIONS("Коллекции", Icons.Outlined.CollectionsBookmark),
    STATISTICS("Статистика", Icons.Outlined.BarChart),
    SETTINGS("Настройки", Icons.Outlined.Settings)
}

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var settingsRepository: ReaderSettingsRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val settings by settingsRepository.settingsFlow.collectAsStateWithLifecycle(
                initialValue = ReaderSettings()
            )
            val darkTheme = when (settings.appThemeMode) {
                AppThemeMode.SYSTEM -> isSystemInDarkTheme()
                AppThemeMode.LIGHT -> false
                AppThemeMode.DARK -> true
            }
            UniversalBookReaderTheme(darkTheme = darkTheme) {
                UniversalBookReaderRoot()
            }
        }
    }
}

@Composable
private fun UniversalBookReaderRoot() {
    var currentDestination by rememberSaveable { mutableStateOf(RootDestination.LIBRARY) }
    var activeBookId by rememberSaveable { mutableStateOf<Long?>(null) }

    val openedBookId = activeBookId
    if (openedBookId != null) {
        ReaderScreen(
            bookId = openedBookId,
            onBack = { activeBookId = null }
        )
        return
    }

    NavigationSuiteScaffold(
        navigationSuiteItems = {
            RootDestination.entries.forEach { destination ->
                item(
                    icon = { Icon(destination.icon, contentDescription = destination.labelRu) },
                    label = { Text(destination.labelRu) },
                    selected = currentDestination == destination,
                    onClick = { currentDestination = destination }
                )
            }
        }
    ) {
        when (currentDestination) {
            RootDestination.LIBRARY -> LibraryScreen(
                onOpenBook = { bookId -> activeBookId = bookId },
                initialTab = LibraryFilterTab.ALL
            )
            RootDestination.READING -> LibraryScreen(
                onOpenBook = { bookId -> activeBookId = bookId },
                initialTab = LibraryFilterTab.CONTINUE
            )
            RootDestination.COLLECTIONS -> CollectionsScreen()
            RootDestination.STATISTICS -> StatisticsScreen()
            RootDestination.SETTINGS -> SettingsScreen()
        }
    }
}
