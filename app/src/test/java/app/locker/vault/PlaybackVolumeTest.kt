package app.locker.vault

import app.locker.vault.core.PlaybackVolume
import org.junit.Assert.assertEquals
import org.junit.Test

class PlaybackVolumeTest {
    @Test
    fun `volume is clamped to a safe range`() {
        assertEquals(0f, PlaybackVolume.normalize(-1f), 0f)
        assertEquals(1f, PlaybackVolume.normalize(2f), 0f)
        assertEquals(0.4f, PlaybackVolume.normalize(0.4f), 0f)
        assertEquals(0f, PlaybackVolume.normalize(Float.NaN), 0f)
    }

    @Test
    fun `mute and unmute restore the last audible level`() {
        assertEquals(0f, PlaybackVolume.toggle(0.7f, 0.7f), 0f)
        assertEquals(0.7f, PlaybackVolume.toggle(0f, 0.7f), 0f)
        // No remembered level falls back to full volume, never louder than 1.
        assertEquals(1f, PlaybackVolume.toggle(0f, 0f), 0f)
        assertEquals(0.8f, PlaybackVolume.audibleLevel(0f, 0.8f), 0f)
        assertEquals(0.5f, PlaybackVolume.audibleLevel(0.5f, 0.8f), 0f)
    }

    @Test
    fun `percentage rounds predictably`() {
        assertEquals(0, PlaybackVolume.percent(0f))
        assertEquals(50, PlaybackVolume.percent(0.5f))
        assertEquals(100, PlaybackVolume.percent(1f))
        assertEquals(75, PlaybackVolume.percent(0.75f))
    }
}
