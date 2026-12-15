package app.locker.vault

import app.locker.vault.core.AutofillFieldEvidence
import app.locker.vault.core.AutofillFieldHeuristics
import app.locker.vault.core.AutofillFieldRole
import org.junit.Assert.assertEquals
import org.junit.Test

class AutofillFieldHeuristicsTest {

    @Test
    fun `chrome html password input is detected without legacy hints`() {
        val role = AutofillFieldHeuristics.role(
            AutofillFieldEvidence(
                tagName = "input",
                attributes = mapOf("type" to "password", "name" to "pass")
            )
        )
        assertEquals(AutofillFieldRole.PASSWORD, role)
    }

    @Test
    fun `chrome autocomplete attributes classify username and password`() {
        val username = AutofillFieldHeuristics.role(
            AutofillFieldEvidence(
                tagName = "input",
                attributes = mapOf("type" to "text", "autocomplete" to "username")
            )
        )
        val password = AutofillFieldHeuristics.role(
            AutofillFieldEvidence(
                tagName = "input",
                attributes = mapOf("type" to "text", "autocomplete" to "current-password")
            )
        )
        assertEquals(AutofillFieldRole.USERNAME, username)
        assertEquals(AutofillFieldRole.PASSWORD, password)
    }

    @Test
    fun `email input is a username field and unrelated input is ignored`() {
        val email = AutofillFieldHeuristics.role(
            AutofillFieldEvidence(
                tagName = "input",
                attributes = mapOf("type" to "email", "name" to "login")
            )
        )
        val search = AutofillFieldHeuristics.role(
            AutofillFieldEvidence(
                tagName = "input",
                attributes = mapOf("type" to "search", "name" to "q")
            )
        )
        assertEquals(AutofillFieldRole.USERNAME, email)
        assertEquals(AutofillFieldRole.OTHER, search)
    }

    @Test
    fun `native android hints and input variations still work`() {
        assertEquals(
            AutofillFieldRole.PASSWORD,
            AutofillFieldHeuristics.role(
                AutofillFieldEvidence(hints = listOf("password"), inputType = 0x81)
            )
        )
        assertEquals(
            AutofillFieldRole.USERNAME,
            AutofillFieldHeuristics.role(
                AutofillFieldEvidence(hints = listOf("username"), idEntry = "login_user")
            )
        )
        assertEquals(
            AutofillFieldRole.USERNAME,
            AutofillFieldHeuristics.role(
                AutofillFieldEvidence(hintText = "Email address")
            )
        )
        // Input type alone (no hints, id or hint text) still identifies a password field.
        assertEquals(
            AutofillFieldRole.PASSWORD,
            AutofillFieldHeuristics.role(
                AutofillFieldEvidence(inputType = 0x81)
            )
        )
    }

    @Test
    fun `chrome inputmode email and username name are detected`() {
        assertEquals(
            AutofillFieldRole.USERNAME,
            AutofillFieldHeuristics.role(
                AutofillFieldEvidence(
                    tagName = "input",
                    attributes = mapOf("inputmode" to "email")
                )
            )
        )
        assertEquals(
            AutofillFieldRole.USERNAME,
            AutofillFieldHeuristics.role(
                AutofillFieldEvidence(
                    tagName = "input",
                    attributes = mapOf("name" to "username")
                )
            )
        )
    }

    @Test
    fun `password wording wins over username wording`() {
        assertEquals(
            AutofillFieldRole.PASSWORD,
            AutofillFieldHeuristics.role(
                AutofillFieldEvidence(hintText = "Email or password")
            )
        )
    }
}
