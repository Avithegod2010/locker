package app.locker.vault

import app.locker.vault.core.ContactImport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ContactImportTest {

    @Test
    fun `parses a basic vcard`() {
        val result = ContactImport.parse(
            """
            BEGIN:VCARD
            VERSION:3.0
            FN:Asha Rao
            N:Rao;Asha;;;
            ORG:Example Clinic
            TITLE:Nurse
            TEL;TYPE=CELL:+91 90000 00001
            EMAIL:asha@example.com
            NOTE:Emergency contact
            END:VCARD
            """.trimIndent()
        )
        assertEquals(1, result.size)
        val c = result[0]
        assertEquals("Asha Rao", c.name)
        assertEquals("Example Clinic / Nurse", c.relationship)
        assertEquals("+91 90000 00001\nasha@example.com", c.contact)
        assertEquals("Emergency contact", c.notes)
    }

    @Test
    fun `parses multiple cards and skips empty ones`() {
        val result = ContactImport.parse(
            """
            BEGIN:VCARD
            FN:First
            TEL:111
            END:VCARD
            BEGIN:VCARD
            END:VCARD
            BEGIN:VCARD
            FN:Second
            EMAIL:second@example.com
            END:VCARD
            """.trimIndent()
        )
        assertEquals(listOf("First", "Second"), result.map { it.name })
        assertEquals("111", result[0].contact)
        assertEquals("second@example.com", result[1].contact)
    }

    @Test
    fun `joins folded lines`() {
        val result = ContactImport.parse(
            "BEGIN:VCARD\nFN:Long\n Name Here\nTEL:123\nEND:VCARD"
        )
        assertEquals(1, result.size)
        assertEquals("LongName Here", result[0].name)
    }

    @Test
    fun `falls back to structured name and unescapes values`() {
        val result = ContactImport.parse(
            """
            BEGIN:VCARD
            N:Patel;Ravi;;;
            TEL:555
            NOTE:Line one\nLine two\, with comma
            END:VCARD
            """.trimIndent()
        )
        assertEquals(1, result.size)
        assertEquals("Ravi Patel", result[0].name)
        assertTrue(result[0].notes.contains("Line two, with comma"))
        assertTrue(result[0].notes.contains("\n"))
    }

    @Test
    fun `decodes quoted printable values`() {
        val result = ContactImport.parse(
            "BEGIN:VCARD\nFN;CHARSET=UTF-8;ENCODING=QUOTED-PRINTABLE:=E2=9C=93 Test\nTEL:42\nEND:VCARD"
        )
        assertEquals(1, result.size)
        assertEquals("\u2713 Test", result[0].name)
    }

    @Test
    fun `deduplicates identical contacts`() {
        val card = "BEGIN:VCARD\nFN:Same\nTEL:1\nEND:VCARD\n"
        assertEquals(1, ContactImport.parse(card + card).size)
    }

    @Test
    fun `ignores non vcard text`() {
        assertTrue(ContactImport.parse("hello world\nnot a contact").isEmpty())
        assertTrue(ContactImport.parse("").isEmpty())
    }

    @Test
    fun `only vcf and vcard file names are accepted`() {
        assertTrue(ContactImport.isSupportedFileName("contacts.vcf"))
        assertTrue(ContactImport.isSupportedFileName("EXPORT.VCARD"))
        assertTrue(!ContactImport.isSupportedFileName("contacts.csv"))
        assertTrue(!ContactImport.isSupportedFileName("contacts.vcf.txt"))
        assertTrue(!ContactImport.isSupportedFileName("vcf"))
    }

    @Test
    fun `preview key normalises name and contact for duplicates`() {
        val a = app.locker.vault.core.ImportedContact(" Asha Rao ", "", " +91 90000 ", "")
        val b = app.locker.vault.core.ImportedContact("asha rao", "", "+91 90000", "")
        assertEquals(ContactImport.previewKey(a), ContactImport.previewKey(b))
        assertTrue(ContactImport.previewKey(a) != ContactImport.previewKey("Asha Rao", "other"))
    }
}
