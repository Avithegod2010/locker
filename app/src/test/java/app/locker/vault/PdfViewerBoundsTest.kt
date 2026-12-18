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
    @Test fun zoomEnlargesTallPagesAfterApplyingBaseCap() {
        val rendered = PdfViewerBounds.bitmapSize(600, 6000)
        val ratio = rendered.width.toFloat() / rendered.height
        assertEquals(240f, PdfViewerBounds.displayWidth(400f, ratio, 1f), 0.001f)
        assertEquals(360f, PdfViewerBounds.displayWidth(400f, ratio, 1.5f), 0.001f)
        assertEquals(720f, PdfViewerBounds.displayWidth(400f, ratio, 3f), 0.001f)
        assertEquals(1200f, PdfViewerBounds.displayWidth(400f, 2f / 3, 3f), 0.001f)
    }

    @Test(expected = IllegalArgumentException::class)
    fun invalidDimensionRejected() { PdfViewerBounds.bitmapSize(0, 1) }
}
