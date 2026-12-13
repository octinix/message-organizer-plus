package com.octinix.sms.core.reminder

import java.time.LocalDate
import java.time.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class TrainParserTest {
    @Test fun bookedWithBerth() {
        val t = TrainParser.parse("PNR:4512345678,TRN:12004,DOJ:15-12-26,CC,NDLS-LKO,DP:06:10,Boarding at NDLS only,\nP1-C3,45")
        assertNotNull(t)
        assertEquals("4512345678", t.pnr)
        assertEquals("12004", t.train)
        assertEquals(LocalDate.of(2026, 12, 15), t.date)
        assertEquals(LocalTime.of(6, 10), t.departure)
        assertEquals("NDLS", t.from)
        assertEquals("LKO", t.to)
        assertEquals("CC", t.travelClass)
        assertEquals(listOf("C3,45"), t.berths)
        assertEquals(TrainStatus.BOOKED, t.status)
    }

    @Test fun chartPrepared() {
        val t = TrainParser.parse("PNR 4512345678, Train 12004, Dt 15-12-26, CC, Chart prepared. P1-C3,45")
        assertNotNull(t)
        assertEquals(TrainStatus.CHART_PREPARED, t.status)
        assertEquals("12004", t.train)
        assertEquals(LocalDate.of(2026, 12, 15), t.date)
        assertEquals("CC", t.travelClass)
        assertEquals(listOf("C3,45"), t.berths)
        assertNull(t.departure)
    }

    @Test fun confirmedNoBerths() {
        val t = TrainParser.parse("PNR 6712345678 Train 12951 Dt 20-12-26 is confirmed. Booking confirmed.")
        assertNotNull(t)
        assertEquals(TrainStatus.BOOKED, t.status)
        assertEquals(emptyList(), t.berths)
    }

    @Test fun cancelled() {
        val t = TrainParser.parse("Your PNR 6712345678 for Train 12951 on 20-12-26 has been cancelled. Refund of Rs 1,240 will be credited.")
        assertNotNull(t)
        assertEquals(TrainStatus.CANCELLED, t.status)
        assertEquals(LocalDate.of(2026, 12, 20), t.date)
    }

    @Test fun rejects() {
        assertNull(TrainParser.parse("Unable to get a train ticket? Please visit https://www.irctctourism.com to book packages"))
        assertNull(TrainParser.parse("PNR 12345 is invalid"))
    }

    @Test fun journeyDateBeatsBookingDate() {
        val t = TrainParser.parse("PNR 4512345678 booked on 01-12-26 for Train 12004 DOJ 15-12-26")
        assertEquals(LocalDate.of(2026, 12, 15), t?.date)
    }

    @Test fun refundMeansCancelled() {
        assertEquals(TrainStatus.CANCELLED, TrainParser.parse("Refund of Rs 1,240 for PNR 4512345678 has been processed.")?.status)
    }

    @Test fun noLabels() {
        val t = TrainParser.parse("PNR No. 4512345678 Train No. 12004 DOJ 15-12-26 CC")
        assertNotNull(t)
        assertEquals("4512345678", t.pnr)
        assertEquals("12004", t.train)
        assertEquals(LocalDate.of(2026, 12, 15), t.date)
    }

    @Test fun badDepartureDoesNotThrow() {
        val t = TrainParser.parse("PNR:4512345678,TRN:12004,DOJ:15-12-26,CC,NDLS-LKO,DP:24:00")
        assertNotNull(t)
        assertNull(t.departure)
    }

    @Test fun waitlistAndRacBerthsCaptured() {
        val t = TrainParser.parse("PNR:4512345678,TRN:12004,DOJ:15-12-26,SL,NDLS-LKO,DP:06:10,P1-WL 12,P2-RAC 5")
        assertNotNull(t)
        assertEquals(listOf("WL 12", "RAC 5"), t.berths)
    }
}
