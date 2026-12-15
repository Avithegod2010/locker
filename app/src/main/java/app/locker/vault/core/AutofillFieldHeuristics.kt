package app.locker.vault.core

import java.util.Locale

/**
 * Classifies a view node as a username/password field. Kept pure (no Android view types) so the
 * same rules are unit-tested on the JVM, including Chrome's virtual/compatibility view
 * structure where the HTML tag and attributes are the only reliable hints.
 */
enum class AutofillFieldRole { PASSWORD, USERNAME, OTHER }

data class AutofillFieldEvidence(
    val hints: List<String> = emptyList(),
    val hintText: String = "",
    val idEntry: String = "",
    val inputType: Int = 0,
    val tagName: String = "",
    val attributes: Map<String, String> = emptyMap()
)

object AutofillFieldHeuristics {
    // Values from android.text.InputType; duplicated here to keep this helper JVM-pure.
    private const val TYPE_MASK_VARIATION = 0x00000ff0
    private const val TYPE_TEXT_VARIATION_PASSWORD = 0x00000080
    private const val TYPE_TEXT_VARIATION_VISIBLE_PASSWORD = 0x00000090
    private const val TYPE_TEXT_VARIATION_WEB_PASSWORD = 0x000000e0
    private val NAME_HINTS = listOf("password", "passwd", "passcode", "pwd")
    private val USER_HINTS = listOf("username", "user", "email", "login", "phone", "account")

    fun role(evidence: AutofillFieldEvidence): AutofillFieldRole {
        val hints = evidence.hints.map { it.lowercase(Locale.US) }
        val hint = evidence.hintText.lowercase(Locale.US)
        val id = evidence.idEntry.lowercase(Locale.US)
        val attrs = evidence.attributes.mapKeys { it.key.lowercase(Locale.US) }
            .mapValues { it.value.lowercase(Locale.US) }
        val tag = evidence.tagName.lowercase(Locale.US)
        val type = attrs["type"].orEmpty()
        val autocomplete = listOf(
            attrs["autocomplete"], attrs["x-autocompletetype"], attrs["name"],
            attrs["id"], attrs["placeholder"], attrs["aria-label"], attrs["formcontrolname"]
        ).filterNotNull().joinToString(" ")
        val htmlElement = tag in setOf("input", "textarea") || attrs.containsKey("type") ||
            attrs.containsKey("autocomplete")
        val inputVariation = evidence.inputType and TYPE_MASK_VARIATION

        val passwordLike =
            hints.any { value -> NAME_HINTS.any { value.contains(it) } } ||
                NAME_HINTS.any { hint.contains(it) || id.contains(it) } ||
                inputVariation == TYPE_TEXT_VARIATION_PASSWORD ||
                inputVariation == TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                inputVariation == TYPE_TEXT_VARIATION_WEB_PASSWORD ||
                type == "password" ||
                autocomplete.contains("password") ||
                (htmlElement && NAME_HINTS.any { it in attrs["name"].orEmpty() || it in attrs["id"].orEmpty() })

        if (passwordLike) return AutofillFieldRole.PASSWORD

        val usernameLike =
            hints.any { value -> USER_HINTS.any { value.contains(it) } } ||
                USER_HINTS.any { hint.contains(it) || id.contains(it) } ||
                type == "email" ||
                autocomplete.contains("username") ||
                autocomplete.contains("email") ||
                (attrs["inputmode"] == "email")

        return if (usernameLike) AutofillFieldRole.USERNAME else AutofillFieldRole.OTHER
    }
}
