package app.locker.vault

import app.locker.vault.data.PdfViewerBounds
import org.junit.Assert.assertEquals
import org.junit.Test

class PdfViewerBoundsTest {
    @Test fun normalAndExtremePagesAreBounded() {
        assertEquals(PdfViewerBounds.Size(1200, 1800), PdfViewerBounds.bitmapSize(600, 900))
        assertEquals(PdfViewerBounds.Size(1, 1800), PdfViewerBounds.bitmapSize(1, Int.MAX_VALUE))
        assertEquals(PdfViewerBounds.Size(1200, 1), PdfViewerBounds.bitmapSize(Int.MAX_VALUE, 1))
    }
    @Test(expected = IllegalArgumentException::class)
    fun invalidDimensionRejected() { PdfViewerBounds.bitmapSize(0, 1) }
}
