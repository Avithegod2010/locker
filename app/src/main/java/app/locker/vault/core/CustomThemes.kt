package app.locker.vault.core

import org.json.JSONArray
import org.json.JSONObject

/**
 * A user-created palette. Colours are stored as packed ARGB longs so they survive JSON round
 * trips, backups and process death without depending on Compose types.
 */
data class CustomTheme(
    val id: String,
    val name: String,
    val isDark: Boolean,
    val background: Long,
    val surface: Long,
    val accent: Long,
    val text: Long
)

object CustomThemes {
    const val PREFIX = "custom-"
    const val MAX_THEMES = 20
    const val MAX_NAME_LENGTH = 24

    private const val FALLBACK_LIGHT = 0xFFF6F8FBL
    private const val FALLBACK_DARK = 0xFF0B0F12L

    private fun validColor(value: Long): Boolean = value in 0xFF000000L..0xFFFFFFFFL

    private fun colorOr(value: Long, fallback: Long): Long =
        if (validColor(value)) value else fallback

    fun parse(json: String?): List<CustomTheme> = runCatching {
        val array = JSONArray(json?.takeIf { it.isNotBlank() } ?: "[]")
        buildList {
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val id = item.optString("id")
                if (!id.startsWith(PREFIX)) continue
                val dark = item.optBoolean("isDark", true)
                add(
                    CustomTheme(
                        id = id,
                        name = item.optString("name", "My theme")
                            .trim()
                            .take(MAX_NAME_LENGTH)
                            .ifBlank { "My theme" },
                        isDark = dark,
                        background = colorOr(
                            item.optLong("background", 0L),
                            if (dark) FALLBACK_DARK else FALLBACK_LIGHT
                        ),
                        surface = colorOr(
                            item.optLong("surface", 0L),
                            if (dark) 0xFF161D21L else 0xFFFFFFFFL
                        ),
                        accent = colorOr(item.optLong("accent", 0L), 0xFF6EA8FFL),
                        text = colorOr(
                            item.optLong("text", 0L),
                            if (dark) 0xFFE7EDF1L else 0xFF11181DL
                        )
                    )
                )
                if (size >= MAX_THEMES) break
            }
        }
    }.getOrDefault(emptyList())

    fun encode(themes: List<CustomTheme>): String {
        val array = JSONArray()
        themes.take(MAX_THEMES).forEach { theme ->
            array.put(
                JSONObject()
                    .put("id", theme.id)
                    .put("name", theme.name.take(MAX_NAME_LENGTH))
                    .put("isDark", theme.isDark)
                    .put("background", theme.background)
                    .put("surface", theme.surface)
                    .put("accent", theme.accent)
                    .put("text", theme.text)
            )
        }
        return array.toString()
    }

    fun find(json: String?, id: String): CustomTheme? =
        parse(json).firstOrNull { it.id == id }

    fun upsert(json: String?, theme: CustomTheme): String {
        val current = parse(json).toMutableList()
        val index = current.indexOfFirst { it.id == theme.id }
        if (index >= 0) {
            current[index] = theme
        } else if (current.size < MAX_THEMES) {
            current.add(theme)
        }
        return encode(current)
    }

    fun remove(json: String?, id: String): String =
        encode(parse(json).filterNot { it.id == id })

    fun newId(now: Long = System.currentTimeMillis()): String = "$PREFIX$now"
}
