package app.locker.vault

import app.locker.vault.core.CrashLogRedactor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CrashLogRedactorTest {
    @Test
    fun newCrashExcludesMessagesAndUnexpectedFrames() {
        val crash = IllegalStateException("synthetic-vault-secret /storage/private/file")
        crash.stackTrace = arrayOf(
            StackTraceElement("app.locker.vault.Example", "restore", "private.kt", 27),
            StackTraceElement("untrusted.frame.Synthetic", "call", "file", 4)
        )

        val rendered = CrashLogRedactor.render(crash, "2026-12-18 12:34:56")

        assertTrue(rendered.contains("Type: java.lang.IllegalStateException"))
        assertTrue(rendered.contains("app.locker.vault.Example.restore line 27"))
        assertFalse(rendered.contains("synthetic-vault-secret"))
        assertFalse(rendered.contains("private.kt"))
        assertFalse(rendered.contains("untrusted.frame"))
        assertEquals(rendered, CrashLogRedactor.redact(rendered))
    }

    @Test
    fun legacyReportsLoseExceptionMessagesThreadNamesAndSourceFiles() {
        val legacy = """
            === 2026-12-18 12:34:56 · test model · thread secret-thread ===
            java.io.IOException: synthetic-vault-secret
                at app.locker.vault.Example.restore(VeryPrivate.kt:27)
                at untrusted.frame.Synthetic.call(Private.kt:8)
            Caused by: java.lang.Exception: /storage/private/file
        """.trimIndent()

        assertEquals(
            "=== 2026-12-18 12:34:56 ===\n    at app.locker.vault.Example.restore line 27\n\n",
            CrashLogRedactor.redact(legacy)
        )
    }

    @Test
    fun arbitraryLegacyTextWithoutRecognizedMetadataIsDiscarded() {
        assertEquals("", CrashLogRedactor.redact("name@example.org\nsynthetic backup password"))
    }
}
