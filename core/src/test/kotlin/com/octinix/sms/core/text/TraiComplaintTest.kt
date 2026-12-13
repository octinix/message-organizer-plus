package com.octinix.sms.core.text

import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TraiComplaintTest {
    private val ist = ZoneId.of("Asia/Kolkata")

    private fun at(y: Int, mo: Int, d: Int, h: Int, mi: Int, zone: ZoneId = ist) =
        ZonedDateTime.of(y, mo, d, h, mi, 0, 0, zone).toInstant().toEpochMilli()

    @Test fun formatsHeaderMessage() {
        assertEquals(
            "Big sale today!, VM-ABCSHP-P, 13/12/26",
            TraiComplaint.text("  Big sale today!  ", "VM-ABCSHP-P", at(2026, 12, 13, 10, 0), ist),
        )
    }

    @Test fun senderForms() {
        listOf("+91 98765-43210", "09876543210", "919876543210").forEach {
            assertEquals(it, "9876543210", TraiComplaint.sender(it))
        }
        listOf("VM-ABCSHP-P", "1909", "0522-2345678").forEach {
            assertEquals(it, TraiComplaint.sender(it))
        }
    }

    @Test fun dateUsesZone() {
        val utc = ZoneId.of("UTC")
        assertTrue(TraiComplaint.text("x", "A", at(2026, 12, 13, 23, 30), ist).endsWith("13/12/26"))
        assertTrue(TraiComplaint.text("x", "A", at(2026, 12, 13, 23, 30), utc).endsWith("13/12/26"))
        assertTrue(TraiComplaint.text("x", "A", at(2026, 12, 14, 1, 0), utc).endsWith("13/12/26"))
        assertTrue(TraiComplaint.text("x", "A", at(2026, 12, 14, 1, 0), ist).endsWith("14/12/26"))
    }

    @Test fun windowEdges() {
        val now = 1_800_000_000_000L
        assertTrue(TraiComplaint.reportable(1, now - REPORT_WINDOW_MS, now))
        assertFalse(TraiComplaint.reportable(1, now - REPORT_WINDOW_MS - 60_000, now))
        assertFalse(TraiComplaint.reportable(2, now, now))
    }
}
