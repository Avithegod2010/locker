package app.locker.vault

import app.locker.vault.core.CustomTheme
import app.locker.vault.core.CustomThemes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CustomThemesTest {
    private fun theme(id: String, name: String = "Mine", dark: Boolean = true) = CustomTheme(
        id = id,
        name = name,
        isDark = dark,
        background = 0xFF101214L,
        surface = 0xFF1B1E22L,
        accent = 0xFFD7E36AL,
        text = 0xFFF1F4F7L
    )

    @Test
    fun roundTripKeepsEveryRole() {
        val original = listOf(theme("custom-1"), theme("custom-2", "Paper", false))
        val encoded = CustomThemes.encode(original)
        val decoded = CustomThemes.parse(encoded)
        assertEquals(original, decoded)
    }

    @Test
    fun ignoresForeignAndMalformedEntries() {
        val json = """
            [
              {"id":"midnight","name":"Not custom"},
              {"id":"custom-7","name":"Kept","isDark":false,
               "background":4294967295,"surface":4286611584,
               "accent":4294950000,"text":4278190080},
              {"id":"custom-8","name":"Bad colours","background":"oops"}
            ]
        """.trimIndent()
        val parsed = CustomThemes.parse(json)
        assertEquals(2, parsed.size)
        assertEquals("custom-7", parsed.first().id)
        assertTrue(parsed.first().background > 0)
        // Malformed colours fall back to safe defaults instead of dropping the theme.
        assertTrue(parsed[1].background > 0)
    }

    @Test
    fun upsertReplacesAndAppends() {
        val first = CustomThemes.upsert("[]", theme("custom-10", "Mine"))
        val updated = CustomThemes.upsert(first, theme("custom-10", "Renamed"))
        val appended = CustomThemes.upsert(updated, theme("custom-11", "Second"))
        val parsed = CustomThemes.parse(appended)
        assertEquals(2, parsed.size)
        assertEquals("Renamed", parsed.first().name)
    }

    @Test
    fun removeDeletesOnlyTheTarget() {
        val json = CustomThemes.encode(listOf(theme("custom-1"), theme("custom-2")))
        val remaining = CustomThemes.parse(CustomThemes.remove(json, "custom-1"))
        assertEquals(1, remaining.size)
        assertEquals("custom-2", remaining.first().id)
        assertNull(CustomThemes.find(json, "custom-missing"))
    }

    @Test
    fun nameIsBoundedAndBlankFallsBack() {
        val longName = CustomThemes.parse(
            CustomThemes.encode(listOf(theme("custom-1", "x".repeat(60))))
        )
        assertEquals(CustomThemes.MAX_NAME_LENGTH, longName.first().name.length)

        val blank = CustomThemes.parse(
            CustomThemes.encode(listOf(theme("custom-2", "   ")))
        )
        assertEquals("My theme", blank.first().name)
    }
}
