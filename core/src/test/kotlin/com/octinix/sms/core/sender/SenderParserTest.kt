package com.octinix.sms.core.sender

import com.octinix.sms.core.sender.DltSuffix.S
import com.octinix.sms.core.sender.DltSuffix.T
import com.octinix.sms.core.sender.SenderKind.BUSINESS
import com.octinix.sms.core.sender.SenderKind.PERSON
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SenderParserTest {
    private fun p(raw: String?) = SenderParser.parse(raw)

    @Test fun sixIdfcHeadersShareOneKey() {
        val raws = listOf("AD-IDFCFB-S", "AX-IDFCFB-S", "CP-IDFCFB-S", "VM-IDFCFB-S", "AD-IDFCFB-T", "AX-IDFCFB-T")
        assertEquals(setOf("IDFCFB"), raws.map { p(it).key }.toSet())
        assertEquals(listOf(S, S, S, S, T, T), raws.map { p(it).suffix })
        assertTrue(raws.all { p(it).kind == BUSINESS && !p(it).canReply })
    }

    @Test fun keyIsUpperCasedAndPrefixCaseIgnored() {
        assertEquals("IRCTCI", p("AX-IRCTCi-S").key)
        assertEquals("IRCTCI", p("VM-IRCTCI-S").key)
        assertEquals(Sender("SBYONO", BUSINESS, S, "jx-sbyono-s"), p("jx-sbyono-s"))
    }

    @Test fun headerWithoutSuffix() {
        assertEquals(null, p("AD-HDFCBK").suffix)
        assertEquals("HDFCBK", p("AD-HDFCBK").key)
    }

    @Test fun bareHeader() {
        assertEquals(Sender("HDFCBK", BUSINESS, null, "HDFCBK"), p("HDFCBK"))
    }

    @Test fun numericDltKey() {
        assertEquals("614141", p("VM-614141").key)
        assertEquals(BUSINESS, p("VM-614141").kind)
    }

    @Test fun shortCodesAreBusinessesThatCanReply() {
        for (raw in listOf("57575022", "121", "1909")) {
            assertEquals(raw, p(raw).key)
            assertEquals(BUSINESS, p(raw).kind)
            assertTrue(p(raw).canReply)
        }
    }

    @Test fun indianMobileVariantsAreOnePerson() {
        for (raw in listOf("+919876543210", "09876543210", "9876543210", "+91 98765-43210", "919876543210", "(+91) 98765 43210")) {
            assertEquals("9876543210", p(raw).key, raw)
            assertEquals(PERSON, p(raw).kind)
        }
    }

    @Test fun foreignAndLandlineNumbers() {
        assertEquals("+14155550123", p("+1 415-555-0123").key)
        assertEquals("01204567890", p("0120 4567890").key)
        assertEquals(PERSON, p("01204567890").kind)
    }

    @Test fun emptyOrOddAddresses() {
        for (raw in listOf(null, "", "   ")) assertEquals(Sender("UNKNOWN", BUSINESS, null, raw ?: ""), p(raw))
        val email = p("alerts@bank.example")
        assertEquals("ALERTS@BANK.EXAMPLE", email.key)
        assertEquals(BUSINESS, email.kind)
        assertFalse(email.canReply)
    }
}
