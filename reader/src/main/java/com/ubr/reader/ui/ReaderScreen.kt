package com.ubr.reader.ui

import android.annotation.SuppressLint
import android.webkit.WebView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ubr.core.ui.theme.ReaderThemePreset
import com.ubr.reader.ReaderViewModel
import com.ubr.settings.ReaderFontFamily
import com.ubr.settings.ReaderSettings
import kotlin.math.roundToInt

private enum class ReaderSheet { NONE, TOC, SEARCH, BOOKMARKS, APPEARANCE }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ReaderScreen(
    bookId: Long,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ReaderViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val palette = settings.resolvePalette()
    var activeSheet by remember { mutableStateOf(ReaderSheet.NONE) }
    var searchQuery by remember { mutableStateOf("") }

    val screenWidthPx = with(LocalDensity.current) {
        LocalConfiguration.current.screenWidthDp.dp.roundToPx()
    }

    LaunchedEffect(bookId) {
        viewModel.openBook(bookId, targetWidthPx = screenWidthPx)
    }

    DisposableEffect(Unit) {
        onDispose { viewModel.flushReadingSession() }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(palette.backgroundColor)
    ) {
        when {
            state.isLoading -> {
                CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
            }
            state.errorMessage != null -> {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = state.errorMessage.orEmpty(),
                        color = palette.textColor,
                        style = MaterialTheme.typography.bodyLarge
                    )
                    FilterChip(selected = false, onClick = onBack, label = { Text("Вернуться в библиотеку") })
                }
            }
            state.isFixedLayout -> {
                FixedPageCanvas(
                    bitmap = state.currentPageBitmap,
                    invertForNight = settings.readerThemePreset == ReaderThemePreset.DARK ||
                        settings.readerThemePreset == ReaderThemePreset.NIGHT,
                    onTapCenter = viewModel::toggleHud,
                    onTapLeft = { viewModel.goToPrevious(screenWidthPx) },
                    onTapRight = { viewModel.goToNext(screenWidthPx) }
                )
            }
            else -> {
                ReflowableWebView(
                    htmlBody = state.currentChapter?.htmlContent.orEmpty(),
                    settings = settings,
                    onToggleHud = viewModel::toggleHud
                )
            }
        }

        // Верхняя панель управления
        AnimatedVisibility(
            visible = state.hudVisible,
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Назад")
                    }
                },
                title = {
                    Column {
                        Text(
                            text = state.book?.title.orEmpty(),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.titleMedium
                        )
                        val sub = if (state.isFixedLayout) {
                            "Стр. ${state.currentPageIndex + 1} из ${state.totalPages}"
                        } else {
                            state.currentChapter?.title ?: "Глава ${state.currentChapterIndex + 1}/${state.totalChapters}"
                        }
                        Text(
                            text = sub,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { activeSheet = ReaderSheet.SEARCH }) {
                        Icon(Icons.Outlined.Search, contentDescription = "Поиск по книге")
                    }
                    IconButton(onClick = { viewModel.addQuickBookmark() }) {
                        Icon(Icons.Outlined.BookmarkAdd, contentDescription = "Добавить закладку")
                    }
                    IconButton(onClick = { activeSheet = ReaderSheet.BOOKMARKS }) {
                        Icon(Icons.Outlined.Bookmarks, contentDescription = "Закладки")
                    }
                    IconButton(onClick = { activeSheet = ReaderSheet.TOC }) {
                        Icon(Icons.AutoMirrored.Outlined.FormatListBulleted, contentDescription = "Содержание")
                    }
                    IconButton(onClick = { activeSheet = ReaderSheet.APPEARANCE }) {
                        Icon(Icons.Outlined.Tune, contentDescription = "Шрифт и тема")
                    }
                }
            )
        }

        // Нижняя панель навигации и прогресса
        AnimatedVisibility(
            visible = state.hudVisible && !state.isLoading && state.errorMessage == null,
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Surface(tonalElevation = 4.dp, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        IconButton(onClick = { viewModel.goToPrevious(screenWidthPx) }) {
                            Icon(Icons.Outlined.ChevronLeft, contentDescription = "Предыдущая")
                        }
                        Text(
                            text = "${state.progressPercent.roundToInt()}%",
                            style = MaterialTheme.typography.titleMedium
                        )
                        IconButton(onClick = { viewModel.goToNext(screenWidthPx) }) {
                            Icon(Icons.Outlined.ChevronRight, contentDescription = "Следующая")
                        }
                    }
                    Slider(
                        value = state.progressPercent,
                        onValueChange = { viewModel.jumpToPercent(it, screenWidthPx) },
                        valueRange = 0f..100f
                    )
                }
            }
        }
    }

    // Модальные панели: Содержание / Поиск / Закладки / Оформление
    if (activeSheet != ReaderSheet.NONE) {
        ModalBottomSheet(onDismissRequest = { activeSheet = ReaderSheet.NONE }) {
            when (activeSheet) {
                ReaderSheet.TOC -> {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text("Содержание", style = MaterialTheme.typography.titleLarge)
                        Spacer(Modifier.height(8.dp))
                        LazyColumn {
                            items(state.toc, key = { it.id }) { item ->
                                Text(
                                    text = item.title,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            if (item.pageIndex != null && state.isFixedLayout) {
                                                viewModel.goToPage(item.pageIndex!!, screenWidthPx)
                                            } else {
                                                viewModel.goToChapter(item.chapterIndex)
                                            }
                                            activeSheet = ReaderSheet.NONE
                                        }
                                        .padding(
                                            start = (item.level * 16).dp,
                                            top = 12.dp,
                                            bottom = 12.dp
                                        )
                                )
                            }
                        }
                    }
                }
                ReaderSheet.SEARCH -> {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text("Поиск по книге", style = MaterialTheme.typography.titleLarge)
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = {
                                searchQuery = it
                                viewModel.searchInBook(it)
                            },
                            placeholder = { Text("Введите слово или фразу…") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(8.dp))
                        LazyColumn {
                            items(state.searchResults) { match ->
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            viewModel.goToChapter(match.chapterIndex)
                                            activeSheet = ReaderSheet.NONE
                                        }
                                        .padding(vertical = 8.dp)
                                ) {
                                    Text("Глава ${match.chapterIndex + 1}", style = MaterialTheme.typography.labelMedium)
                                    Text("…${match.snippet}…", style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                    }
                }
                ReaderSheet.BOOKMARKS -> {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text("Закладки и заметки (${state.bookmarks.size})", style = MaterialTheme.typography.titleLarge)
                        Spacer(Modifier.height(8.dp))
                        LazyColumn {
                            items(state.bookmarks, key = { it.id }) { bm ->
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 8.dp)
                                ) {
                                    Text(bm.chapterTitle ?: "Закладка", style = MaterialTheme.typography.titleMedium)
                                    bm.quoteText?.let { Text("«$it»", style = MaterialTheme.typography.bodyMedium) }
                                    bm.noteText?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                                }
                            }
                        }
                    }
                }
                ReaderSheet.APPEARANCE -> {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("Оформление чтения", style = MaterialTheme.typography.titleLarge)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ReaderThemePreset.entries.forEach { preset ->
                                FilterChip(
                                    selected = settings.readerThemePreset == preset,
                                    onClick = { viewModel.updateSettings { it.copy(readerThemePreset = preset) } },
                                    label = { Text(preset.titleRu) }
                                )
                            }
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ReaderFontFamily.entries.forEach { family ->
                                FilterChip(
                                    selected = settings.fontFamily == family,
                                    onClick = { viewModel.updateSettings { it.copy(fontFamily = family) } },
                                    label = { Text(family.displayNameRu) }
                                )
                            }
                        }
                        Text("Размер шрифта: ${settings.fontSizeSp.roundToInt()} sp")
                        Slider(
                            value = settings.fontSizeSp,
                            onValueChange = { v -> viewModel.updateSettings { it.copy(fontSizeSp = v) } },
                            valueRange = 12f..34f
                        )
                        Text("Межстрочный интервал: ${"%.1f".format(settings.lineHeightMultiplier)}x")
                        Slider(
                            value = settings.lineHeightMultiplier,
                            onValueChange = { v -> viewModel.updateSettings { it.copy(lineHeightMultiplier = v) } },
                            valueRange = 1.1f..2.2f
                        )
                        Spacer(Modifier.height(16.dp))
                    }
                }
                ReaderSheet.NONE -> Unit
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun ReflowableWebView(
    htmlBody: String,
    settings: ReaderSettings,
    onToggleHud: () -> Unit
) {
    val palette = settings.resolvePalette()
    val bgHex = String.format("#%06X", (0xFFFFFF and palette.backgroundArgb.toInt()))
    val textHex = String.format("#%06X", (0xFFFFFF and palette.textArgb.toInt()))
    val accentHex = String.format("#%06X", (0xFFFFFF and palette.accentArgb.toInt()))

    val styledHtml = remember(htmlBody, settings) {
        """
        <!DOCTYPE html>
        <html>
        <head>
        <meta name="viewport" content="width=device-width, initial-scale=1.0, user-scalable=no"/>
        <style>
            body {
                background-color: $bgHex;
                color: $textHex;
                font-family: ${settings.fontFamily.cssName};
                font-size: ${settings.fontSizeSp}px;
                line-height: ${settings.lineHeightMultiplier};
                margin: ${settings.verticalMarginDp}px ${settings.horizontalMarginDp}px 80px ${settings.horizontalMarginDp}px;
                max-width: ${settings.maxTextWidthDp}px;
                text-align: ${settings.textAlign.cssValue};
                word-wrap: break-word;
            }
            p { margin-bottom: ${settings.paragraphSpacingDp}px; text-indent: 1.2em; }
            p.verse { text-indent: 0; font-style: italic; margin-left: 1.5em; }
            h1, h2, h3 { color: $accentHex; text-align: left; }
            img { max-width: 100%; height: auto; display: block; margin: 12px auto; }
            table { border-collapse: collapse; width: 100%; font-size: 0.9em; overflow-x: auto; display: block; }
            td, th { border: 1px solid $accentHex; padding: 6px; }
        </style>
        </head>
        <body>$htmlBody</body>
        </html>
        """.trimIndent()
    }

    AndroidView(
        factory = { ctx ->
            WebView(ctx).apply {
                settings.let { _ -> }
                this.settings.javaScriptEnabled = false
                this.settings.allowFileAccess = false
                this.settings.allowContentAccess = false
                setOnClickListener { onToggleHud() }
            }
        },
        update = { webView ->
            webView.setBackgroundColor(palette.backgroundArgb.toInt())
            webView.loadDataWithBaseURL(null, styledHtml, "text/html", "UTF-8", null)
        },
        modifier = Modifier.fillMaxSize()
    )
}

@Composable
private fun FixedPageCanvas(
    bitmap: android.graphics.Bitmap?,
    invertForNight: Boolean,
    onTapCenter: () -> Unit,
    onTapLeft: () -> Unit,
    onTapRight: () -> Unit
) {
    var scale by remember(bitmap) { mutableFloatStateOf(1f) }
    var offset by remember(bitmap) { mutableStateOf(Offset.Zero) }

    val invertFilter = remember(invertForNight) {
        if (invertForNight) {
            ColorFilter.colorMatrix(
                ColorMatrix(
                    floatArrayOf(
                        -1f, 0f, 0f, 0f, 255f,
                        0f, -1f, 0f, 0f, 255f,
                        0f, 0f, -1f, 0f, 255f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
        } else {
            null
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, zoom, _ ->
                    scale = (scale * zoom).coerceIn(1f, 4f)
                    offset = if (scale > 1f) offset + pan else Offset.Zero
                }
            }
            .pointerInput(Unit) {
                detectTapGestures { tap ->
                    val third = size.width / 3f
                    when {
                        tap.x < third -> onTapLeft()
                        tap.x > third * 2 -> onTapRight()
                        else -> onTapCenter()
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = "Страница документа",
                contentScale = ContentScale.Fit,
                colorFilter = invertFilter,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(
                        scaleX = scale,
                        scaleY = scale,
                        translationX = offset.x,
                        translationY = offset.y
                    )
            )
        }
    }
}
