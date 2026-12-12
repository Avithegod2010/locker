package app.locker.vault

import app.locker.vault.data.PdfSource
import app.locker.vault.data.PdfTools
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

/**
 * A source that cannot hand out a descriptor is what a locked vault, a deleted item or a
 * corrupt chunk looks like to the PDF tools. They must report "nothing" rather than throw.
 */
class PdfSourceTest {

    private val unavailable = PdfSource { null }
    private val locked = PdfSource { throw IllegalStateException("Vault is locked") }

    @Test
    fun `unavailable source reports no pages`() {
        assertEquals(0, PdfTools.pageCount(unavailable))
        assertEquals(0, PdfTools.pageCount(locked))
    }

    @Test
    fun `unavailable source cannot render a page`() {
        assertNull(PdfTools.renderPage(unavailable, 0))
        assertNull(PdfTools.renderPage(locked, 0))
    }

    @Test
    fun `unavailable source cannot build a document`() {
        val output = File.createTempFile("pdf-source", ".pdf")
        try {
            assertFalse(runBlocking { PdfTools.compress(unavailable, output) })
            assertFalse(runBlocking { PdfTools.compress(locked, output) })
            assertFalse(runBlocking { PdfTools.merge(emptyList(), output) })
        } finally {
            output.delete()
        }
    }
}
