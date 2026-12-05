package app.locker.vault

import app.locker.vault.core.WhatsNew
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WhatsNewTest {
    @Test
    fun freshInstallShowsNothing() {
        assertTrue(WhatsNew.forUpgrade(0, 14).isEmpty())
    }

    @Test
    fun sameVersionShowsNothing() {
        assertTrue(WhatsNew.forUpgrade(14, 14).isEmpty())
    }

    @Test
    fun downgradeShowsNothing() {
        assertTrue(WhatsNew.forUpgrade(15, 14).isEmpty())
    }

    @Test
    fun upgradeFromPreviousReleaseShowsCurrentNotes() {
        val notes = WhatsNew.forUpgrade(13, 14)
        assertEquals(1, notes.size)
        assertEquals("1.12.0", notes.first().versionName)
        assertTrue(notes.first().highlights.isNotEmpty())
        assertTrue(notes.first().fixes.isNotEmpty())
    }

    @Test
    fun unknownVersionStillProducesAReadableFallback() {
        val notes = WhatsNew.forUpgrade(13, 99)
        assertEquals(1, notes.size)
        assertTrue(notes.first().intro.isNotBlank())
    }

    @Test
    fun notesNeverContainPasswordsOrCodes() {
        WhatsNew.all().forEach { release ->
            val text = (listOf(release.intro) + release.highlights + release.improvements +
                release.fixes + release.security).joinToString(" ")
            assertTrue(text.length < 2000)
            assertTrue(!text.contains("Qwerty1234567"))
        }
    }
}
