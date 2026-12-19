package app.locker.vault

import app.locker.vault.core.FilePreviewKinds
import app.locker.vault.core.InAppFilePreview
import app.locker.vault.data.ArchiveEntryResult
import app.locker.vault.data.ArchiveFormat
import app.locker.vault.data.ArchiveInspector
import app.locker.vault.data.ArchiveListResult
import net.lingala.zip4j.ZipFile
import net.lingala.zip4j.model.ZipParameters
import net.lingala.zip4j.model.enums.EncryptionMethod
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class FilePreviewTest {

    @Test
    fun `text and archive kinds are classified from extension and mime type`() {
        assertEquals(InAppFilePreview.TEXT, FilePreviewKinds.kindFor("text/plain", "notes.txt", "notes"))
        assertEquals(InAppFilePreview.TEXT, FilePreviewKinds.kindFor("application/octet-stream", "readme.md", "readme"))
        assertEquals(InAppFilePreview.TEXT, FilePreviewKinds.kindFor("application/json", "data.bin", "data"))
        assertEquals(InAppFilePreview.ARCHIVE, FilePreviewKinds.kindFor("application/zip", "backup.zip", "backup"))
        assertEquals(InAppFilePreview.ARCHIVE, FilePreviewKinds.kindFor("application/octet-stream", "files.RAR", "files"))
        assertEquals(InAppFilePreview.NONE, FilePreviewKinds.kindFor("application/pdf", "doc.pdf", "doc"))
        assertEquals(InAppFilePreview.NONE, FilePreviewKinds.kindFor("image/jpeg", "photo", "photo"))
    }

    @Test
    fun `text decoding strips BOM and NUL bytes`() {
        val bytes = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) +
            "hello\u0000 world".toByteArray(Charsets.UTF_8)
        assertEquals("hello world", FilePreviewKinds.decodeText(bytes))
    }

    @Test
    fun `unencrypted zip entries can be listed and previewed`() {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry("docs/hello.txt"))
            zip.write("hello zip".toByteArray(Charsets.UTF_8))
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("data.bin"))
            zip.write(byteArrayOf(1, 2, 3))
            zip.closeEntry()
        }
        val bytes = out.toByteArray()
        assertEquals(ArchiveFormat.ZIP, ArchiveInspector.formatOf(bytes, "test.zip"))
        val listed = ArchiveInspector.list(bytes, ArchiveFormat.ZIP, null)
        assertTrue(listed is ArchiveListResult.Listed)
        val entries = (listed as ArchiveListResult.Listed).entries
        assertEquals(listOf("docs/hello.txt", "data.bin"), entries.map { it.name })
        val read = ArchiveInspector.readEntry(bytes, ArchiveFormat.ZIP, null, 0, 1024)
        assertTrue(read is ArchiveEntryResult.Data)
        assertEquals("hello zip", String((read as ArchiveEntryResult.Data).bytes, Charsets.UTF_8))
    }

    @Test
    fun `password protected zip requires password and rejects wrong password`() {
        val file = File.createTempFile("locker-archive-test", ".zip")
        try {
            val zipFile = ZipFile(file, "secret123".toCharArray())
            val params = ZipParameters().apply {
                fileNameInZip = "secret/note.txt"
                isEncryptFiles = true
                encryptionMethod = EncryptionMethod.AES
            }
            zipFile.use {
                it.addStream(
                    ByteArrayInputStream("top secret".toByteArray(Charsets.UTF_8)),
                    params
                )
            }
            val bytes = file.readBytes()

            assertEquals(ArchiveListResult.PasswordRequired, ArchiveInspector.list(bytes, ArchiveFormat.ZIP, null))
            val wrong = ArchiveInspector.list(bytes, ArchiveFormat.ZIP, "wrong".toCharArray())
            assertTrue(wrong is ArchiveListResult.Failed)
            val listed = ArchiveInspector.list(bytes, ArchiveFormat.ZIP, "secret123".toCharArray())
            assertTrue(listed is ArchiveListResult.Listed)
            val info = (listed as ArchiveListResult.Listed).entries.single()
            assertTrue(info.encrypted)
            assertEquals("secret/note.txt", info.name)
            val read = ArchiveInspector.readEntry(
                bytes, ArchiveFormat.ZIP, "secret123".toCharArray(), info.index, 1024
            )
            assertTrue(read is ArchiveEntryResult.Data)
            assertEquals("top secret", String((read as ArchiveEntryResult.Data).bytes, Charsets.UTF_8))
        } finally {
            file.delete()
        }
    }

    @Test
    fun `rar magic is detected`() {
        val header = byteArrayOf(0x52, 0x61, 0x72, 0x21, 0x1A, 0x07, 0x00)
        assertEquals(ArchiveFormat.RAR, ArchiveInspector.formatOf(header, "unknown.bin"))
    }
}
