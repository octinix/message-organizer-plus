package com.octinix.sms.ui

import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RoutesTest {
    private val body = "a&b,c%d/e f"

    @Test fun conversationBodySurvivesTheRoute() {
        val uri = Uri.parse("app://x/" + Routes.conversation("9876543210", tab = "PERSONAL", body = body))
        assertEquals(body, uri.getQueryParameter("body"))
        assertEquals("PERSONAL", uri.getQueryParameter("tab"))
    }

    @Test fun newMessageArgumentsSurviveTheRoute() {
        val uri = Uri.parse("app://x/" + Routes.newMessage(listOf("+919876543210", "9812345678"), body))
        assertEquals(body, uri.getQueryParameter("body"))
        assertEquals(listOf("+919876543210", "9812345678"), uri.getQueryParameter("to")!!.split(','))
    }

    @Test fun blankBodyEmitsNoBodyArgument() {
        assertEquals("conversation/9876543210", Routes.conversation("9876543210", body = ""))
        assertEquals("new", Routes.newMessage(emptyList(), "  "))
    }

    @Test fun conversationRouteString() {
        assertEquals("conversation/9876543210?body=hello", Routes.conversation("9876543210", body = "hello"))
    }

    @Test fun focusArgumentRoundTripsAndBlankIsAbsent() {
        val uri = Uri.parse("app://x/" + Routes.conversation("IDFCFB", focus = "sms:12"))
        assertEquals("sms:12", uri.getQueryParameter("focus"))
        assertEquals("conversation/IDFCFB", Routes.conversation("IDFCFB", focus = ""))
    }

    @Test fun quickRepliesRoute() {
        assertEquals("settings/quick-replies", Routes.QUICK_REPLIES)
    }
}
