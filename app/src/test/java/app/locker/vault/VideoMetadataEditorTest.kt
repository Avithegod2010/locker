package app.locker.vault

import app.locker.vault.core.MetadataField
import app.locker.vault.data.VideoMetadataEditor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File

class VideoMetadataEditorTest {

    private val temps = mutableListOf<File>()

    private fun temp(name: String): File =
        File.createTempFile(name, ".mp4").also { temps += it }

    private fun be32(value: Int): ByteArray = byteArrayOf(
        (value ushr 24).toByte(),
        (value ushr 16).toByte(),
        (value ushr 8).toByte(),
        value.toByte()
    )

    private fun box(type: String, payload: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(be32(8 + payload.size))
        out.write(type.toByteArray(Charsets.ISO_8859_1))
        out.write(payload)
        return out.toByteArray()
    }

    private fun fullBox(type: String, version: Int, payload: ByteArray): ByteArray {
        val header = byteArrayOf(version.toByte(), 0, 0, 0)
        return box(type, header + payload)
    }

    private fun keyEntry(name: String): ByteArray {
        val key = name.toByteArray(Charsets.UTF_8)
        return be32(8 + key.size) + be32(0) + key
    }

    private fun ilstItem(index: Int, value: String): ByteArray {
        val data = box("data", be32(1) + be32(0) + value.toByteArray(Charsets.UTF_8))
        val out = ByteArrayOutputStream()
        out.write(be32(8 + data.size))
        out.write(be32(index))
        out.write(data)
        return out.toByteArray()
    }

    private fun fixture(): ByteArray {
        val mvhd = fullBox("mvhd", 0, be32(0x11223344) + be32(0x55667788) + ByteArray(80))
        val udta = box(
            "udta",
            box("\u00A9xyz", "+11.1111+022.2222/".toByteArray()) +
                box("\u00A9too", "CameraApp 1.0".toByteArray()) +
                box("\u00A9nam", "Holiday clip".toByteArray()) +
                box("\u00A9day", "2026-12-15T10:00:00Z".toByteArray()) +
                box("loci", ByteArray(20) { 7 })
        )
        val keyNames = listOf(
            "com.apple.quicktime.make",
            "com.apple.quicktime.software",
            "com.apple.quicktime.location.ISO6709",
            "com.apple.quicktime.title",
            "com.apple.quicktime.creationdate"
        )
        val keysPayload = ByteArrayOutputStream().apply {
            write(be32(keyNames.size))
            keyNames.forEach { write(keyEntry(it)) }
        }.toByteArray()
        val keys = fullBox("keys", 0, keysPayload)
        val ilst = box(
            "ilst",
            ilstItem(1, "KeyedMake") +
                ilstItem(2, "KeyedSoftware") +
                ilstItem(3, "+33.3333-044.4444/") +
                ilstItem(4, "KeyedTitle") +
                ilstItem(5, "2026-12-15T10:00:00Z")
        )
        val meta = fullBox(
            "meta",
            0,
            fullBox("hdlr", 0, ByteArray(24)) + keys + ilst
        )
        val moov = box("moov", mvhd + udta + meta)
        val ftyp = box("ftyp", "isom".toByteArray() + be32(0) + "isom".toByteArray())
        val mdat = box("mdat", byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 10))
        return ftyp + moov + mdat
    }

    private fun run(remove: Set<MetadataField>): Pair<ByteArray, ByteArray> {
        val input = temp("input")
        val output = temp("output")
        input.writeBytes(fixture())
        assertTrue(VideoMetadataEditor.strip(input, output, remove))
        return input.readBytes() to output.readBytes()
    }

    private fun text(bytes: ByteArray): String = String(bytes, Charsets.ISO_8859_1)

    @Test
    fun `strip location removes gps boxes and keyed location`() {
        val (original, stripped) = run(setOf(MetadataField.LOCATION))
        assertEquals(original.size, stripped.size)
        val text = text(stripped)
        assertFalse(text.contains("+11.1111+022.2222/"))
        assertFalse(text.contains("+33.3333-044.4444/"))
        assertTrue(text.contains("CameraApp 1.0"))
        assertTrue(text.contains("Holiday clip"))
        assertTrue(text.contains("2026-12-15T10:00:00Z"))
        assertTrue(stripped.toList().takeLast(18).let { it == original.toList().takeLast(18) })
    }

    @Test
    fun `strip date zeroes header times and date tags`() {
        val (original, stripped) = run(setOf(MetadataField.DATE))
        assertEquals(original.size, stripped.size)
        val text = text(stripped)
        assertFalse(text.contains("2026-12-15T10:00:00Z"))
        assertTrue(text.contains("CameraApp 1.0"))
        val idx = text.indexOf("mvhd")
        assertTrue(idx > 0)
        // type at idx..idx+3, version/flags at idx+4..idx+7, times at idx+8..idx+15
        for (i in 8..15) assertEquals(0, stripped[idx + i].toInt())
    }

    @Test
    fun `strip device removes encoder and device keys`() {
        val (original, stripped) = run(setOf(MetadataField.DEVICE))
        assertEquals(original.size, stripped.size)
        val text = text(stripped)
        assertFalse(text.contains("CameraApp 1.0"))
        assertFalse(text.contains("KeyedMake"))
        assertFalse(text.contains("KeyedSoftware"))
        assertTrue(text.contains("Holiday clip"))
        assertTrue(text.contains("+11.1111+022.2222/"))
    }

    @Test
    fun `strip other removes titles and tags`() {
        val (original, stripped) = run(setOf(MetadataField.OTHER))
        assertEquals(original.size, stripped.size)
        val text = text(stripped)
        assertFalse(text.contains("Holiday clip"))
        assertFalse(text.contains("KeyedTitle"))
        assertTrue(text.contains("CameraApp 1.0"))
        assertTrue(text.contains("+11.1111+022.2222/"))
    }

    @Test
    fun `strip all removes every fixture detail`() {
        val (original, stripped) = run(
            setOf(MetadataField.LOCATION, MetadataField.DEVICE, MetadataField.DATE, MetadataField.OTHER)
        )
        assertEquals(original.size, stripped.size)
        val text = text(stripped)
        listOf(
            "+11.1111+022.2222/", "+33.3333-044.4444/", "CameraApp 1.0", "KeyedMake",
            "KeyedSoftware", "Holiday clip", "KeyedTitle", "2026-12-15T10:00:00Z"
        ).forEach { assertFalse("still contains " + it, text.contains(it)) }
        assertEquals(original.toList().takeLast(18), stripped.toList().takeLast(18))
    }

    @Test
    fun `empty selection copies the file unchanged`() {
        val (original, stripped) = run(emptySet())
        assertTrue(original.contentEquals(stripped))
    }

    @Test
    fun `invalid file returns false`() {
        val input = temp("bad")
        val output = temp("badout")
        input.writeText("not an mp4")
        assertFalse(VideoMetadataEditor.strip(input, output, setOf(MetadataField.LOCATION)))
    }

    @Test
    fun `missing file returns false`() {
        val output = temp("missingout")
        assertFalse(
            VideoMetadataEditor.strip(File("does-not-exist.mp4"), output, setOf(MetadataField.DATE))
        )
    }
}
