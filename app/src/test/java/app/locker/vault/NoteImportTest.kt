package app.locker.vault

import app.locker.vault.data.NoteImport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NoteImportTest {
    @Test
    fun markdownHeadingBecomesTitleAndIsRemovedFromBody() {
        val result = NoteImport.parse("shopping.md", "# Shopping list\nMilk\nEggs\n")

        assertEquals(1, result.notes.size)
        val note = result.notes.single()
        assertEquals("Shopping list", note.title)
        assertEquals("Milk\nEggs\n", note.body)
        assertNull(note.createdAt)
        assertEquals("Markdown", note.sourceLabel)
        assertTrue(result.errors.isEmpty())
    }

    @Test
    fun markdownWithoutHeadingUsesFirstNonEmptyLineAsTitle() {
        val result = NoteImport.parse("ideas.markdown", "\n  First line  \nSecond line\n")

        val note = result.notes.single()
        assertEquals("First line", note.title)
        assertEquals("\n  First line  \nSecond line\n", note.body)
        assertEquals("Markdown", note.sourceLabel)
    }

    @Test
    fun textFileUsesFirstLineAsTitleAndKeepsFullBody() {
        val result = NoteImport.parse("meeting.txt", "Meeting notes\nBring the budget\n")

        val note = result.notes.single()
        assertEquals("Meeting notes", note.title)
        assertEquals("Meeting notes\nBring the budget\n", note.body)
        assertEquals("Text", note.sourceLabel)
    }

    @Test
    fun fileNameFallbackIsUsedWhenJsonEntryHasNoTitle() {
        val result = NoteImport.parse("notes/weekly.json", """[{"body":"Only the body was exported"}]""")

        val note = result.notes.single()
        assertEquals("weekly", note.title)
        assertEquals("Only the body was exported", note.body)
        assertEquals("JSON", note.sourceLabel)
    }

    @Test
    fun googleKeepJsonImportsTitleTextTimestampAndLabels() {
        val json = """
            [
              {
                "title": "Groceries",
                "textContent": "Milk and eggs",
                "createdTimestampUsec": 1700000000123456,
                "labels": [{"name": "home"}, {"name": "food"}],
                "isArchived": false,
                "isTrashed": false
              }
            ]
        """.trimIndent()
        val result = NoteImport.parse("Takeout/Keep/notes.json", json)

        val note = result.notes.single()
        assertEquals("Groceries", note.title)
        assertEquals("Milk and eggs", note.body)
        assertEquals(1_700_000_000_123L, note.createdAt)
        assertEquals("Google Keep", note.sourceLabel)
        assertTrue(result.errors.isEmpty())
    }

    @Test
    fun googleKeepJsonSkipsArchivedAndTrashedEntries() {
        val json = """
            [
              {"title": "Active", "textContent": "Keep me"},
              {"title": "Old", "textContent": "Archived", "isArchived": true},
              {"title": "Gone", "textContent": "Trashed", "isTrashed": true}
            ]
        """.trimIndent()
        val result = NoteImport.parse("notes.json", json)

        assertEquals(1, result.notes.size)
        assertEquals("Active", result.notes.single().title)
        assertEquals("Google Keep", result.notes.single().sourceLabel)
    }

    @Test
    fun genericJsonImportsBodyAliases() {
        val json = """
            [
              {"title": "A", "body": "first"},
              {"title": "B", "text": "second"},
              {"title": "C", "content": "third"}
            ]
        """.trimIndent()
        val result = NoteImport.parse("notes.json", json)

        assertEquals(listOf("A", "B", "C"), result.notes.map { it.title })
        assertEquals(listOf("first", "second", "third"), result.notes.map { it.body })
        assertTrue(result.notes.all { it.sourceLabel == "JSON" && it.createdAt == null })
        assertTrue(result.errors.isEmpty())
    }

    @Test
    fun unsupportedExtensionReturnsGenericError() {
        val result = NoteImport.parse("notes.pdf", "Some content")

        assertTrue(result.notes.isEmpty())
        assertEquals(listOf("Unsupported note format"), result.errors)
    }

    @Test
    fun blankInputsAreRejectedWithoutEchoingContent() {
        val markdown = NoteImport.parse("empty.md", "   \n\t\n")
        val text = NoteImport.parse("empty.txt", "\n  \n")
        val json = NoteImport.parse("empty.json", """[{"title": "No body", "textContent": "  "}]""")

        assertTrue(markdown.notes.isEmpty())
        assertTrue(text.notes.isEmpty())
        assertTrue(json.notes.isEmpty())
        assertEquals(1, markdown.errors.size)
        assertEquals(1, text.errors.size)
        assertEquals(1, json.errors.size)
        assertTrue(markdown.errors.none { it.contains("empty.md") })
    }

    @Test
    fun malformedJsonReturnsGenericError() {
        val result = NoteImport.parse("broken.json", "{\"title\": \"not an array\"")

        assertTrue(result.notes.isEmpty())
        assertEquals(listOf("The JSON note file could not be read."), result.errors)
    }

    @Test
    fun oversizedBodyIsCappedAndReported() {
        val result = NoteImport.parse("large.md", "x".repeat(2_000_100))

        assertEquals(2_000_000, result.notes.single().body.length)
        assertEquals(1, result.errors.size)
        assertFalse(result.errors.single().contains("x"))
    }

    @Test
    fun noteCountIsCapped() {
        val json = buildString {
            append('[')
            repeat(5_005) { index ->
                if (index > 0) append(',')
                append("{\"title\":\"Note $index\",\"body\":\"Text $index\"}")
            }
            append(']')
        }
        val result = NoteImport.parse("many.json", json)

        assertEquals(5_000, result.notes.size)
        assertEquals(1, result.errors.size)
        assertTrue(result.errors.single().contains("5000"))
    }

    @Test
    fun importPreviewKeyIsStableAndContentSensitive() {
        val key = NoteImport.importPreviewKey("Title", "Body")

        assertEquals(key, NoteImport.importPreviewKey("Title", "Body"))
        assertNotEquals(key, NoteImport.importPreviewKey("Title", "Other body"))
        assertNotEquals(key, NoteImport.importPreviewKey("Other title", "Body"))
        assertEquals(64, key.length)
        assertTrue(key.all { it in '0'..'9' || it in 'a'..'f' })
    }
}
