package com.octinix.sms.data

import androidx.test.core.app.ApplicationProvider
import com.octinix.sms.contacts.Contact
import com.octinix.sms.contacts.ContactsRepository
import com.octinix.sms.core.sender.DirectoryEntry
import com.octinix.sms.core.sender.SenderCategory
import com.octinix.sms.core.sender.SenderDirectory
import com.octinix.sms.core.sender.SenderKind
import com.octinix.sms.data.db.AppDatabase
import com.octinix.sms.data.db.SenderPrefs
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DisplayNamesTest {
    private lateinit var db: AppDatabase
    private val directory = SenderDirectory(listOf(DirectoryEntry("IDFCFB", "IDFC FIRST Bank", SenderCategory.BANK)))
    private var contactName: String? = null
    private val contacts = object : ContactsRepository {
        override suspend fun lookup(number: String): Contact? = contactName?.let { Contact(it, number, null) }
        override suspend fun search(query: String): List<Contact> = emptyList()
    }
    private lateinit var names: DisplayNames

    @Before fun setUp() {
        db = AppDatabase.create(ApplicationProvider.getApplicationContext(), inMemory = true)
        names = DisplayNames(directory, db, contacts)
    }

    @After fun tearDown() = db.close()

    @Test fun customNameBeatsDirectory() = runBlocking {
        db.userState().upsertPrefs(SenderPrefs("IDFCFB", customName = "My bank"))
        assertEquals("My bank", names.resolve("IDFCFB", SenderKind.BUSINESS))
    }

    @Test fun directoryBeatsKey() = runBlocking {
        assertEquals("IDFC FIRST Bank", names.resolve("IDFCFB", SenderKind.BUSINESS))
    }

    @Test fun unknownKeyShowsKey() = runBlocking {
        assertEquals("IRSMSA", names.resolve("IRSMSA", SenderKind.BUSINESS))
    }

    @Test fun personWithoutContactShowsFormattedNumber() = runBlocking {
        assertEquals("+91 98765 43210", names.resolve("9876543210", SenderKind.PERSON))
    }

    @Test fun personWithContactShowsContactName() = runBlocking {
        contactName = "Asha"
        assertEquals("Asha", names.resolve("9876543210", SenderKind.PERSON))
    }

    @Test fun foreignNumberKeepsItsDigits() = runBlocking {
        assertEquals("+14155550100", names.resolve("+14155550100", SenderKind.PERSON))
    }

    @Test fun initialsFromFirstTwoWords() {
        assertEquals("IF", initials("IDFC FIRST Bank"))
        assertEquals("F", initials("Federal"))
        assertEquals("#", initials("57575022"))
        assertEquals("#", initials("+91 98765 43210"))
    }
}
