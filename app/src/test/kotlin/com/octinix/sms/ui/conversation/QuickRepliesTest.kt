package com.octinix.sms.ui.conversation

import com.octinix.sms.data.DEFAULT_QUICK_REPLIES
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QuickRepliesTest {
    @Test fun chipsHiddenWhileTyping() {
        assertTrue(chipsVisible("", DEFAULT_QUICK_REPLIES))
        assertFalse(chipsVisible("hi", DEFAULT_QUICK_REPLIES))
        assertTrue(chipsVisible("  ", DEFAULT_QUICK_REPLIES))
        assertFalse(chipsVisible("", emptyList()))
    }
}
