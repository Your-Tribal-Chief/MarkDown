package dev.markforge.core.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import dev.markforge.core.data.repo.SettingsRepository
import dev.markforge.core.model.GlassStyleConfig
import dev.markforge.core.model.PdfPagingMode
import dev.markforge.core.model.PdfReadingConfig
import dev.markforge.core.model.PdfThemeMode
import dev.markforge.core.model.UiStyle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SettingsRepositoryTest {
    @get:Rule val tmp = TemporaryFolder()
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    @After fun tearDown() = scope.cancel()

    private fun repo() = SettingsRepository(
        PreferenceDataStoreFactory.create(scope = scope) { File(tmp.root, "test.preferences_pb") },
    )

    @Test fun defaultsThenPersistsClampedGlassConfig() = runBlocking {
        val repo = repo()
        assertEquals(GlassStyleConfig(), repo.glassConfig.first())

        repo.setGlassConfig(GlassStyleConfig(uiStyle = UiStyle.MATERIAL_YOU, blurRadiusDp = 999f))
        val stored = repo.glassConfig.first()
        assertEquals(UiStyle.MATERIAL_YOU, stored.uiStyle)
        assertEquals(60f, stored.blurRadiusDp, 0f)

        repo.updateGlassConfig { it.copy(frost = 0.1f) }
        assertEquals(0.1f, repo.glassConfig.first().frost, 0.0001f)
        assertEquals(UiStyle.MATERIAL_YOU, repo.glassConfig.first().uiStyle)
    }

    @Test fun readerThemeSelection() = runBlocking {
        val repo = repo()
        assertEquals("ios_glass_light", repo.readerThemeId.first())
        assertEquals(null, repo.readerThemeChoice.first())
        repo.setReaderThemeId("nord")
        assertEquals("nord", repo.readerThemeId.first())
        assertEquals("nord", repo.readerThemeChoice.first())
    }

    @Test fun codeLineNumbersToggle() = runBlocking {
        val repo = repo()
        assertEquals(false, repo.codeLineNumbers.first())
        repo.setCodeLineNumbers(true)
        assertEquals(true, repo.codeLineNumbers.first())
    }

    @Test fun pdfReadingConfigPersistsAndForcesOpaqueColors() = runBlocking {
        val repo = repo()
        assertEquals(PdfReadingConfig(), repo.pdfReading.first())
        repo.updatePdfReading { it.copy(mode = PdfThemeMode.CUSTOM, customBackground = 0x00112233L, paging = PdfPagingMode.HORIZONTAL) }
        val c = repo.pdfReading.first()
        assertEquals(PdfThemeMode.CUSTOM, c.mode)
        assertEquals(PdfPagingMode.HORIZONTAL, c.paging)
        assertEquals(0xFF112233L, c.customBackground)
    }
}
