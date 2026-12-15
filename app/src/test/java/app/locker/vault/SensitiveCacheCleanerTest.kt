package app.locker.vault

import app.locker.vault.core.SensitiveCacheCleaner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SensitiveCacheCleanerTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun `removes only known plaintext working files`() {
        val cache = folder.root
        SensitiveCacheCleaner.WORKING_DIRS.forEach { name ->
            val dir = File(cache, name)
            assertTrue(dir.mkdirs())
            assertTrue(File(dir, "plaintext.tmp").createNewFile())
        }
        val prefixed = listOf(
            "img_1.tmp", "capture_1.jpg", "scan_raw_1.jpg", "scan_1.pdf",
            "pdf-tool-1.pdf", "redacted-1.png", "shrink_1.mp4", "trim_1.mp4",
            "audio_1.m4a", "edit_1.jpg"
        )
        prefixed.forEach { assertTrue(File(cache, it).createNewFile()) }
        val memo = File(cache, "memo_1.m4a")
        val unrelated = File(cache, "keep.txt")
        assertTrue(memo.createNewFile())
        assertTrue(unrelated.createNewFile())

        val removed = SensitiveCacheCleaner.clean(cache)

        assertTrue(removed > 0)
        SensitiveCacheCleaner.WORKING_DIRS.forEach { name ->
            val dir = File(cache, name)
            assertTrue(dir.isDirectory)
            assertFalse(File(dir, "plaintext.tmp").exists())
        }
        prefixed.forEach { assertFalse(it, File(cache, it).exists()) }
        assertTrue(memo.exists())
        assertTrue(unrelated.exists())
        // A second call re-creates and removes the empty working dirs; no plaintext returns.
        SensitiveCacheCleaner.clean(cache)
        prefixed.forEach { assertFalse(it, File(cache, it).exists()) }
        assertTrue(memo.exists())
    }
}