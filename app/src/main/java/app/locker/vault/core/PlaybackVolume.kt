package app.locker.vault.core

/** Small pure helpers for the audio player's in-player volume control. */
object PlaybackVolume {
    fun normalize(value: Float): Float = if (value.isNaN()) 0f else value.coerceIn(0f, 1f)

    /** Returns the new volume when the mute/restore button is tapped. */
    fun toggle(volume: Float, lastAudible: Float): Float {
        val current = normalize(volume)
        if (current > 0f) return 0f
        return normalize(lastAudible).takeIf { it > 0f } ?: 1f
    }

    /** Remembers the last non-zero level so unmuting restores it. */
    fun audibleLevel(volume: Float, lastAudible: Float): Float {
        val current = normalize(volume)
        if (current > 0f) return current
        return normalize(lastAudible).takeIf { it > 0f } ?: 1f
    }

    fun percent(volume: Float): Int = (normalize(volume) * 100f + 0.5f).toInt().coerceIn(0, 100)
}
