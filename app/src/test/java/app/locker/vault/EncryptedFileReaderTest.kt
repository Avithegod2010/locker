package app.locker.vault

import app.locker.vault.core.Crypto
import app.locker.vault.data.EncryptedFileFormat
import app.locker.vault.data.EncryptedFileReader
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.util.Random

class EncryptedFileReaderTest {

    private val key = ByteArray(32) { (it * 7 + 3).toByte() }
    private val itemId = "11111111-2222-3333-4444-555555555555"
    private val temps = mutableListOf<File>()

    @After
    fun cleanup() {
        temps.forEach { it.delete() }
    }

    private fun temp(name: String): File =
        File.createTempFile(name, ".bin").also { temps += it }

    /** Mirrors the on-disk layout written by EncryptedFileStore. */
    private fun writeEncrypted(
        file: File,
        plaintext: ByteArray,
        kind: Int = EncryptedFileFormat.KIND_FILE
    ) {
        val prefix = Crypto.randomBytes(EncryptedFileFormat.PREFIX_BYTES)
        FileOutputStream(file).use { output ->
            output.write(EncryptedFileFormat.MAGIC)
            output.write(EncryptedFileFormat.VERSION)
            output.write(prefix)
            var offset = 0
            var index = 0
            while (offset < plaintext.size) {
                val length = minOf(EncryptedFileFormat.CHUNK_SIZE, plaintext.size - offset)
                val slice = plaintext.copyOfRange(offset, offset + length)
                val cipher = Crypto.encryptStreamChunk(
                    key,
                    EncryptedFileFormat.nonce(prefix, index),
                    slice,
                    length,
                    EncryptedFileFormat.aad(itemId, index, kind)
                )
                output.write(ByteBuffer.allocate(4).putInt(cipher.size).array())
                output.write(cipher)
                offset += length
                index++
            }
        }
    }

    private fun sample(size: Int, seed: Long = 42L): ByteArray {
        val data = ByteArray(size)
        Random(seed).nextBytes(data)
        return data
    }

    @Test
    fun `small file round trips`() {
        val data = sample(1_000)
        val file = temp("small")
        writeEncrypted(file, data)

        EncryptedFileReader.open(file, key.copyOf(), itemId, EncryptedFileFormat.KIND_FILE, data.size.toLong())
            .use { reader ->
                assertEquals(data.size.toLong(), reader.size)
                assertEquals(1, reader.chunkCount)
                assertArrayEquals(data, reader.readFully(0, data.size))
            }
    }

    @Test
    fun `empty file opens and reads nothing`() {
        val file = temp("empty")
        writeEncrypted(file, ByteArray(0))

        EncryptedFileReader.open(file, key.copyOf(), itemId, EncryptedFileFormat.KIND_FILE, 0L)
            .use { reader ->
                assertEquals(0L, reader.size)
                assertEquals(0, reader.read(0, ByteArray(16), 0, 16))
            }
    }

    @Test
    fun `random access across chunk boundaries matches the plaintext`() {
        val data = sample(EncryptedFileFormat.CHUNK_SIZE * 3 + 1_234)
        val file = temp("multi")
        writeEncrypted(file, data)

        EncryptedFileReader.open(file, key.copyOf(), itemId, EncryptedFileFormat.KIND_FILE, data.size.toLong())
            .use { reader ->
                assertEquals(4, reader.chunkCount)
                val random = Random(7)
                repeat(200) {
                    val offset = random.nextInt(data.size)
                    val length = minOf(random.nextInt(20_000), data.size - offset)
                    val actual = reader.readFully(offset.toLong(), length)
                    assertArrayEquals(
                        "offset=$offset length=$length",
                        data.copyOfRange(offset, offset + length),
                        actual
                    )
                }
            }
    }

    @Test
    fun `reads that start before the last byte return the remaining tail`() {
        val data = sample(EncryptedFileFormat.CHUNK_SIZE + 25)
        val file = temp("tail")
        writeEncrypted(file, data)

        EncryptedFileReader.open(file, key.copyOf(), itemId, EncryptedFileFormat.KIND_FILE, data.size.toLong())
            .use { reader ->
                val start = data.size - 10L
                val buffer = ByteArray(64)
                val read = reader.read(start, buffer, 0, buffer.size)
                assertEquals(10, read)
                assertArrayEquals(data.copyOfRange(data.size - 10, data.size), buffer.copyOf(10))
            }
    }

    @Test
    fun `corrupted chunk fails authentication`() {
        val data = sample(EncryptedFileFormat.CHUNK_SIZE * 2)
        val file = temp("corrupt")
        writeEncrypted(file, data)

        val bytes = file.readBytes()
        // Flip one byte inside the first chunk's ciphertext (after the 13-byte header and
        // the 4-byte length prefix).
        bytes[EncryptedFileFormat.HEADER_BYTES + 4 + 10] =
            (bytes[EncryptedFileFormat.HEADER_BYTES + 4 + 10].toInt() xor 0x40).toByte()
        file.writeBytes(bytes)

        EncryptedFileReader.open(file, key.copyOf(), itemId, EncryptedFileFormat.KIND_FILE, data.size.toLong())
            .use { reader ->
                assertThrows(IOException::class.java) {
                    reader.readFully(0, 1_000)
                }
            }
    }

    @Test
    fun `truncated file is rejected when opened`() {
        val data = sample(EncryptedFileFormat.CHUNK_SIZE * 2)
        val file = temp("truncated")
        writeEncrypted(file, data)
        file.writeBytes(file.readBytes().copyOf(file.length().toInt() - 20))

        assertThrows(IOException::class.java) {
            EncryptedFileReader.open(
                file,
                key.copyOf(),
                itemId,
                EncryptedFileFormat.KIND_FILE,
                data.size.toLong()
            )
        }
    }

    @Test
    fun `size mismatch against the vault record is rejected`() {
        val data = sample(5_000)
        val file = temp("mismatch")
        writeEncrypted(file, data)

        assertThrows(IOException::class.java) {
            EncryptedFileReader.open(
                file,
                key.copyOf(),
                itemId,
                EncryptedFileFormat.KIND_FILE,
                data.size.toLong() + 1
            )
        }
    }

    @Test
    fun `reordered chunks fail authentication`() {
        val data = sample(EncryptedFileFormat.CHUNK_SIZE * 2)
        val file = temp("reordered")
        writeEncrypted(file, data)

        // Swap the two chunk payloads but keep the length prefixes in place.
        val bytes = file.readBytes()
        val firstLength = ByteBuffer.wrap(
            bytes.copyOfRange(EncryptedFileFormat.HEADER_BYTES, EncryptedFileFormat.HEADER_BYTES + 4)
        ).int
        val firstStart = EncryptedFileFormat.HEADER_BYTES + 4
        val secondStart = firstStart + firstLength + 4
        val secondLength = ByteBuffer.wrap(bytes.copyOfRange(secondStart - 4, secondStart)).int
        val first = bytes.copyOfRange(firstStart, firstStart + firstLength)
        val second = bytes.copyOfRange(secondStart, secondStart + secondLength)
        second.copyInto(bytes, firstStart)
        first.copyInto(bytes, secondStart)
        file.writeBytes(bytes)

        EncryptedFileReader.open(file, key.copyOf(), itemId, EncryptedFileFormat.KIND_FILE, data.size.toLong())
            .use { reader ->
                assertThrows(IOException::class.java) { reader.readFully(0, 100) }
            }
    }

    @Test
    fun `wrong key cannot decrypt a chunk`() {
        val data = sample(4_096)
        val file = temp("wrongkey")
        writeEncrypted(file, data)

        EncryptedFileReader.open(
            file,
            ByteArray(32) { 0x5A },
            itemId,
            EncryptedFileFormat.KIND_FILE,
            data.size.toLong()
        ).use { reader ->
            assertThrows(IOException::class.java) { reader.readFully(0, 32) }
        }
    }

    @Test
    fun `closing revokes further reads`() {
        val data = sample(1_000)
        val file = temp("closed")
        writeEncrypted(file, data)

        val reader = EncryptedFileReader.open(
            file,
            key.copyOf(),
            itemId,
            EncryptedFileFormat.KIND_FILE,
            data.size.toLong()
        )
        reader.close()
        assertTrue(reader.isClosed())
        assertThrows(IOException::class.java) { reader.readFully(0, 10) }
    }

    @Test
    fun `invalid offsets are safe`() {
        val data = sample(1_000)
        val file = temp("offset")
        writeEncrypted(file, data)

        EncryptedFileReader.open(file, key.copyOf(), itemId, EncryptedFileFormat.KIND_FILE, data.size.toLong())
            .use { reader ->
                assertEquals(0, reader.read(data.size.toLong(), ByteArray(8), 0, 8))
                assertThrows(IOException::class.java) {
                    reader.read(-1L, ByteArray(8), 0, 8)
                }
            }
    }
}
