package com.portist.core

import kotlin.test.*

class PhoneTest {
    @Test fun `a number that carries its country is used as it is`() {
        for ((raw, full) in listOf("+90 532 123 45 67" to "905321234567", "0090 532 123 45 67" to "905321234567", "+90 (0532) 123 45 67" to "905321234567", "90 532 1234567" to "905321234567", "٠٠٩٦٣ ٩٤٤ ١٢٣ ٤٥٦" to "963944123456",
            "+963 0944 123456" to "963944123456", "963944123456" to "963944123456", "+86 138 0013 8000" to "8613800138000", "8613800138000" to "8613800138000", "+1 415 555 2671" to "14155552671", "+964 0770 123 4567" to "9647701234567", "(+962) 79 123 4567" to "962791234567", "+375 29 123 45 67" to "375291234567")) assertEquals(full, fullPhone(raw), raw)
    }
    @Test fun `a local number is never sent to a guessed country without asking`() {
        for (raw in listOf("0532 123 45 67", "532 123 45 67", "0944 123 456", "944123456", "13800138000", "01012345678", "7701234567", "07701234567", "79161234567", "", "لا يوجد", "+90", "12345")) assertNull(fullPhone(raw), raw)
    }
    @Test fun `the first of two numbers is taken`() {
        assertEquals("905321234567", fullPhone("+90 532 123 45 67 / +90 533 765 43 21")); assertEquals("963944123456", fullPhone("هاتف: 011، 00963944123456")); assertEquals("0532 123 45 67", firstPhone(" ٠٥٣٢ ١٢٣ ٤٥ ٦٧ ، 0212 111 22 33")); assertEquals("", firstPhone("لا يوجد"))
    }
    @Test fun `completing a number leaves what is written beside it`() {
        assertEquals("+905321234567", withPhone("0532 123 45 67", "+905321234567")); assertEquals("+905321234567 / 0212 111 22 33", withPhone("0532 123 45 67 / 0212 111 22 33", "+905321234567")); assertEquals("المكتب، +963944123456", withPhone("المكتب، ٠٩٤٤١٢٣٤٥٦", "+963944123456")); assertEquals("+905321234567", withPhone("", "+905321234567"))
    }
    @Test fun `the likely country comes from the shape of the number`() {
        for ((raw, code) in listOf("0532 123 45 67" to "90", "0944123456" to "963", "0770 123 4567" to "964", "0791234567" to "962", "01012345678" to "20", "13800138000" to "86", "0512345678" to "966")) assertEquals(code, guessDial(raw), raw)
        assertEquals("971", guessDial("1234567", "971")); assertEquals("90", guessDial("1234567"))
        assertEquals("963", usualDial(listOf("+963944123456", "00963 933 111 222", "+90 532 123 45 67", "0532 111 11 11"))); assertEquals("", usualDial(listOf("0532 111 11 11")))
    }
    @Test fun `the chosen country joins the local number without its zero`() {
        assertEquals("905321234567", joinPhone("90", localPhone("0532 123 45 67"))); assertEquals("963944123456", joinPhone("+963", "0944 123 456")); assertEquals("8613800138000", joinPhone("86", localPhone("١٣٨٠٠١٣٨٠٠٠")))
        for (d in DIALS) assertTrue(d.size.first in 9..13 && d.size.last <= 15, d.code)
    }
}
