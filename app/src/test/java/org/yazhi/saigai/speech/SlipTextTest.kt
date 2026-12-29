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


    @Test
    fun `parseBullets strips list markers and caps at five bullets`() {
        val raw = """
            -
            - Tab. Paracetamol 500 mg
            1. Take 1 tablet twice a day after food
            * Date: 28-12-2026
            • Dr. S. Mehta
            - Unnecessary sixth bullet
        """.trimIndent()
        assertEquals(
            listOf(
                "Tab. Paracetamol 500 mg",
                "Take 1 tablet twice a day after food",
                "Date: 28-12-2026",
                "Dr. S. Mehta",
                "Unnecessary sixth bullet",
            ),
            SlipText.parseBullets(raw),
        )
    }

    @Test
    fun `summary is kept only when every slip number survives in the bullets`() {
        val slip = "Patient R Kumar Date: 28-12-2026\nTab. Paracetamol 500 mg\nTake 1 tablet twice a day"
        val good = "- Patient R Kumar, date 28-12-2026\n- Paracetamol 500 mg\n- Take 1 tablet twice a day"
        assertEquals(
            listOf("Patient R Kumar, date 28-12-2026", "Paracetamol 500 mg", "Take 1 tablet twice a day"),
            SlipText.summaryIfSafe(slip, good),
        )
        val dropped = "- Paracetamol 500 mg\n- Take 1 tablet twice a day"
        assertEquals(emptyList<String>(), SlipText.summaryIfSafe(slip, dropped))
        val changed = "- Patient R Kumar, date 28-12-2026\n- Paracetamol 250 mg\n- Take 1 tablet twice a day"
        assertEquals(emptyList<String>(), SlipText.summaryIfSafe(slip, changed))
    }

    @Test
    fun `blank summary yields no bullets`() {
        assertEquals(emptyList<String>(), SlipText.summaryIfSafe("Take 500 mg", "   "))
    }


}
