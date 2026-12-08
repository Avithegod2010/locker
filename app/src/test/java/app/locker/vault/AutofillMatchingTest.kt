package app.locker.vault

import app.locker.vault.core.AutofillMatching
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AutofillMatchingTest {

    @Test
    fun `exact host matches package name`() {
        assertTrue(AutofillMatching.matches("example.com", "example.com"))
        assertTrue(AutofillMatching.matches("https://example.com/login", "example.com"))
        assertTrue(AutofillMatching.matches("mail.example.com", "mail.example.com"))
    }

    @Test
    fun `reverse dns host matches package name`() {
        assertEquals("com.example.mail", AutofillMatching.reverseDnsPackage("mail.example.com"))
        assertEquals("com.example", AutofillMatching.reverseDnsPackage("example.com"))
        assertTrue(AutofillMatching.matches("https://mail.example.com/inbox", "com.example.mail"))
        assertTrue(AutofillMatching.matches("example.com", "com.example"))
    }

    @Test
    fun `tail matching is rejected`() {
        assertEquals("com.example.evilcom", AutofillMatching.reverseDnsPackage("evilcom.example.com"))
        assertFalse(AutofillMatching.matches("https://evilcom.example.com/login", "com.evil"))
        assertFalse(AutofillMatching.matches("https://evilcom.example.com", "evil"))
    }

    @Test
    fun `suffix trick is rejected`() {
        val host = "example.com.evil.test"
        assertEquals("test.evil.com.example", AutofillMatching.reverseDnsPackage(host))
        assertFalse(AutofillMatching.matches("https://$host/login", "com.example"))
        assertFalse(AutofillMatching.matches(host, "example.com"))
    }

    @Test
    fun `parent domain does not earn subdomain trust`() {
        assertFalse(AutofillMatching.matches("https://example.com/login", "sub.example.com"))
        assertFalse(AutofillMatching.matches("https://sub.example.com/login", "com.example"))
        assertEquals("com.example", AutofillMatching.reverseDnsPackage("example.com"))
    }

    @Test
    fun `single label local and private hosts are rejected`() {
        val local = listOf(
            "localhost",
            "example",
            "127.0.0.1",
            "10.0.0.5",
            "192.168.1.20",
            "169.254.3.4",
            "172.20.0.4",
            "0.0.0.0",
            "::1"
        )
        local.forEach { host ->
            assertTrue(host, AutofillMatching.isPrivateOrLocal(host))
            assertFalse(host, AutofillMatching.matches("https://$host/login", "com.example"))
        }
        assertFalse(AutofillMatching.isPrivateOrLocal("example.com"))
        assertFalse(AutofillMatching.isPrivateOrLocal("8.8.8.8"))
        assertTrue(AutofillMatching.isPrivateOrLocal("device.localhost"))
        assertTrue(AutofillMatching.isPrivateOrLocal("::ffff:127.0.0.1"))
    }

    @Test
    fun `userinfo and whitespace are rejected`() {
        assertNull(AutofillMatching.normalizeHost("https://user:pass@example.com"))
        assertNull(AutofillMatching.normalizeHost("https://com.evil@example.com/login"))
        assertNull(AutofillMatching.normalizeHost("exa mple.com"))
        assertNull(AutofillMatching.normalizeHost("example.com\n"))
        assertNull(AutofillMatching.normalizeHost(" example.com"))
        assertFalse(AutofillMatching.matches("https://user@example.com", "example.com"))
        assertFalse(AutofillMatching.matches("exa mple.com", "example.com"))
    }

    @Test
    fun `case port and path are normalized`() {
        assertEquals("example.com", AutofillMatching.normalizeHost("HTTPS://WWW.Example.COM:8443/a/b?x=1#f"))
        assertEquals("example.com", AutofillMatching.normalizeHost("http://Example.com"))
        assertEquals("mail.example.com", AutofillMatching.normalizeHost("WWW.Mail.Example.COM:443/inbox"))
        assertTrue(AutofillMatching.matches("HTTP://WWW.Mail.Example.COM:443/inbox?q=1", "com.example.mail"))
        assertTrue(AutofillMatching.matches("WWW.Example.COM:8443/path", "example.com"))
        assertTrue(AutofillMatching.matches("example.com", "COM.EXAMPLE"))
    }

    @Test
    fun `empty and invalid input never matches`() {
        assertNull(AutofillMatching.normalizeHost(""))
        assertNull(AutofillMatching.normalizeHost("http://"))
        assertNull(AutofillMatching.normalizeHost("ftp://example.com"))
        assertNull(AutofillMatching.normalizeHost("example.com:99x"))
        assertFalse(AutofillMatching.matches(null, "example.com"))
        assertFalse(AutofillMatching.matches("", "example.com"))
        assertFalse(AutofillMatching.matches("example.com", ""))
        assertFalse(AutofillMatching.matches("example.com", "com..evil"))
        assertFalse(AutofillMatching.matches("example.com", "com.evil "))
        assertFalse(AutofillMatching.matches("example.com", "9com.evil"))
    }

    @Test
    fun `malformed labels and numeric tlds are rejected`() {
        assertNull(AutofillMatching.normalizeHost("example..com"))
        assertNull(AutofillMatching.normalizeHost(".example.com"))
        assertNull(AutofillMatching.normalizeHost("example.com."))
        assertNull(AutofillMatching.normalizeHost("example.123"))
        assertNull(AutofillMatching.normalizeHost("exa_mple.com"))
        assertNull(AutofillMatching.normalizeHost("-example.com"))
        assertNull(AutofillMatching.normalizeHost("example-.com"))
        assertNull(AutofillMatching.normalizeHost("example.c"))
        assertNull(AutofillMatching.normalizeHost("example.abcdefghijklmnopqrstuvwxy"))
    }

    @Test
    fun `reverse dns rejects single label and numeric tld`() {
        assertNull(AutofillMatching.reverseDnsPackage("localhost"))
        assertNull(AutofillMatching.reverseDnsPackage("example.123"))
        assertNull(AutofillMatching.reverseDnsPackage("https://user@example.com"))
        assertEquals(
            "com.example.mail",
            AutofillMatching.reverseDnsPackage("https://WWW.Mail.Example.com/inbox")
        )
    }

    @Test
    fun `browser domain matching allows the same site only`() {
        assertTrue(AutofillMatching.matchesDomain("example.com", "example.com"))
        assertTrue(AutofillMatching.matchesDomain("https://example.com/login", "login.example.com"))
        assertTrue(AutofillMatching.matchesDomain("login.example.com", "example.com"))
        assertFalse(AutofillMatching.matchesDomain("example.com", "example.com.evil.test"))
        assertFalse(AutofillMatching.matchesDomain("example.com", "unrelated.test"))
        // Shared hosting tenants are separate sites.
        assertFalse(AutofillMatching.matchesDomain("alice.github.io", "bob.github.io"))
        assertTrue(AutofillMatching.matchesDomain("alice.github.io", "alice.github.io"))
        // Multi-part country suffixes still compare the registrable domain.
        assertTrue(AutofillMatching.matchesDomain("example.co.uk", "login.example.co.uk"))
        assertFalse(AutofillMatching.matchesDomain("example.co.uk", "other.co.uk"))
    }

    @Test
    fun `android package convention allows one suffix label`() {
        assertTrue(AutofillMatching.matches("instagram.com", "com.instagram.android"))
        assertTrue(AutofillMatching.matches("example.com", "com.example"))
        assertTrue(AutofillMatching.matches("mail.example.com", "com.example.mail"))
        assertFalse(AutofillMatching.matches("example.com", "com.example.evil.other"))
        assertFalse(AutofillMatching.matches("example.com", "com.other.app"))
    }

    @Test
    fun `unrelated app gets no match`() {
        val website = "https://vault.example.com/login"
        assertEquals("vault.example.com", AutofillMatching.normalizeHost(website))
        assertFalse(AutofillMatching.matches(website, "org.random.browser"))
        assertFalse(AutofillMatching.matches(website, "com.random.app"))
        assertFalse(AutofillMatching.matches(website, "com.example"))
    }
}
