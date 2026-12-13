package com.octinix.sms.ui.compose

import com.octinix.sms.telephony.Sim
import com.octinix.sms.contacts.Contact
import com.octinix.sms.contacts.ContactsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class NewMessageViewModelTest {
    private val sent = ArrayList<Pair<String, String>>()

    @Test fun sendsOnTheSelectedSimForEveryRecipient() {
        val subIds = ArrayList<Int>()
        val vm = NewMessageViewModel(
            ContactsRepository.None,
            { _, _, subId -> subIds += subId },
            3, listOf("9876543210", "9812345678"), "hi", CoroutineScope(Dispatchers.Unconfined),
            sims = listOf(Sim(3, "BSNL", 0), Sim(2, "Airtel", 1)),
        )
        vm.selectSim(2)
        vm.send { }
        assertEquals(listOf(2, 2), subIds)
    }

    private fun vm(addresses: List<String> = emptyList(), body: String = "") = NewMessageViewModel(
        ContactsRepository.None,
        { address, text, _ -> sent += address to text },
        -1, addresses, body, CoroutineScope(Dispatchers.Unconfined),
    )

    @Test fun sendsTheBodySeparatelyToEachRecipient()  {
        val vm = vm(listOf("9876543210", "+919812345678"), "hello")
        var done = false
        vm.send { done = true }
        assertEquals(listOf("9876543210" to "hello", "+919812345678" to "hello"), sent)
        assertTrue(done)
    }

    @Test fun typedNumberIsAddedOnceAndTextIsRejected()  {
        val vm = vm(listOf("9876543210"))
        vm.setQuery("+91 98765 43210")
        assertTrue(vm.commitQuery())
        assertEquals(1, vm.recipients.value.size)
        vm.setQuery("asha")
        assertFalse(vm.commitQuery())
    }

    @Test fun contactSuggestionBecomesARecipient()  {
        val vm = vm()
        vm.addContact(Contact("Asha", "+91 98765 43210", null))
        assertEquals("9876543210", vm.recipients.value.single().key)
        assertEquals("+919876543210", vm.recipients.value.single().address)
        assertEquals("Asha", vm.recipients.value.single().label)
    }

    @Test fun formattedIntentNumbersAreKept() {
        val vm = vm(listOf("(98765) 43210", "98765.43210", "+91 98123-45678"))
        assertEquals(listOf("9876543210", "9812345678"), vm.recipients.value.map { it.key })
    }

    @Test fun oneFailedSendDoesNotStopTheRest() {
        val vm = NewMessageViewModel(
            ContactsRepository.None,
            { address, text, _ -> if (address == "9876543210") error("refused") else sent += address to text },
            -1, listOf("9876543210", "9812345678"), "hi", CoroutineScope(Dispatchers.Unconfined),
        )
        var done = false
        vm.send { done = true }
        assertEquals(listOf("9812345678" to "hi"), sent)
        assertTrue(done)
    }

    @Test fun oneRecipientKeepsKeyForTheConversation() {
        val vm = vm(listOf("+919876543210"), "hello")
        assertEquals("9876543210", vm.recipients.value.single().key)
    }

    @Test fun addressHandedToTheSenderHasNoPunctuation() {
        val vm = vm(listOf("+91 98765-43210"))
        assertEquals("+919876543210", vm.recipients.value.single().address)
    }

    @Test fun scheduleStoresOneRowPerRecipientOnTheSelectedSim() {
        val got = ArrayList<Triple<String, Int, Long>>()
        val vm = NewMessageViewModel(
            ContactsRepository.None, { _, _, _ -> }, 3, listOf("9876543210", "9812345678"), "hi",
            CoroutineScope(Dispatchers.Unconfined), sims = listOf(Sim(3, "BSNL", 0), Sim(2, "Airtel", 1)),
            schedule = { address, _, subId, at -> got += Triple(address, subId, at) },
            clock = { 1000L },
        )
        vm.selectSim(2)
        var done = false
        vm.schedule(5000L) { done = true }
        assertEquals(listOf(Triple("9876543210", 2, 5000L), Triple("9812345678", 2, 5000L)), got)
        assertTrue(done)
        vm.schedule(1000L) { }
        assertEquals(2, got.size)
    }
}
