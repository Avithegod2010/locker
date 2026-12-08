package app.locker.vault.data

import org.json.JSONArray
import java.security.MessageDigest

/**
 * Offline importer for plain notes. Files picked by the user are parsed in memory and never
 * leave the device. Parsing is deliberately conservative: malformed or empty input yields a
 * short generic message rather than any of the file's contents.
 */
object NoteImport {
    private const val MAX_TITLE_LENGTH = 120
    private const val MAX_BODY_LENGTH = 2_000_000
    private const val MAX_NOTES = 5_000

    private val ATX_HEADING = Regex("(?m)^[ \\t]{0,3}#{1,6}[ \\t]+(.*)$")

    data class Candidate(
        val title: String,
        val body: String,
        val createdAt: Long?,
        val sourceLabel: String
    )

    data class Result(
        val notes: List<Candidate>,
        val errors: List<String>
    )

    /** Parses a Markdown, plain text, or Google Keep / generic JSON note export. */
    fun parse(fileName: String, content: String): Result {
        val extension = fileName.substringAfterLast('.', "").lowercase()
        return when (extension) {
            "md", "markdown" -> parseMarkdown(fileName, content)
            "txt" -> parseText(fileName, content)
            "json" -> parseJson(fileName, content)
            else -> Result(emptyList(), listOf("Unsupported note format"))
        }
    }

    private fun parseMarkdown(fileName: String, content: String): Result {
        val heading = ATX_HEADING.find(content)
        val headingTitle = heading?.groupValues?.get(1)?.trim()
            ?.take(MAX_TITLE_LENGTH)?.takeIf { it.isNotBlank() }
        val title = headingTitle ?: firstNonEmptyLine(content.lines()) ?: baseName(fileName)
        val body = if (headingTitle != null && heading != null) {
            val afterHeading = content.substring(heading.range.last + 1)
            when {
                afterHeading.startsWith("\r\n") -> afterHeading.substring(2)
                afterHeading.startsWith("\n") || afterHeading.startsWith("\r") -> afterHeading.substring(1)
                else -> afterHeading
            }
        } else {
            content
        }
        return singleNote(title, body, null, "Markdown")
    }

    private fun parseText(fileName: String, content: String): Result {
        val title = firstNonEmptyLine(content.lines()) ?: baseName(fileName)
        return singleNote(title, content, null, "Text")
    }

    private fun singleNote(title: String, body: String, createdAt: Long?, sourceLabel: String): Result {
        if (body.isBlank()) {
            return Result(emptyList(), listOf("Skipped 1 note with empty content."))
        }
        if (body.length <= MAX_BODY_LENGTH) {
            return Result(listOf(Candidate(title, body, createdAt, sourceLabel)), emptyList())
        }
        val errors = listOf("Note body was truncated to $MAX_BODY_LENGTH characters.")
        return Result(listOf(Candidate(title, body.take(MAX_BODY_LENGTH), createdAt, sourceLabel)), errors)
    }

    private fun parseJson(fileName: String, content: String): Result {
        val array = runCatching { JSONArray(content) }.getOrElse {
            return Result(emptyList(), listOf("The JSON note file could not be read."))
        }
        val isKeep = (0 until array.length()).any { index ->
            array.optJSONObject(index)?.let { item ->
                item.has("textContent") || item.has("createdTimestampUsec") || item.has("isArchived")
            } == true
        }
        val notes = mutableListOf<Candidate>()
        var skippedEmpty = 0
        var truncated = 0
        var countCapped = false
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            if (item.optBoolean("isArchived", false) || item.optBoolean("isTrashed", false)) continue
            if (notes.size >= MAX_NOTES) {
                countCapped = true
                continue
            }

            val title: String
            val body: String
            val createdAt: Long?
            val sourceLabel: String
            if (isKeep) {
                // Keep labels are accepted but not stored: Candidate has no label field.
                title = item.optString("title").take(MAX_TITLE_LENGTH)
                body = item.optString("textContent")
                val micros = item.optLong("createdTimestampUsec", 0L)
                createdAt = if (micros > 0L) micros / 1_000L else null
                sourceLabel = "Google Keep"
            } else {
                title = item.optString("title").take(MAX_TITLE_LENGTH)
                body = listOf("body", "text", "content")
                    .firstOrNull { item.optString(it).isNotBlank() }
                    ?.let { item.optString(it) } ?: ""
                createdAt = null
                sourceLabel = "JSON"
            }
            if (body.isBlank()) {
                skippedEmpty++
                continue
            }
            val finalTitle = title.takeIf { it.isNotBlank() } ?: baseName(fileName)
            val finalBody = if (body.length > MAX_BODY_LENGTH) {
                truncated++
                body.take(MAX_BODY_LENGTH)
            } else {
                body
            }
            notes.add(Candidate(finalTitle, finalBody, createdAt, sourceLabel))
        }

        val errors = mutableListOf<String>()
        if (skippedEmpty > 0) errors.add("Skipped $skippedEmpty notes with empty content.")
        if (truncated > 0) errors.add("$truncated note bodies were truncated to $MAX_BODY_LENGTH characters.")
        if (countCapped) errors.add("Only the first $MAX_NOTES notes were imported.")
        return Result(notes, errors)
    }

    /** Stable preview identity used to detect notes already imported from another file. */
    fun importPreviewKey(title: String, body: String): String {
        val bytes = (title + "\n" + body).toByteArray(Charsets.UTF_8)
        return MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }
    }

    private fun firstNonEmptyLine(lines: List<String>): String? =
        lines.firstOrNull { it.isNotBlank() }?.trim()?.take(MAX_TITLE_LENGTH)?.takeIf { it.isNotBlank() }

    private fun baseName(fileName: String): String {
        val name = fileName.substringAfterLast('/').substringAfterLast('\\')
        return name.substringBeforeLast('.', name).takeIf { it.isNotBlank() } ?: "Imported note"
    }
}
