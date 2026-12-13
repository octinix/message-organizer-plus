package com.octinix.sms

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Telephony
import androidx.test.core.app.ApplicationProvider
import com.octinix.sms.telephony.MmsWapPushReceiver
import com.octinix.sms.telephony.SmsDeliverReceiver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ManifestTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val pm: PackageManager = context.packageManager
    private val pkg: String = context.packageName

    @Test
    fun smsDeliverResolvesToReceiver() {
        val intent = Intent(Telephony.Sms.Intents.SMS_DELIVER_ACTION).setPackage(pkg)
        val names = pm.queryBroadcastReceivers(intent, 0).map { it.activityInfo.name }
        assertEquals(listOf(SmsDeliverReceiver::class.java.name), names)
    }

    @Test
    fun wapPushDeliverResolvesToReceiver() {
        val intent = Intent(Telephony.Sms.Intents.WAP_PUSH_DELIVER_ACTION)
            .setType("application/vnd.wap.mms-message")
            .setPackage(pkg)
        val names = pm.queryBroadcastReceivers(intent, 0).map { it.activityInfo.name }
        assertEquals(listOf(MmsWapPushReceiver::class.java.name), names)
    }

    @Test
    fun respondViaMessageServiceIsDeclared() {
        val intent = Intent("android.intent.action.RESPOND_VIA_MESSAGE", Uri.parse("smsto:123")).setPackage(pkg)
        assertTrue(pm.queryIntentServices(intent, 0).isNotEmpty())
    }

    @Test
    fun sendToResolvesToMainActivity() {
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:123")).setPackage(pkg)
        val names = pm.queryIntentActivities(intent, 0).map { it.activityInfo.name }
        assertEquals(listOf(MainActivity::class.java.name), names)
    }

    @Test
    fun internetPermissionIsNotRequested() {
        val perms = pm.getPackageInfo(pkg, PackageManager.GET_PERMISSIONS).requestedPermissions.orEmpty()
        assertFalse(perms.contains("android.permission.INTERNET"))
    }

    @Test
    fun reminderReceiversAreExportedOnlyForSystemBroadcasts() {
        val boot = Intent(Intent.ACTION_BOOT_COMPLETED).setPackage(pkg)
        assertEquals(
            listOf(com.octinix.sms.notify.ReminderBootReceiver::class.java.name),
            pm.queryBroadcastReceivers(boot, 0).map { it.activityInfo.name },
        )
        val alarm = pm.getReceiverInfo(
            android.content.ComponentName(pkg, com.octinix.sms.notify.ReminderAlarmReceiver::class.java.name), 0,
        )
        assertFalse(alarm.exported)
        val perms = pm.getPackageInfo(pkg, PackageManager.GET_PERMISSIONS).requestedPermissions.orEmpty()
        assertTrue(perms.contains("android.permission.SCHEDULE_EXACT_ALARM"))
        assertFalse(perms.contains("android.permission.USE_EXACT_ALARM"))
    }

    @Test
    fun autoBackupIsOnWithRules() {
        val info = pm.getApplicationInfo(pkg, 0)
        assertTrue(info.flags and android.content.pm.ApplicationInfo.FLAG_ALLOW_BACKUP != 0)
    }
}
