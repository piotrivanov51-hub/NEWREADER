package com.ubr.formats

import com.ubr.core.engine.FormatEngine
import com.ubr.core.model.BookFormat
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Центральный реестр движков форматов.
 * Любой новый модуль просто регистрирует свой FormatEngine через Hilt @IntoSet.
 */
@Singleton
class FormatRegistry @Inject constructor(
    private val engines: Set<@JvmSuppressWildcards FormatEngine>
) {
    fun engineFor(format: BookFormat): FormatEngine? =
        engines.firstOrNull { format in it.supportedFormats }

    fun supportedFormats(): Set<BookFormat> =
        engines.flatMap { it.supportedFormats }.toSet()
}
