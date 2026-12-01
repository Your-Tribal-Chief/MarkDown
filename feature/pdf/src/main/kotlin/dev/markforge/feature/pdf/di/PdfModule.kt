package dev.markforge.feature.pdf.di

import dev.markforge.feature.pdf.PdfHomeViewModel
import dev.markforge.feature.pdf.reader.PdfReaderViewModel
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

val pdfModule = module {
    viewModel { params -> PdfReaderViewModel(params.get(), androidContext(), get(), get()) }
    viewModel { PdfHomeViewModel(get()) }
}
