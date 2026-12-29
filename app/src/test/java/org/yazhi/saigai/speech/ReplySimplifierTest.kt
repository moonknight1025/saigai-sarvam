package org.yazhi.saigai.speech

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The number guard is the only thing standing between a staff member's "1 tablet
 * twice a day" and a rewritten "2 tablets daily". These tests assert the cases
 * that matter, not that the function exists.
 */
class ReplySimplifierTest {

    @Test
    fun `rewrite without numbers is allowed`() {
        assertTrue(
            ReplySimplifier.preservesNumbers(
                "மருந்து எடுத்துக்கொள்ளுங்கள்",
                "மருந்தை எடுத்துக் கொள்ளுங்கள்",
            ),
        )
    }

    @Test
    fun `identical numbers are allowed`() {
        assertTrue(
            ReplySimplifier.preservesNumbers(
                "Take 500 mg twice a day for 3 days",
                "Take 500 mg two times a day for 3 days",
            ),
        )
    }

    @Test
    fun `changing a number is rejected`() {
        assertFalse(
            ReplySimplifier.preservesNumbers(
                "Take 500 mg twice a day",
                "Take 250 mg twice a day",
            ),
        )
    }

    @Test
    fun `dropping a number is rejected`() {
        assertFalse(
            ReplySimplifier.preservesNumbers(
                "Take 500 mg twice a day for 3 days",
                "Take 500 mg twice a day",
            ),
        )
    }

    @Test
    fun `inventing a number is rejected`() {
        assertFalse(
            ReplySimplifier.preservesNumbers(
                "Take the tablet after food",
                "Take 2 tablets after food",
            ),
        )
    }

    @Test
    fun `decimal amounts are compared exactly`() {
        assertTrue(ReplySimplifier.preservesNumbers("Pay 1500.50 rupees", "Pay 1500.50 rupees"))
        assertFalse(ReplySimplifier.preservesNumbers("Pay 1500.50 rupees", "Pay 1500.5 rupees"))
    }

    @Test
    fun `tokens are extracted in order`() {
        assertTrue(ReplySimplifier.numericTokens("a 1 b 22 c 3.5") == listOf("1", "22", "3.5"))
    }

    @Test
    fun `prompt names the language and forbids changing numbers`() {
        val prompt = ReplySimplifier.systemPrompt("Tamil")
        assertTrue(prompt.contains("Tamil"))
        assertTrue(prompt.contains("number", ignoreCase = true))
    }

    @Test
    fun `normalise collapses the model's stray newlines`() {
        // Observed live: the rewrite came back as two lines with a trailing newline.
        assertEquals(
            "பரிசோதனை முடிந்தது. 500 மில்லிகிராம் மருந்து எடுத்துக் கொள்ளுங்கள்.",
            ReplySimplifier.normalise("பரிசோதனை முடிந்தது. \n500 மில்லிகிராம் மருந்து எடுத்துக் கொள்ளுங்கள்.\n"),
        )
    }


    @Test
    fun `translated sentence is kept when blank-free and numbers intact`() {
        assertEquals(
            "உணவுக்குப் பிறகு 2 மாத்திரைகள் எடுத்துக் கொள்ளுங்கள்.",
            ReplySimplifier.translatedOrOriginal(
                "Take 2 tablets after food",
                "  உணவுக்குப் பிறகு 2 மாத்திரைகள் எடுத்துக் கொள்ளுங்கள்.\n",
            ),
        )
    }

    @Test
    fun `translation that drops or changes a number falls back to the original`() {
        assertEquals(
            "Take 2 tablets after food",
            ReplySimplifier.translatedOrOriginal("Take 2 tablets after food", "மாத்திரைகள் சாப்பிடுங்கள்"),
        )
        assertEquals(
            "Pay 1500.50 rupees",
            ReplySimplifier.translatedOrOriginal("Pay 1500.50 rupees", "1500.5 ரூபாய் செலுத்துங்கள்"),
        )
    }

    @Test
    fun `blank translation falls back to the original`() {
        assertEquals("Need medicine for pain", ReplySimplifier.translatedOrOriginal("Need medicine for pain", "   "))
    }


    @Test
    fun `languageName maps every shipped pack code to its English name`() {
        val expected = mapOf(
            "ta-IN" to "Tamil",
            "en-IN" to "English",
            "hi-IN" to "Hindi",
            "kn-IN" to "Kannada",
            "te-IN" to "Telugu",
            "ml-IN" to "Malayalam",
            "bn-IN" to "Bengali",
            "mr-IN" to "Marathi",
            "gu-IN" to "Gujarati",
            "pa-IN" to "Punjabi",
            "od-IN" to "Odia",
            "xx-IN" to "English",
        )
        expected.forEach { (code, name) ->
            assertEquals("languageName($code)", name, ReplySimplifier.languageName(code))
        }
    }
}
