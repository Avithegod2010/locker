package app.locker.vault.core

import java.io.ByteArrayOutputStream
import java.util.Locale

/** A contact parsed from a vCard file, ready to store as a trusted contact. */
data class ImportedContact(
    val name: String,
    val relationship: String,
    val contact: String,
    val notes: String
)

/**
 * Minimal, dependency-free vCard reader for importing a contact file (.vcf). It understands
 * vCard 2.1/3.0/4.0 property lines, folded lines and quoted-printable values, and ignores
 * anything it does not recognise instead of failing the whole file.
 */
object ContactImport {
    const val MAX_CONTACTS = 500
    const val MAX_TEXT_CHARS = 2_000_000
    const val MAX_FILE_BYTES = 4 * 1024 * 1024

    /** Only vCard files are imported; other formats are rejected with a clear message. */
    fun isSupportedFileName(fileName: String): Boolean {
        val extension = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return extension == "vcf" || extension == "vcard"
    }

    /** Stable identity for duplicate detection against contacts already in the vault. */
    fun previewKey(contact: ImportedContact): String =
        (contact.name.trim() + "|" + contact.contact.trim()).lowercase(Locale.ROOT)

    fun previewKey(name: String, contact: String): String =
        (name.trim() + "|" + contact.trim()).lowercase(Locale.ROOT)

    fun parse(text: String): List<ImportedContact> {
        if (text.isBlank()) return emptyList()
        val source = if (text.length > MAX_TEXT_CHARS) text.substring(0, MAX_TEXT_CHARS) else text
        val lines = unfold(source)
        val out = ArrayList<ImportedContact>()
        var card: Card? = null
        for (line in lines) {
            if (line.isBlank()) continue
            val upper = line.trim().uppercase(Locale.ROOT)
            if (upper == "BEGIN:VCARD") {
                card = Card()
                continue
            }
            if (upper == "END:VCARD") {
                card?.let { current -> current.toContact()?.let { out += it } }
                card = null
                if (out.size >= MAX_CONTACTS) break
                continue
            }
            card?.accept(line)
        }
        card?.let { current ->
            if (out.size < MAX_CONTACTS) current.toContact()?.let { out += it }
        }
        val seen = HashSet<String>()
        return out.filter { contact ->
            seen.add((contact.name + '\u0000' + contact.contact).lowercase(Locale.ROOT))
        }.take(MAX_CONTACTS)
    }

    /** Joins RFC 2426 folded lines (continuation lines start with a space or tab). */
    private fun unfold(text: String): List<String> {
        val result = ArrayList<String>()
        val current = StringBuilder()
        var started = false
        for (raw in text.split('\n')) {
            val line = raw.trimEnd('\r')
            if (started && (line.startsWith(" ") || line.startsWith("\t"))) {
                current.append(line.substring(1))
            } else {
                if (started) result += current.toString()
                current.setLength(0)
                current.append(line)
                started = true
            }
        }
        if (started) result += current.toString()
        return result
    }

    private class Card {
        var fullName = ""
        var family = ""
        var given = ""
        var org = ""
        var title = ""
        val phones = ArrayList<String>()
        val emails = ArrayList<String>()
        val urls = ArrayList<String>()
        val notes = ArrayList<String>()
        val addresses = ArrayList<String>()

        fun accept(line: String) {
            val colon = line.indexOf(':')
            if (colon <= 0) return
            val left = line.substring(0, colon)
            val rawValue = line.substring(colon + 1)
            val parts = left.split(';')
            val prop = parts.first().substringAfterLast('.').uppercase(Locale.ROOT)
            val params = parts.drop(1)
            val value = decode(rawValue, params).trim()
            if (value.isEmpty()) return
            when (prop) {
                "FN" -> fullName = value
                "N" -> {
                    val fields = value.split(';')
                    if (fields.size >= 2) {
                        family = fields[0].trim()
                        given = fields[1].trim()
                    }
                }
                "ORG" -> org = value.split(';')
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .joinToString(" ")
                "TITLE" -> title = value
                "TEL" -> phones += value
                "EMAIL" -> emails += value
                "URL" -> urls += value
                "NOTE" -> notes += value
                "ADR" -> {
                    val joined = value.split(';')
                        .map { it.trim() }
                        .filter { it.isNotEmpty() }
                        .joinToString(", ")
                    if (joined.isNotEmpty()) addresses += joined
                }
            }
        }

        fun toContact(): ImportedContact? {
            val name = fullName.ifBlank {
                listOf(given, family).filter { it.isNotBlank() }.joinToString(" ")
            }.replace(Regex("\\s+"), " ").trim()
            val contact = (phones + emails + urls)
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinct()
                .joinToString("\n")
            if (name.isBlank() && contact.isBlank()) return null
            val relationship = listOf(org, title)
                .filter { it.isNotBlank() }
                .distinct()
                .joinToString(" / ")
            val noteParts = ArrayList<String>()
            notes.forEach { if (it.isNotBlank()) noteParts += it }
            addresses.forEach { if (it.isNotBlank()) noteParts += "Address: $it" }
            return ImportedContact(
                name = name.ifBlank { "Contact" },
                relationship = relationship,
                contact = contact,
                notes = noteParts.joinToString("\n").trim()
            )
        }
    }

    private fun decode(value: String, params: List<String>): String {
        val quotedPrintable = params.any { it.contains("QUOTED-PRINTABLE", ignoreCase = true) }
        val withoutSoftBreaks = value.replace("=\r\n", "").replace("=\n", "")
        val decoded = if (quotedPrintable) decodeQuotedPrintable(withoutSoftBreaks) else withoutSoftBreaks
        return unescape(decoded)
    }

    private fun decodeQuotedPrintable(value: String): String {
        val bytes = ByteArrayOutputStream()
        var i = 0
        while (i < value.length) {
            val c = value[i]
            if (c == '=' && i + 2 < value.length) {
                val hi = value[i + 1].digitToIntOrNull(16)
                val lo = value[i + 2].digitToIntOrNull(16)
                if (hi != null && lo != null) {
                    bytes.write((hi shl 4) or lo)
                    i += 3
                    continue
                }
            }
            bytes.write(c.toString().toByteArray(Charsets.UTF_8))
            i++
        }
        return bytes.toByteArray().toString(Charsets.UTF_8)
    }

    private fun unescape(value: String): String = buildString(value.length) {
        var i = 0
        while (i < value.length) {
            val c = value[i]
            if (c == '\\' && i + 1 < value.length) {
                when (val next = value[i + 1]) {
                    'n', 'N' -> append('\n')
                    ',', ';', '\\' -> append(next)
                    else -> {
                        append(c)
                        append(next)
                    }
                }
                i += 2
            } else {
                append(c)
                i++
            }
        }
    }
}
