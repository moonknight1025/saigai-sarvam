package org.yazhi.saigai.speech

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * A slip is mostly doses, amounts and dates, so its translation is shown only
 * when every number survived. The original is always shown either way.
 */
class SlipTextTest {

    @Test
    fun `translation that keeps every number is shown`() {
        assertEquals(
            "Paracetamol 500 mg - காலை 1, இரவு 1",
            SlipText.translationIfSafe(
                "Paracetamol 500 mg - morning 1, night 1",
                "  Paracetamol 500 mg - காலை 1, இரவு 1 ",
            ),
        )
    }

    @Test
    fun `translation that changes a dose is dropped`() {
        assertNull(SlipText.translationIfSafe("Take 500 mg", "250 mg எடுத்துக்கொள்ளுங்கள்"))
    }

    @Test
    fun `translation that drops an amount is dropped`() {
        assertNull(SlipText.translationIfSafe("Balance Rs 1200 on 12/01", "இருப்புத் தொகை"))
    }

    @Test
    fun `translation that writes digits in Tamil numerals is dropped`() {
        // ௫௦௦ is 500 in Tamil numerals; the guard reads only 0-9, so it cannot
        // vouch for it and the original is shown instead.
        assertNull(SlipText.translationIfSafe("500 mg", "௫௦௦ mg"))
    }

    @Test
    fun `blank translation is dropped`() {
        assertNull(SlipText.translationIfSafe("Take rest", "   "))
    }
}
