package com.ubr.bookmarks

import android.content.Context
import android.content.Intent
import com.ubr.database.dao.BookDao
import com.ubr.database.dao.BookmarkAnnotationDao
import com.ubr.database.entity.AnnotationType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Экспорт закладок, цветных выделений и заметок книги в Markdown или TXT.
 */
@Singleton
class BookmarksExporter @Inject constructor(
    private val bookDao: BookDao,
    private val bookmarkDao: BookmarkAnnotationDao
) {
    suspend fun exportToMarkdown(bookId: Long): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val book = bookDao.getById(bookId) ?: error("Книга не найдена")
            val items = bookmarkDao.observeForBook(bookId).first()
            val dateFormat = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale("ru"))

            buildString {
                appendLine("# ${book.title}")
                if (book.authorsDisplay.isNotBlank()) {
                    appendLine("**Автор:** ${book.authorsDisplay}")
                }
                appendLine("**Экспортировано заметок:** ${items.size}")
                appendLine()

                for (item in items) {
                    val label = when (item.type) {
                        AnnotationType.BOOKMARK -> "Закладка"
                        AnnotationType.HIGHLIGHT -> "Выделение"
                        AnnotationType.NOTE -> "Заметка"
                    }
                    val dateStr = dateFormat.format(Date(item.createdAt))
                    appendLine("## $label — ${item.chapterTitle ?: "Позиция"} ($dateStr)")
                    if (!item.quoteText.isNullOrBlank()) {
                        appendLine("> ${item.quoteText}")
                        appendLine()
                    }
                    if (!item.noteText.isNullOrBlank()) {
                        appendLine(item.noteText)
                        appendLine()
                    }
                }
            }
        }
    }

    fun shareExportedText(context: Context, bookTitle: String, markdownContent: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/markdown"
            putExtra(Intent.EXTRA_SUBJECT, "Заметки к книге: $bookTitle")
            putExtra(Intent.EXTRA_TEXT, markdownContent)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(intent, "Экспорт заметок"))
    }
}
