package com.ubr.statistics.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.ubr.database.dao.BookDao
import com.ubr.database.dao.StatisticsDao
import com.ubr.database.entity.ReadingGoalEntity
import com.ubr.database.entity.ReadingSessionEntity
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Calendar
import javax.inject.Inject
import kotlin.math.roundToInt

data class StatisticsUiState(
    val totalReadingSeconds: Long = 0L,
    val totalPagesRead: Int = 0,
    val totalWordsRead: Long = 0L,
    val finishedBooksCount: Int = 0,
    val todayMinutesRead: Int = 0,
    val dailyMinutesGoal: Int = 30,
    val yearlyBooksGoal: Int = 24,
    val recentSessions: List<ReadingSessionEntity> = emptyList()
) {
    val wordsPerMinute: Int
        get() = if (totalReadingSeconds >= 60L) {
            ((totalWordsRead * 60L) / totalReadingSeconds).toInt()
        } else {
            0
        }

    val pagesPerHour: Int
        get() = if (totalReadingSeconds >= 60L) {
            ((totalPagesRead * 3600L) / totalReadingSeconds).toInt()
        } else {
            0
        }
}

@HiltViewModel
class StatisticsViewModel @Inject constructor(
    private val statisticsDao: StatisticsDao,
    private val bookDao: BookDao
) : ViewModel() {

    private val sevenDaysAgoMs: Long
        get() = System.currentTimeMillis() - 7L * 24L * 60L * 60L * 1000L

    val uiState: StateFlow<StatisticsUiState> = combine(
        statisticsDao.observeTotalReadingSeconds(),
        statisticsDao.observeTotalPagesRead(),
        statisticsDao.observeTotalWordsRead(),
        bookDao.observeFinishedBooksCount(),
        combine(
            statisticsDao.observeSessionsSince(sevenDaysAgoMs),
            statisticsDao.observeGoal()
        ) { sessions, goal -> sessions to goal }
    ) { totalSec, totalPages, totalWords, finishedBooks, (sessions, goal) ->
        val startOfToday = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val todaySeconds = sessions
            .filter { it.startedAt >= startOfToday }
            .sumOf { it.durationSeconds }

        StatisticsUiState(
            totalReadingSeconds = totalSec,
            totalPagesRead = totalPages,
            totalWordsRead = totalWords,
            finishedBooksCount = finishedBooks,
            todayMinutesRead = (todaySeconds / 60L).toInt(),
            dailyMinutesGoal = goal?.dailyMinutesTarget ?: 30,
            yearlyBooksGoal = goal?.yearlyBooksTarget ?: 24,
            recentSessions = sessions.take(14)
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = StatisticsUiState()
    )

    fun updateGoals(dailyMinutes: Int, yearlyBooks: Int) {
        viewModelScope.launch {
            statisticsDao.upsertGoal(
                ReadingGoalEntity(
                    id = 1,
                    dailyMinutesTarget = dailyMinutes.coerceIn(5, 240),
                    yearlyBooksTarget = yearlyBooks.coerceIn(1, 365)
                )
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatisticsScreen(
    modifier: Modifier = Modifier,
    viewModel: StatisticsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    Scaffold(
        modifier = modifier,
        topBar = { TopAppBar(title = { Text("Статистика чтения") }) }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Основные метрики
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                MetricCard(
                    title = "Общее время",
                    value = formatDuration(state.totalReadingSeconds),
                    modifier = Modifier.weight(1f)
                )
                MetricCard(
                    title = "Прочитано книг",
                    value = "${state.finishedBooksCount}",
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                MetricCard(
                    title = "Страниц",
                    value = "${state.totalPagesRead}",
                    modifier = Modifier.weight(1f)
                )
                MetricCard(
                    title = "Скорость",
                    value = if (state.wordsPerMinute > 0) "${state.wordsPerMinute} сл/мин" else "—",
                    modifier = Modifier.weight(1f)
                )
            }

            // Ежедневная цель
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Ежедневная цель", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Сегодня: ${state.todayMinutesRead} из ${state.dailyMinutesGoal} мин",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = {
                            (state.todayMinutesRead.toFloat() / state.dailyMinutesGoal.coerceAtLeast(1).toFloat())
                                .coerceIn(0f, 1f)
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(12.dp))
                    Text("Настроить цель: ${state.dailyMinutesGoal} мин/день", style = MaterialTheme.typography.labelMedium)
                    Slider(
                        value = state.dailyMinutesGoal.toFloat(),
                        onValueChange = { v -> viewModel.updateGoals(v.roundToInt(), state.yearlyBooksGoal) },
                        valueRange = 10f..180f
                    )
                }
            }

            // Годовая цель
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Годовая цель по книгам", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Завершено: ${state.finishedBooksCount} из ${state.yearlyBooksGoal}",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = {
                            (state.finishedBooksCount.toFloat() / state.yearlyBooksGoal.coerceAtLeast(1).toFloat())
                                .coerceIn(0f, 1f)
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(12.dp))
                    Text("Цель на год: ${state.yearlyBooksGoal} книг", style = MaterialTheme.typography.labelMedium)
                    Slider(
                        value = state.yearlyBooksGoal.toFloat(),
                        onValueChange = { v -> viewModel.updateGoals(state.dailyMinutesGoal, v.roundToInt()) },
                        valueRange = 1f..100f
                    )
                }
            }

            // История активности
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Активность за последние 7 дней", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    if (state.recentSessions.isEmpty()) {
                        Text(
                            text = "Откройте любую книгу — статистика начнёт собираться автоматически.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Text(
                            text = "Сессий чтения за неделю: ${state.recentSessions.size} • " +
                                "Средний темп: ${state.pagesPerHour} стр/ч",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricCard(title: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier = modifier) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(4.dp))
            Text(text = value, style = MaterialTheme.typography.titleLarge)
        }
    }
}

private fun formatDuration(totalSeconds: Long): String {
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    return if (hours > 0) "${hours} ч ${minutes} мин" else "${minutes} мин"
}
