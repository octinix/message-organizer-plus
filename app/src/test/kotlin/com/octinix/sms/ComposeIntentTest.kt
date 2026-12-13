package com.octinix.sms

import android.content.Intent
import android.net.Uri
import com.octinix.sms.core.sender.SenderParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ComposeIntentTest {
    @Test fun smsToWithBodyExtra() {
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:9876543210")).putExtra("sms_body", "hi")
        assertEquals(ComposeRequest(listOf("9876543210"), "hi"), ComposeIntent.parse(intent))
    }

    @Test fun semicolonSeparatedRecipients() {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("sms:+919876543210;+919812345678"))
        assertEquals(ComposeRequest(listOf("+919876543210", "+919812345678"), null), ComposeIntent.parse(intent))
    }

    @Test fun commaSeparatedRecipientsAndQueryBody() {
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("sms:111,222?body=hello%20there"))
        assertEquals(ComposeRequest(listOf("111", "222"), "hello there"), ComposeIntent.parse(intent))
    }

    @Test fun textShareHasNoRecipient() {
        val intent = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "link")
        assertEquals(ComposeRequest(emptyList(), "link"), ComposeIntent.parse(intent))
    }

    @Test fun otherIntentsAreIgnored() {
        assertNull(ComposeIntent.parse(Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"))))
        assertNull(ComposeIntent.parse(Intent(Intent.ACTION_MAIN)))
        assertNull(ComposeIntent.parse(Intent(Intent.ACTION_SEND).setType("image/png")))
    }

    @Test fun encodedBodyIsDecodedOnce() {
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("sms:9876543210?body=a%26b%3Fc"))
        assertEquals(ComposeRequest(listOf("9876543210"), "a&b?c"), ComposeIntent.parse(intent))
    }

    @Test fun cleanAddressOnlyTouchesNumbers() {
        assertEquals("9876543210", ComposeIntent.cleanAddress("(98765) 43210"))
        assertEquals("HDFCBK", SenderParser.parse(ComposeIntent.cleanAddress("AD-HDFCBK")).key)
        assertEquals("foo@bar.com", ComposeIntent.cleanAddress(" foo@bar.com "))
    }
}
