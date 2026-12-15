package app.locker.vault.data

import app.locker.vault.core.MetadataField
import java.io.File
import java.io.RandomAccessFile

/**
 * Lossless MP4/MOV metadata editor.
 *
 * The input is copied byte-for-byte to the output, then selected metadata boxes inside `moov`
 * are neutralised in place: their type becomes `free`, their payload is overwritten with
 * zeros, and movie/track creation and modification times are zeroed. Box sizes never change,
 * so chunk offsets, fragmented movies and playback remain valid, and the removed details are
 * overwritten rather than only hidden.
 */
object VideoMetadataEditor {
    private const val MAX_MOOV_BYTES = 64L * 1024 * 1024

    fun strip(input: File, output: File, remove: Set<MetadataField>): Boolean {
        if (!input.isFile) return false
        if (remove.isEmpty()) {
            return runCatching {
                input.copyTo(output, overwrite = true)
                true
            }.getOrDefault(false)
        }
        return try {
            input.copyTo(output, overwrite = true)
            val moov = findTopLevelBox(output, "moov")
            if (moov == null) {
                output.delete()
                return false
            }
            if (moov.size > MAX_MOOV_BYTES) {
                output.delete()
                return false
            }
            val bytes = ByteArray(moov.size.toInt())
            RandomAccessFile(output, "r").use { raf ->
                raf.seek(moov.offset)
                raf.readFully(bytes)
            }
            val parsed = MoovEditor(bytes, moov.headerSize, remove)
            if (!parsed.scan()) {
                output.delete()
                return false
            }
            if (parsed.strips.isEmpty() && parsed.zeros.isEmpty()) return true
            RandomAccessFile(output, "rw").use { raf ->
                val base = moov.offset
                val blank = ByteArray(64 * 1024)
                parsed.strips.forEach { edit ->
                    raf.seek(base + edit.payloadStart)
                    var remaining = edit.payloadEnd - edit.payloadStart
                    while (remaining > 0) {
                        val chunk = minOf(remaining, blank.size)
                        raf.write(blank, 0, chunk)
                        remaining -= chunk
                    }
                    raf.seek(base + edit.typeOffset)
                    raf.write(FREE)
                }
                parsed.zeros.forEach { range ->
                    raf.seek(base + range.first)
                    raf.write(ByteArray(range.last - range.first + 1))
                }
            }
            true
        } catch (_: Throwable) {
            runCatching { output.delete() }
            false
        }
    }

    private val FREE = "free".toByteArray(Charsets.ISO_8859_1)

    private data class TopBox(val offset: Long, val size: Long, val headerSize: Int)
    private data class StripEdit(val typeOffset: Int, val payloadStart: Int, val payloadEnd: Int)

    private fun findTopLevelBox(file: File, wanted: String): TopBox? {
        RandomAccessFile(file, "r").use { raf ->
            val length = raf.length()
            var pos = 0L
            while (pos + 8 <= length) {
                raf.seek(pos)
                val size32 = raf.readInt().toLong() and 0xFFFFFFFFL
                val type = readType(raf)
                val header: Int
                val size: Long
                when (size32) {
                    0L -> {
                        size = length - pos
                        header = 8
                    }
                    1L -> {
                        if (pos + 16 > length) return null
                        size = raf.readLong()
                        header = 16
                    }
                    else -> {
                        size = size32
                        header = 8
                    }
                }
                if (size < header || pos + size > length) return null
                if (type == wanted) return TopBox(pos, size, header)
                pos += size
            }
        }
        return null
    }

    private fun readType(raf: RandomAccessFile): String {
        val raw = ByteArray(4)
        raf.readFully(raw)
        return String(raw, Charsets.ISO_8859_1)
    }

    private class MoovEditor(
        private val bytes: ByteArray,
        private val start: Int,
        private val remove: Set<MetadataField>
    ) {
        val strips = ArrayList<StripEdit>()
        val zeros = ArrayList<IntRange>()
        private var keys: List<String> = emptyList()

        fun scan(): Boolean = walk(start, bytes.size, "moov")

        private fun walk(begin: Int, end: Int, parent: String): Boolean {
            var pos = begin
            var seen = 0
            while (pos + 8 <= end) {
                val size32 = u32(pos).toLong()
                val type = typeAt(pos + 4)
                val header: Int
                val size: Long
                when (size32) {
                    1L -> {
                        if (pos + 16 > end) return false
                        size = readU64(pos + 8)
                        header = 16
                    }
                    0L -> {
                        size = (end - pos).toLong()
                        header = 8
                    }
                    else -> {
                        size = size32
                        header = 8
                    }
                }
                if (size < header || size > (end - pos).toLong()) return false
                val boxEnd = pos + size.toInt()
                val payload = pos + header
                when (type) {
                    "moov", "trak", "udta", "mdia" -> {
                        if (!walk(payload, boxEnd, type)) return false
                    }
                    "meta" -> {
                        val childStart = metaChildrenStart(payload, boxEnd)
                        if (!readMetaKeys(childStart, boxEnd)) return false
                        if (!walk(childStart, boxEnd, "meta")) return false
                    }
                    "ilst" -> handleIlst(payload, boxEnd)
                    "mvhd", "tkhd", "mdhd" -> {
                        if (MetadataField.DATE in remove) zeroTimes(payload, boxEnd)
                    }
                    else -> {
                        if (parent == "udta" || parent == "meta") {
                            val field = classify(type)
                            if (field != null && field in remove) addStrip(pos, header, boxEnd)
                        }
                    }
                }
                pos = boxEnd
                seen++
                if (seen > 200_000) return false
            }
            return pos == end
        }

        private fun metaChildrenStart(payload: Int, end: Int): Int {
            if (looksLikeChild(payload + 4, end)) return payload + 4
            if (looksLikeChild(payload, end)) return payload
            return payload + 4
        }

        private fun looksLikeChild(pos: Int, end: Int): Boolean {
            if (pos + 8 > end) return false
            val size = u32(pos).toLong()
            if (size < 8 || size > (end - pos).toLong()) return false
            val type = typeAt(pos + 4)
            return type == "hdlr" || type == "keys" || type == "ilst" || type == "free"
        }

        private fun readMetaKeys(begin: Int, end: Int): Boolean {
            keys = emptyList()
            var pos = begin
            while (pos + 8 <= end) {
                val size = u32(pos).toLong()
                if (size < 8 || size > (end - pos).toLong()) return false
                val type = typeAt(pos + 4)
                val boxEnd = pos + size.toInt()
                if (type == "keys") {
                    if (pos + 16 > boxEnd) return false
                    val count = u32(pos + 12)
                    var q = pos + 16
                    val list = ArrayList<String>()
                    var i = 0
                    while (i < count) {
                        if (q + 8 > boxEnd) return false
                        val entrySize = u32(q)
                        if (entrySize < 8 || entrySize > boxEnd - q) return false
                        val keyBytes = ByteArray(entrySize - 8)
                        System.arraycopy(bytes, q + 8, keyBytes, 0, keyBytes.size)
                        list += String(keyBytes, Charsets.UTF_8)
                        q += entrySize
                        i++
                    }
                    keys = list
                }
                pos = boxEnd
            }
            return true
        }

        private fun handleIlst(begin: Int, end: Int) {
            var pos = begin
            while (pos + 8 <= end) {
                val size = u32(pos).toLong()
                if (size < 8 || size > (end - pos).toLong()) return
                val boxEnd = pos + size.toInt()
                val type = typeAt(pos + 4)
                val keyName = if (type[0] == '\u0000') {
                    val index = ((type[0].code and 0xFF) shl 24) or
                        ((type[1].code and 0xFF) shl 16) or
                        ((type[2].code and 0xFF) shl 8) or
                        (type[3].code and 0xFF)
                    keys.getOrNull(index - 1)
                } else {
                    type
                }
                if (keyName != null) {
                    val field = classify(keyName)
                    if (field != null && field in remove) addStrip(pos, 8, boxEnd)
                }
                pos = boxEnd
            }
        }

        private fun zeroTimes(payload: Int, boxEnd: Int) {
            if (payload >= boxEnd) return
            val version = bytes[payload].toInt() and 0xFF
            val start = payload + 4
            val length = if (version == 1) 16 else 8
            if (start + length <= boxEnd) zeros += start..(start + length - 1)
        }

        private fun addStrip(boxPos: Int, header: Int, boxEnd: Int) {
            if (boxEnd - boxPos < header) return
            strips += StripEdit(
                typeOffset = boxPos + 4,
                payloadStart = boxPos + header,
                payloadEnd = boxEnd
            )
        }

        private fun u32(pos: Int): Int =
            ((bytes[pos].toInt() and 0xFF) shl 24) or
                ((bytes[pos + 1].toInt() and 0xFF) shl 16) or
                ((bytes[pos + 2].toInt() and 0xFF) shl 8) or
                (bytes[pos + 3].toInt() and 0xFF)

        private fun readU64(pos: Int): Long =
            ((u32(pos).toLong() and 0xFFFFFFFFL) shl 32) or (u32(pos + 4).toLong() and 0xFFFFFFFFL)

        private fun typeAt(pos: Int): String =
            String(bytes, pos, 4, Charsets.ISO_8859_1)
    }

    private fun classify(name: String): MetadataField? {
        val key = name.trim().lowercase()
        when (key) {
            "\u00a9xyz", "loci", "\u00a9loc" -> return MetadataField.LOCATION
            "\u00a9day", "\u00a9dat" -> return MetadataField.DATE
            "\u00a9too", "\u00a9enc", "\u00a9mak", "\u00a9mod", "\u00a9swr", "\u00a9hst",
            "\u00a9man" -> return MetadataField.DEVICE
            "\u00a9nam", "\u00a9art", "\u00a9alb", "\u00a9cmt", "\u00a9gen", "gnre",
            "\u00a9wrt", "\u00a9grp", "\u00a9lyr", "aart", "trkn", "disk", "desc", "ldes",
            "tvsh", "covr", "\u00a9cpy", "\u00a9url", "\u00a9src", "xmp_", "xmp" ->
                return MetadataField.OTHER
        }
        if (key.contains("location") || key.contains("gps")) return MetadataField.LOCATION
        if (key.contains("creationdate") || key.contains("creation_date") ||
            key.contains("date")
        ) return MetadataField.DATE
        if (key.contains("make") || key.contains("model") || key.contains("software") ||
            key.contains("encoder") || key.contains("firmware") ||
            key.contains("android.version") || key.contains("manufacturer")
        ) return MetadataField.DEVICE
        if (key.contains("title") || key.contains("artist") || key.contains("album") ||
            key.contains("comment") || key.contains("description") ||
            key.contains("author") || key.contains("copyright") ||
            key.contains("genre") || key.contains("lyrics")
        ) return MetadataField.OTHER
        return null
    }
}
