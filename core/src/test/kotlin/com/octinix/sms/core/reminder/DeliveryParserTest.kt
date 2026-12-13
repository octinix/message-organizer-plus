package com.octinix.sms.core.reminder

import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class DeliveryParserTest {
    private val received = LocalDate.of(2026, 12, 12)

    @Test fun shipped() {
        val d = DeliveryParser.parse("Shipped: Your package with Steel Water Bottle will be delivered by Sun, 14 Dec. Track: https://amzn.example/t/1", received)
        assertNotNull(d)
        assertEquals(DeliveryStatus.SHIPPED, d.status)
        assertEquals("Steel Water Bottle", d.item)
        assertEquals(LocalDate.of(2026, 12, 14), d.expected)
    }

    @Test fun yearlessDateRollsToNextYear() {
        val d = DeliveryParser.parse("Shipped: Your package with Steel Water Bottle will be delivered by Mon, 4 Jan.", LocalDate.of(2026, 12, 30))
        assertNotNull(d)
        assertEquals(LocalDate.of(2027, 1, 4), d.expected)
    }

    @Test fun outForDeliveryToday() {
        val d = DeliveryParser.parse("Out for delivery: Your package with Steel Water Bottle will be delivered today. Share OTP 4821 with the delivery agent.", received)
        assertNotNull(d)
        assertEquals(DeliveryStatus.OUT_FOR_DELIVERY, d.status)
        assertEquals("Steel Water Bottle", d.item)
        assertEquals(received, d.expected)
    }

    @Test fun delivered() {
        val d = DeliveryParser.parse("Delivered: Your package with Steel Water Bottle was delivered.", received)
        assertNotNull(d)
        assertEquals(DeliveryStatus.DELIVERED, d.status)
        assertEquals("Steel Water Bottle", d.item)
    }

    @Test fun awb() {
        val d = DeliveryParser.parse("Your shipment AWB 1234567890123 from SHOPCO is out for delivery today via Delhivery.", received)
        assertNotNull(d)
        assertEquals(DeliveryStatus.OUT_FOR_DELIVERY, d.status)
        assertEquals("1234567890123", d.tracking)
        assertEquals(received, d.expected)
    }

    @Test fun returnPickup() {
        val d = DeliveryParser.parse("Pickup for your return of Steel Water Bottle is scheduled for tomorrow. Keep the item ready.", received)
        assertNotNull(d)
        assertEquals(DeliveryStatus.RETURN_PICKUP, d.status)
        assertEquals("Steel Water Bottle", d.item)
        assertEquals(LocalDate.of(2026, 12, 13), d.expected)
    }

    @Test fun pickedUp() {
        val d = DeliveryParser.parse("Your return of Steel Water Bottle has been picked up.", received)
        assertNotNull(d)
        assertEquals(DeliveryStatus.PICKED_UP, d.status)
    }

    @Test fun promoRejected() {
        assertNull(DeliveryParser.parse("Get 50% off on your next order. Free delivery on all orders!", received))
    }

    @Test fun outForDeliveryWithoutDate() {
        assertEquals(DeliveryStatus.OUT_FOR_DELIVERY, DeliveryParser.parse("Out for delivery: Your package with Steel Water Bottle will be delivered.", received)?.status)
    }

    @Test fun failedAttemptIsNotDelivered() {
        assertNull(DeliveryParser.parse("We attempted delivery but your package could not be delivered. We will retry.", received))
    }

    @Test fun dateBeforeTimeOfDay() {
        val d = DeliveryParser.parse("Shipped: Your package with Steel Water Bottle will be delivered by 14 Dec, 10 AM.", received)
        assertEquals(LocalDate.of(2026, 12, 14), d?.expected)
    }

    @Test fun explicitDateBeatsToday() {
        val d = DeliveryParser.parse("Your order was shipped today. Your package with Steel Water Bottle will be delivered by Sun, 14 Dec.", received)
        assertEquals(LocalDate.of(2026, 12, 14), d?.expected)
    }

    @Test fun appPromoRejected() {
        assertNull(DeliveryParser.parse("Big Diwali deals arriving tomorrow on the SHOPCO app. Shop now!", received))
    }

    @Test fun itemWithIsInside() {
        val d = DeliveryParser.parse("Shipped: Your package with Surf Excel Washing Liquid will be delivered by Sun, 14 Dec.", received)
        assertEquals("Surf Excel Washing Liquid", d?.item)
    }
}
