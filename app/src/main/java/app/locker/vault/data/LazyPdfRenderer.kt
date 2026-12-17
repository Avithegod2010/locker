package app.locker.vault.data

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import java.io.Closeable

/**
 * Keeps one authenticated PDF descriptor/renderer open while the viewer scrolls and renders
 * pages on demand with a small LRU bitmap cache, instead of rasterising a fixed batch eagerly.
 */
class LazyPdfRenderer(source: PdfSource) : Closeable {
    private val descriptor: ParcelFileDescriptor =
        source.open() ?: error("Could not open this PDF")
    private val renderer: PdfRenderer
    private var closed = false
    private val cache = object : LinkedHashMap<Int, Bitmap>(4, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, Bitmap>?): Boolean =
            size > MAX_CACHED_PAGES
    }

    init {
        try {
            renderer = PdfRenderer(descriptor)
        } catch (t: Throwable) {
            runCatching { descriptor.close() }
            throw t
        }
    }

    val pageCount: Int
        @Synchronized get() = if (closed) 0 else renderer.pageCount

    @Synchronized
    fun renderPage(pageIndex: Int, widthPx: Int = 1000): Bitmap? {
        if (closed) return null
        cache[pageIndex]?.let { return it }
        if (pageIndex !in 0 until renderer.pageCount) return null
        val bitmap = runCatching {
            renderer.openPage(pageIndex).use { page ->
                val width = widthPx.coerceIn(200, 3000)
                val height = (width.toFloat() / page.width * page.height).toInt()
                    .coerceAtLeast(1)
                Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { target ->
                    target.eraseColor(Color.WHITE)
                    page.render(target, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                }
            }
        }.getOrNull() ?: return null
        cache[pageIndex] = bitmap
        return bitmap
    }

    @Synchronized
    override fun close() {
        if (closed) return
        closed = true
        cache.clear()
        runCatching { renderer.close() }
        runCatching { descriptor.close() }
    }

    private companion object {
        const val MAX_CACHED_PAGES = 3
    }
}
