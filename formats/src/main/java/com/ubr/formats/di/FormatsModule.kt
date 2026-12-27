package com.ubr.formats.di

import com.ubr.core.engine.FormatEngine
import com.ubr.formats.engines.OfficeOpenXmlAndOdfEngine
import com.ubr.formats.engines.PlainTextAndMarkdownEngine
import com.ubr.formats.engines.RtfDocumentEngine
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet

@Module
@InstallIn(SingletonComponent::class)
abstract class FormatsModule {

    @Binds
    @IntoSet
    abstract fun bindPlainTextAndMarkdownEngine(impl: PlainTextAndMarkdownEngine): FormatEngine

    @Binds
    @IntoSet
    abstract fun bindRtfDocumentEngine(impl: RtfDocumentEngine): FormatEngine

    @Binds
    @IntoSet
    abstract fun bindOfficeEngine(impl: OfficeOpenXmlAndOdfEngine): FormatEngine
}
