package app.locker.vault.data

internal object PdfViewerBounds {
    data class Size(val width: Int, val height: Int)

    /** Cap the unzoomed layout; viewing zoom never changes bitmap allocation. */
    fun displayWidth(viewportWidth: Float, aspectRatio: Float, zoom: Float): Float =
        minOf(viewportWidth, 2400f * aspectRatio) * zoom

    fun bitmapSize(width: Int, height: Int): Size {
        require(width > 0 && height > 0)
        val scale = minOf(1200.0 / width, 1800.0 / height)
        return Size((width * scale).toInt().coerceIn(1, 1200),
            (height * scale).toInt().coerceIn(1, 1800))
    }
}
