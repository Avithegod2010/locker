package app.locker.vault.core

import android.content.Context

/**
 * Remembers playback position and speed per item. This is intentionally not encrypted:
 * it contains only opaque item ids and playback numbers, no titles or content.
 */
class PlaybackMemory(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences("locker_playback", Context.MODE_PRIVATE)

    fun position(itemId: String): Long = prefs.getLong("pos_$itemId", 0L)

    fun speed(itemId: String): Float = prefs.getFloat("speed_$itemId", 1f)

    /** In-player gain (0..1). This is separate from the device media volume. */
    fun volume(itemId: String): Float = PlaybackVolume.normalize(prefs.getFloat("vol_$itemId", 1f))

    fun saveVolume(itemId: String, volume: Float) {
        prefs.edit().putFloat("vol_$itemId", PlaybackVolume.normalize(volume)).apply()
    }

    fun save(itemId: String, positionMs: Long, speed: Float) {
        prefs.edit()
            .putLong("pos_$itemId", positionMs.coerceAtLeast(0L))
            .putFloat("speed_$itemId", speed.coerceIn(0.25f, 3f))
            .apply()
    }

    fun clear(itemId: String) {
        prefs.edit().remove("pos_$itemId").remove("speed_$itemId").remove("vol_$itemId").apply()
    }

    fun clearAll() {
        prefs.edit().clear().apply()
    }
}
