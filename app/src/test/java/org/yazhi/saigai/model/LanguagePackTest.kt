package org.yazhi.saigai.model

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Tests the shipped language packs (app/src/main/res/raw/packs.json) and the parser.
 *
 * Two things matter here: every pack has a valid BCP-47 code and a speaker id, and
 * the honesty flag is real — only a pack that a competent reader has actually checked
 * may claim `reviewed = true`.
 */
class LanguagePackTest {

    @Test
    fun `shipped packs parse with unique ids`() {
        val packs = LanguagePacks.parse(shippedPacks())

        val ids = packs.map { it.id }
        assertEquals("pack ids must be unique", ids.size, ids.toSet().size)
        assertEquals("six original packs plus bn/mr/gu/pa/od = 11 packs", 11, packs.size)
        assertEquals(
            "English is first, then the other ten packs",
            listOf("en", "ta", "hi", "kn", "te", "ml", "bn", "mr", "gu", "pa", "od"),
            ids,
        )
    }

    @Test
    fun `every pack has a BCP-47 code matching its id`() {
        LanguagePacks.parse(shippedPacks()).forEach { pack ->
            assertTrue("'${pack.id}' code '${pack.code}' is not BCP-47", Regex("^[a-z]{2}-[A-Z]{2}$").matches(pack.code))
            assertTrue("'${pack.id}' code must start with its id", pack.code.startsWith("${pack.id}-"))
        }
    }

    @Test
    fun `every pack names a distinct speaker`() {
        val speakers = LanguagePacks.parse(shippedPacks()).map { it.speaker }

        assertEquals("speaker ids must be unique per pack", speakers.size, speakers.toSet().size)
        speakers.forEach { assertTrue("blank speaker id", it.isNotBlank()) }
    }

    @Test
    fun `unchecked translations are not claimed as reviewed`() {
        val byId = LanguagePacks.parse(shippedPacks()).associateBy { it.id }

        // English was written by the author; the rest have never been read by a native
        // speaker. If this test starts failing, someone marked a translation reviewed
        // without the review happening.
        assertTrue(byId.getValue("en").reviewed)
        // Tamil wording was reviewed by a native speaker on 2026-12-28.
        assertTrue(byId.getValue("ta").reviewed)
        assertFalse(byId.getValue("hi").reviewed)
        assertFalse(byId.getValue("kn").reviewed)
        assertFalse(byId.getValue("te").reviewed)
        assertFalse(byId.getValue("ml").reviewed)
        assertFalse(byId.getValue("bn").reviewed)
        assertFalse(byId.getValue("mr").reviewed)
        assertFalse(byId.getValue("gu").reviewed)
        assertFalse(byId.getValue("pa").reviewed)
        assertFalse(byId.getValue("od").reviewed)
    }

    @Test
    fun `byId falls back to the first pack instead of throwing`() {
        val packs = LanguagePacks.parse(shippedPacks())

        assertEquals("ta", LanguagePacks.byId(packs, "ta").id)
        assertEquals("en", LanguagePacks.byId(packs, "nope").id)
        assertEquals("en", LanguagePacks.byId(packs, null).id)
    }

    @Test
    fun `version mismatch is rejected`() {
        try {
            LanguagePacks.parse("""{"version": 99, "packs": []}""")
            fail("expected a version mismatch to throw")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message.orEmpty().contains("99"))
        }
    }

    private fun shippedPacks(): String {
        val file = File("src/main/res/raw/packs.json")
        assertTrue("packs.json not found at ${file.absolutePath}", file.isFile)
        return file.readText()
    }
}
