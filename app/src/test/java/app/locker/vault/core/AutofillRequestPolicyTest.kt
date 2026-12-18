package app.locker.vault.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AutofillRequestPolicyTest {
    private fun web(host: String = "example.test") =
        AutofillOrigin.NATIVE.descend(host, "https", webBoundary = false, webEvidence = true)

    private fun field(
        id: String,
        role: AutofillFieldRole,
        origin: AutofillOrigin,
        window: Int = 0,
        focused: Boolean = false
    ) = AutofillFieldTarget(id, role, origin, window, focused)

    @Test
    fun `locked main can authenticate but not read credentials or save`() {
        assertTrue(AutofillRequestPolicy.canAccessMain(true, false, SessionState.LOCKED, false))
        assertFalse(AutofillRequestPolicy.canAccessMain(true, false, SessionState.LOCKED, true))
        assertTrue(AutofillRequestPolicy.canAccessMain(true, false, SessionState.UNLOCKED, true))
    }

    @Test
    fun `non-main sample and unfinished onboarding are denied before or after unlock`() {
        for (requireUnlocked in listOf(true, false)) {
            assertFalse(AutofillRequestPolicy.canAccessMain(false, false, SessionState.UNLOCKED, requireUnlocked))
            assertFalse(AutofillRequestPolicy.canAccessMain(true, true, SessionState.UNLOCKED, requireUnlocked))
            assertFalse(AutofillRequestPolicy.canAccessMain(true, false, SessionState.RECOVERY, requireUnlocked))
        }
    }

    @Test
    fun `credential nodes inherit an attributed origin only within their container`() {
        val document = web()
        assertEquals(document, document.descend(null, null, webBoundary = false, webEvidence = true))
        assertEquals(AutofillOrigin.UNKNOWN, document.descend(null, null, webBoundary = true, webEvidence = true))
        assertEquals(web("second.test"), document.descend("second.test", "https", webBoundary = true, webEvidence = true))
    }

    @Test
    fun `invalid domains and insecure schemes never fall back to native`() {
        assertEquals(AutofillOrigin.UNKNOWN, web().descend("example.test/path", null, false, false))
        val blocked = web().descend(null, "http", false, true)
        assertEquals(AutofillOrigin.BLOCKED, blocked)
        assertEquals(AutofillOrigin.BLOCKED, blocked.descend("example.test", null, false, true))
        assertNull(AutofillRequestPolicy.select(listOf(field("password", AutofillFieldRole.PASSWORD, blocked))))
    }

    @Test
    fun `same origin and same window can be paired`() {
        val site = web()
        assertEquals(AutofillForm("username", "password", site), AutofillRequestPolicy.select(listOf(
            field("username", AutofillFieldRole.USERNAME, site),
            field("password", AutofillFieldRole.PASSWORD, site, focused = true)
        )))
    }

    @Test
    fun `mismatched windows and origins cannot contribute fields`() {
        val site = web()
        assertEquals(AutofillForm(null, "password", site), AutofillRequestPolicy.select(listOf(
            field("username-other-site", AutofillFieldRole.USERNAME, web("second.test")),
            field("username-other-window", AutofillFieldRole.USERNAME, site, window = 1),
            field("password", AutofillFieldRole.PASSWORD, site, focused = true)
        )))
    }

    @Test
    fun `an unattributed focused credential cannot borrow a sibling origin`() {
        assertNull(AutofillRequestPolicy.select(listOf(
            field("username", AutofillFieldRole.USERNAME, web()),
            field("password", AutofillFieldRole.PASSWORD, AutofillOrigin.UNKNOWN, focused = true)
        )))
    }

    @Test
    fun `ambiguous requests are not filled and empty request is a no-op`() {
        assertNull(AutofillRequestPolicy.select(emptyList<AutofillFieldTarget<String>>()))
        assertNull(AutofillRequestPolicy.select(listOf(
            field("password-first", AutofillFieldRole.PASSWORD, web()),
            field("password-second", AutofillFieldRole.PASSWORD, web())
        )))
    }
}
