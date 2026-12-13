package com.octinix.sms.core.reminder

import java.math.BigDecimal
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class FastagParserTest {
    private fun bd(s: String?) = s?.let { BigDecimal(it) }

    @Test fun tollDebit() {
        val e = FastagParser.parse("Rs.460.0 paid for Kheri Plaza-KM 214 on 25-Oct-2026 21:29:26 for MH12XY0001 via Federal Bank FASTag. Bal Rs.140.0")
        assertNotNull(e)
        assertEquals(FastagKind.TOLL, e.kind)
        assertEquals(bd("460.0"), e.amount)
        assertEquals("Kheri Plaza-KM 214", e.plaza)
        assertEquals("MH12XY0001", e.vehicle)
        assertEquals(bd("140.0"), e.balance)
        assertEquals("Federal Bank", e.bank)
    }

    @Test fun passCrossing() {
        val e = FastagParser.parse("Your vehicle MH12XY0001 crossed Rampur Toll Plaza on 25-Oct-2026 at 12:36:57 under your Annual Pass.")
        assertNotNull(e)
        assertEquals(FastagKind.PASS_CROSSING, e.kind)
        assertNull(e.amount)
        assertEquals("Rampur Toll Plaza", e.plaza)
        assertEquals("MH12XY0001", e.vehicle)
        assertNull(e.balance)
        assertNull(e.bank)
    }

    @Test fun recharge() {
        val e = FastagParser.parse("Your Federal Bank FASTag is credited with Rs.200 on 25-10-2026 through BBPS. Avl. Bal is 600")
        assertNotNull(e)
        assertEquals(FastagKind.RECHARGE, e.kind)
        assertEquals(bd("200"), e.amount)
        assertEquals(bd("600"), e.balance)
        assertEquals("Federal Bank", e.bank)
    }

    @Test fun tollDeducted() {
        val e = FastagParser.parse("Toll fee of Rs 95 deducted from your FASTag for MH12XY0001 at Sitapur Toll Plaza. Avl bal Rs 1,045.")
        assertNotNull(e)
        assertEquals(FastagKind.TOLL, e.kind)
        assertEquals(bd("95"), e.amount)
        assertEquals("Sitapur Toll Plaza", e.plaza)
        assertEquals("MH12XY0001", e.vehicle)
        assertEquals(bd("1045"), e.balance)
    }

    @Test fun notFastag() {
        listOf(
            "Recharge your FASTag now and get Rs 50 cashback!",
            "Rs 640.00 debited from your Federal Bank A/c XX2201 on 07-12-26.",
            "Buy the FASTag Annual Pass for Rs 3,000 and travel toll free for a year.",
            "Your Annual Pass is activated for MH12XY0001 and is valid till 24-10-2027.",
            "Rs 500.00 debited from your Federal Bank A/c XX2201 towards FASTag recharge on 07-12-26.",
        ).forEach { assertNull(FastagParser.parse(it), it) }
    }

    @Test fun rechargeVariants() {
        val a = FastagParser.parse("Your FASTag recharge of Rs 500 is successful. Avl Bal Rs 640")
        assertNotNull(a)
        assertEquals(FastagKind.RECHARGE, a.kind)
        assertEquals(bd("500"), a.amount)
        assertEquals(bd("640"), a.balance)
        val b = FastagParser.parse("Thank you! Payment of Rs.500 received for your Federal Bank FASTag MH12XY0001.")
        assertNotNull(b)
        assertEquals(FastagKind.RECHARGE, b.kind)
        assertEquals(bd("500"), b.amount)
        assertEquals("MH12XY0001", b.vehicle)
        assertEquals("Federal Bank", b.bank)
    }

    @Test fun plazaAndBankVariants() {
        val a = FastagParser.parse("Your vehicle MH12XY0001 passed Rampur Toll Plaza at 12:36:57 on 25-Oct-2026 using Annual Pass.")
        assertNotNull(a)
        assertEquals(FastagKind.PASS_CROSSING, a.kind)
        assertEquals("Rampur Toll Plaza", a.plaza)
        val b = FastagParser.parse("Toll of Rs.65 deducted at 10:21 from your IDFC FIRST Bank FASTag for MH12XY0001 at Kheri Toll Plaza. Avl Bal Rs.300")
        assertNotNull(b)
        assertEquals(FastagKind.TOLL, b.kind)
        assertEquals(bd("65"), b.amount)
        assertEquals("Kheri Toll Plaza", b.plaza)
        assertEquals("IDFC FIRST Bank", b.bank)
        assertEquals(bd("300"), b.balance)
        val c = FastagParser.parse("Rs.65 debited at Kheri Plaza for MH12XY0001 on 25-10-26 via your ICICI Bank Fastag. Avl Bal: Rs.1,234.50")
        assertNotNull(c)
        assertEquals(FastagKind.TOLL, c.kind)
        assertEquals(bd("65"), c.amount)
        assertEquals("Kheri Plaza", c.plaza)
        assertEquals("MH12XY0001", c.vehicle)
        assertEquals("ICICI Bank", c.bank)
        assertEquals(bd("1234.50"), c.balance)
    }

    @Test fun fastagAccountWording() {
        val e = FastagParser.parse("Rs.460 deducted from your FASTag account for MH12XY0001 at Kheri Toll Plaza. Avl Bal Rs.140")
        assertNotNull(e)
        assertEquals(FastagKind.TOLL, e.kind)
        assertEquals(bd("460"), e.amount)
        assertEquals("Kheri Toll Plaza", e.plaza)
        assertEquals("MH12XY0001", e.vehicle)
        assertEquals(bd("140"), e.balance)
    }

    @Test fun lowBalanceAloneIsRead() {
        val e = FastagParser.parse("Your Federal Bank FASTag balance is low. Bal Rs.140.0. Please recharge.")
        assertNotNull(e)
        assertEquals(FastagKind.LOW_BALANCE, e.kind)
        assertEquals(bd("140.0"), e.balance)
        assertNull(e.amount)
        assertEquals("Federal Bank", e.bank)
    }
}
