package com.octinix.sms.data

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.octinix.sms.contacts.ContactsRepository
import com.octinix.sms.core.classify.Protected
import com.octinix.sms.core.classify.Tab
import com.octinix.sms.core.classify.toMask
import com.octinix.sms.core.sender.SenderDirectory
import com.octinix.sms.core.sender.SenderKind
import com.octinix.sms.data.db.AppDatabase
import com.octinix.sms.data.db.MessageEntity
import com.octinix.sms.data.db.MsgKind
import com.octinix.sms.data.db.SenderPrefs
import com.octinix.sms.notify.Notifier
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver

/** Records which provider rows were deleted or updated. */
private class RecordingProvider : ContentProvider() {
    val deleted = mutableListOf<Uri>()
    val updated = mutableMapOf<Uri, ContentValues>()
    override fun onCreate() = true
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun update(u: Uri, v: ContentValues?, s: String?, a: Array<String>?): Int {
        updated[u] = ContentValues(v)
        return 1
    }
    override fun query(u: Uri, p: Array<String>?, s: String?, a: Array<String>?, o: String?): Cursor? = null
    override fun delete(u: Uri, s: String?, a: Array<String>?): Int {
        deleted += u
        return 1
    }
    override fun getType(u: Uri): String? = null
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MessageActionsTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val provider = RecordingProvider()
    private lateinit var db: AppDatabase
    private lateinit var actions: MessageActions

    @Before fun setUp() {
        com.octinix.sms.notify.MessageNotifications.resetForTest()
        ShadowContentResolver.registerProviderInternal("sms", provider)
        db = AppDatabase.create(context, inMemory = true)
        actions = MessageActions(context, db)
    }

    @After fun tearDown() = db.close()

    private var next = 1L

    private fun msg(
        key: String,
        autoTab: Tab,
        address: String = key,
        protected: Set<Protected> = emptySet(),
        kind: SenderKind = SenderKind.BUSINESS,
        read: Boolean = false,
    ): MessageEntity {
        val id = next++
        return MessageEntity(
            uid = "sms:$id", kind = MsgKind.SMS, systemId = id, senderKey = key, senderKind = kind,
            canReply = false, address = address, box = 1, date = 1000L + id, body = "body $id",
            autoTab = autoTab, tab = autoTab, protectedMask = protected.toMask(), otp = null,
            read = read, subId = -1, hasAttachment = false,
        )
    }

    private suspend fun tabOf(uid: String) = db.messages().byUid(uid)!!.tab

    @Test fun moveProtectedToPromotionsRefused() = runBlocking {
        val m = msg("HDFCBK", Tab.TRANSACTIONS, protected = setOf(Protected.entries.first()))
        db.messages().upsert(listOf(m))
        assertFalse(actions.moveMessage(m.uid, Tab.PROMOTIONS))
        assertEquals(Tab.TRANSACTIONS, tabOf(m.uid))
        assertNull(db.userState().flags(m.uid))
    }

    @Test fun moveMessageSetsManualTab() = runBlocking {
        val m = msg("HDFCBK", Tab.TRANSACTIONS)
        db.messages().upsert(listOf(m))
        assertTrue(actions.moveMessage(m.uid, Tab.PROMOTIONS))
        assertEquals(Tab.PROMOTIONS, tabOf(m.uid))
        assertEquals(Tab.PROMOTIONS, db.userState().flags(m.uid)!!.manualTab)
    }

    @Test fun moveSenderToPromotionsKeepsProtectedInTransactions() = runBlocking {
        val plain = msg("HDFCBK", Tab.TRANSACTIONS)
        val guarded = msg("HDFCBK", Tab.TRANSACTIONS, protected = setOf(Protected.entries.first()))
        db.messages().upsert(listOf(plain, guarded))
        actions.moveSender("HDFCBK", Tab.PROMOTIONS)
        assertEquals(Tab.PROMOTIONS, tabOf(plain.uid))
        assertEquals(Tab.TRANSACTIONS, tabOf(guarded.uid))
        assertEquals(Tab.PROMOTIONS, db.userState().prefs("HDFCBK")!!.overrideTab)
    }

    @Test fun renameAppliesToAllPrefixes() = runBlocking {
        val addrs = listOf("AD-IDFCFB-S", "AX-IDFCFB-S", "VM-IDFCFB-T", "VK-IDFCFB-P", "JD-IDFCFB-G", "CP-IDFCFB-S")
        db.messages().upsert(addrs.map { msg("IDFCFB", Tab.TRANSACTIONS, address = it) })
        actions.rename("IDFCFB", "  My bank ")
        val names = DisplayNames(SenderDirectory(emptyList()), db, ContactsRepository.None)
        assertEquals(1, db.messages().conversations(Tab.TRANSACTIONS).first().size)
        assertEquals("My bank", names.resolve("IDFCFB", SenderKind.BUSINESS))
        actions.rename("IDFCFB", null)
        assertEquals("IDFCFB", names.resolve("IDFCFB", SenderKind.BUSINESS))
    }

    @Test fun markTabReadMarksOnlyThatTab() = runBlocking {
        val a = msg("BANKA", Tab.TRANSACTIONS)
        val b = msg("BANKB", Tab.TRANSACTIONS)
        val p = msg("SHOPCO", Tab.PROMOTIONS)
        db.messages().upsert(listOf(a, b, p))
        actions.markTabRead(Tab.TRANSACTIONS)
        assertTrue(db.messages().unreadUidsInTab(Tab.TRANSACTIONS).isEmpty())
        assertEquals(listOf(p.uid), db.messages().unreadUidsInTab(Tab.PROMOTIONS))
        assertEquals(2, provider.updated.size)
    }

    @Test fun blockHidesFromTabsAndNotifications() = runBlocking {
        val m = msg("SPAMCO", Tab.PROMOTIONS)
        db.messages().upsert(listOf(m))
        actions.block("SPAMCO", true)
        assertTrue(db.messages().conversations(Tab.PROMOTIONS).first().isEmpty())
        assertTrue(db.messages().unreadByTab().first().isEmpty())
        assertEquals(1, db.messages().blockedConversations().first().size)
        Notifier(context, db, DisplayNames(SenderDirectory(emptyList()), db, ContactsRepository.None)).onIncoming(m.uid)
        val nm = context.getSystemService(android.app.NotificationManager::class.java)
        assertEquals(0, nm.activeNotifications.size)
        assertEquals(m, db.messages().byUid(m.uid))
    }

    @Test fun unblockRestores() = runBlocking {
        db.messages().upsert(listOf(msg("SPAMCO", Tab.PROMOTIONS)))
        actions.block("SPAMCO", true)
        actions.block("SPAMCO", false)
        assertEquals(1, db.messages().conversations(Tab.PROMOTIONS).first().size)
        assertTrue(db.messages().blockedConversations().first().isEmpty())
    }

    @Test fun blockingAPersonDoesNotFailWhenTheSystemRefuses() = runBlocking {
        db.messages().upsert(listOf(msg("9876543210", Tab.PERSONAL, kind = SenderKind.PERSON)))
        actions.block("9876543210", true)
        assertTrue(db.userState().prefs("9876543210")!!.blocked)
    }

    @Test fun deleteRemovesFromProviderAndIndex() = runBlocking {
        val a = msg("HDFCBK", Tab.TRANSACTIONS)
        val b = msg("HDFCBK", Tab.TRANSACTIONS)
        db.messages().upsert(listOf(a, b))
        actions.delete(listOf(a.uid))
        assertNull(db.messages().byUid(a.uid))
        assertEquals(listOf("content://sms/${a.systemId}"), provider.deleted.map { it.toString() })
        actions.deleteConversation("HDFCBK")
        assertTrue(db.messages().bySender("HDFCBK").isEmpty())
        assertEquals(2, provider.deleted.size)
    }

    @Test fun setReadUpdatesRoomAndProvider() = runBlocking {
        val m = msg("HDFCBK", Tab.TRANSACTIONS)
        db.messages().upsert(listOf(m))
        actions.setRead(listOf(m.uid), true)
        assertTrue(db.messages().byUid(m.uid)!!.read)
        assertEquals(1, provider.updated.getValue(android.net.Uri.parse("content://sms/${m.systemId}")).getAsInteger("read"))
        actions.setRead(listOf(m.uid), false)
        assertFalse(db.messages().byUid(m.uid)!!.read)
        assertEquals(0, provider.updated.getValue(android.net.Uri.parse("content://sms/${m.systemId}")).getAsInteger("read"))
    }

    @Test fun starredAppearInStarredList() = runBlocking {
        val m = msg("HDFCBK", Tab.TRANSACTIONS)
        db.messages().upsert(listOf(m, msg("HDFCBK", Tab.TRANSACTIONS)))
        actions.star(m.uid, true)
        assertEquals(listOf(m.uid), db.messages().starred().first().map { it.uid })
        actions.star(m.uid, false)
        assertTrue(db.messages().starred().first().isEmpty())
    }

    @Test fun starAndMoveKeepEachOther() = runBlocking {
        val m = msg("HDFCBK", Tab.TRANSACTIONS)
        db.messages().upsert(listOf(m))
        actions.star(m.uid, true)
        actions.moveMessage(m.uid, Tab.PERSONAL)
        val flags = db.userState().flags(m.uid)!!
        assertTrue(flags.starred)
        assertEquals(Tab.PERSONAL, flags.manualTab)
    }
}
