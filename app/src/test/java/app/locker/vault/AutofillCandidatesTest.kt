package app.locker.vault

import app.locker.vault.core.AutofillCandidate
import app.locker.vault.core.AutofillCandidates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AutofillCandidatesTest {
    private fun login(
        website: String = "https://example.com/login",
        password: String = "secret",
        deleted: Boolean = false,
        archived: Boolean = false,
        biometric: Boolean = false,
        hidden: Boolean = false
    ) = AutofillCandidate(
        id = website,
        title = "Example",
        username = "user@example.com",
        password = password,
        website = website,
        deleted = deleted,
        archived = archived,
        biometricProtected = biometric,
        collectionHidden = hidden
    )

    @Test
    fun `restricted items are never offered`() {
        val candidates = listOf(
            login(deleted = true),
            login(archived = true),
            login(biometric = true),
            login(hidden = true),
            login(password = "")
        )
        assertTrue(AutofillCandidates.eligible(candidates, "com.example", "").isEmpty())
    }

    @Test
    fun `native package identity must match exactly`() {
        val candidates = listOf(login())
        assertEquals(1, AutofillCandidates.eligible(candidates, "com.example", "").size)
        assertEquals(1, AutofillCandidates.eligible(candidates, "example.com", "").size)
        // One conventional suffix label is allowed: com.example.evil is under example.com.
        assertEquals(1, AutofillCandidates.eligible(candidates, "com.example.evil", "").size)
        assertTrue(AutofillCandidates.eligible(candidates, "com.evil", "").isEmpty())
        assertTrue(AutofillCandidates.eligible(candidates, "org.random.browser", "").isEmpty())
    }

    @Test
    fun `browser package is never treated as site identity`() {
        val candidates = listOf(login())
        // Chrome's package name resembles nothing in the saved website, and a browser that
        // only reports its package cannot receive the credential based on domain resemblance.
        assertTrue(AutofillCandidates.eligible(candidates, "com.android.chrome", "").isEmpty())
        // When a real origin is supplied, the browser package is irrelevant.
        assertEquals(1, AutofillCandidates.eligible(candidates, "com.android.chrome", "https://login.example.com").size)
        assertTrue(AutofillCandidates.eligible(candidates, "com.android.chrome", "https://example.com.evil.test").isEmpty())
    }

    @Test
    fun `private and local sites get no dataset`() {
        val candidates = listOf(login("http://192.168.1.1/admin"))
        assertTrue(AutofillCandidates.eligible(candidates, "", "").isEmpty())
        assertTrue(AutofillCandidates.eligible(candidates, "192.168.1.1", "").isEmpty())
        assertTrue(AutofillCandidates.eligible(candidates, "", "http://localhost/login").isEmpty())
    }

    @Test
    fun `a single restricted item does not hide an eligible one`() {
        val candidates = listOf(login(biometric = true), login("https://other.test/login"))
        val result = AutofillCandidates.eligible(candidates, "", "https://other.test/login")
        assertEquals(1, result.size)
        assertEquals("https://other.test/login", result.first().id)
    }

    @Test
    fun `approved association is signing-bound and host exact`() {
        val candidates = listOf(login("https://payments.example.net/login"))
        assertTrue(
            AutofillCandidates.eligible(candidates, "org.unrelated.app", "").isEmpty()
        )
        assertEquals(
            1,
            AutofillCandidates.eligible(
                candidates, "org.unrelated.app", "",
                approvedWebsites = listOf("https://payments.example.net/")
            ).size
        )
        assertTrue(
            AutofillCandidates.eligible(
                candidates, "org.unrelated.app", "",
                approvedWebsites = listOf("https://other.example.net/")
            ).isEmpty()
        )
    }

    @Test
    fun `association round trip keeps package website and certificate`() {
        val encoded = app.locker.vault.core.AutofillAssociations.encode(
            listOf(
                app.locker.vault.core.ApprovedAutofillAssociation(
                    "org.unrelated.app", "https://payments.example.net/login", "abc123"
                )
            )
        )
        val parsed = app.locker.vault.core.AutofillAssociations.parse(encoded)
        assertEquals(1, parsed.size)
        assertEquals("org.unrelated.app", parsed.first().packageName)
        assertEquals("abc123", parsed.first().signingSha256)
        assertTrue(
            app.locker.vault.core.AutofillAssociations.parse(
                """[{"packageName":"a.b","website":"localhost","signingSha256":"x"}]"""
            ).isEmpty()
        )
    }
}