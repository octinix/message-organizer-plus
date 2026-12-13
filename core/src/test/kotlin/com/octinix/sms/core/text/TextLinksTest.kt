package com.octinix.sms.core.text

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TextLinksTest {
    @Test fun urlEndsBeforeSpace() {
        val text = "Pay at https://pay.example/x now"
        val spans = TextLinks.find(text)
        assertEquals(1, spans.size)
        assertEquals(LinkType.URL, spans[0].type)
        assertEquals("https://pay.example/x", spans[0].value)
        assertEquals("https://pay.example/x", text.substring(spans[0].start, spans[0].end))
    }

    @Test fun wwwGetsSchemeAndLosesTrailingDot() {
        val text = "visit www.irctctourism.com."
        val spans = TextLinks.find(text)
        assertEquals(1, spans.size)
        assertEquals("https://www.irctctourism.com", spans[0].value)
        assertEquals("www.irctctourism.com", text.substring(spans[0].start, spans[0].end))
    }

    @Test fun twoPhones() {
        val spans = TextLinks.find("Call 1800 419 4332 or 9876543210")
        assertEquals(listOf(LinkType.PHONE, LinkType.PHONE), spans.map { it.type })
        assertEquals(listOf("18004194332", "9876543210"), spans.map { it.value })
    }

    @Test fun amounts() {
        assertEquals("Rs 1,499.00", TextLinks.find("Rs 1,499.00 debited").single().value)
        val s = TextLinks.find("\u20B9250 paid").single()
        assertEquals(LinkType.AMOUNT, s.type)
        assertEquals("\u20B9250", s.value)
    }

    @Test fun rsInsideWordIsNotAmount() {
        assertTrue(TextLinks.find("Great offers 20% off").isEmpty())
        assertTrue(TextLinks.find("Doctors 5 Transfers 500").isEmpty())
    }

    @Test fun accountMaskGivesNothing() = assertTrue(TextLinks.find("A/c XX9343").isEmpty())

    @Test fun spansSortedAndDisjoint() {
        val spans = TextLinks.find("Rs 500 at https://a.example/p call 9876543210")
        assertEquals(3, spans.size)
        assertTrue(spans.zipWithNext().all { (a, b) -> a.end <= b.start })
    }
}
