package com.octinix.sms

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.fragment.app.FragmentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.octinix.sms.data.DarkMode
import com.octinix.sms.notify.FastagCard
import com.octinix.sms.notify.Notifier
import com.octinix.sms.notify.ReminderNotifier
import com.octinix.sms.telephony.DefaultSmsRole
import com.octinix.sms.ui.AppNav
import com.octinix.sms.ui.OpenRequest
import com.octinix.sms.ui.Routes
import com.octinix.sms.ui.setup.SetDefaultScreen
import com.octinix.sms.ui.theme.Designs
import com.octinix.sms.ui.theme.SmsTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

class MainActivity : FragmentActivity() {
    private var isDefault by mutableStateOf(false)
    private var openRequest by mutableStateOf<OpenRequest?>(null)
    private var composeRequest by mutableStateOf<ComposeRequest?>(null)
    private var routeRequest by mutableStateOf<String?>(null)

    private val permissionRequest = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        (application as SmsApp).graph.contacts.onPermissionChanged()
    }

    private val roleRequest = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        isDefault = DefaultSmsRole.isHeld(this)
        requestPermissionsOnce()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        isDefault = DefaultSmsRole.isHeld(this)
        // A rotation or process restore replays the launch intent, so only a fresh start routes it.
        if (savedInstanceState == null) {
            openRequest = requestFrom(intent)
            composeRequest = ComposeIntent.parse(intent)
            routeRequest = intent?.getStringExtra(ReminderNotifier.EXTRA_ROUTE)
            resolveFastag(intent)
        }
        val graph = (application as SmsApp).graph
        // One small blocking read so a forced Light or Dark shows from the first frame.
        val (initialDarkMode, initialThemeId) = runBlocking {
            combine(graph.settings.darkMode, graph.settings.themeId) { d, t -> d to t }.first()
        }
        setContent {
            val darkMode by graph.settings.darkMode.collectAsState(initial = initialDarkMode)
            val themeId by graph.settings.themeId.collectAsState(initial = initialThemeId)
            SmsTheme(Designs.byId(themeId), darkMode) {
                if (isDefault) {
                    AppNav(
                        graph,
                        openRequest,
                        onOpenHandled = { openRequest = null },
                        composeRequest = composeRequest,
                        onComposeHandled = { composeRequest = null },
                        routeRequest = routeRequest,
                        onRouteHandled = { routeRequest = null },
                    )
                } else {
                    SetDefaultScreen(onSetDefault = { roleRequest.launch(DefaultSmsRole.requestIntent(this)) })
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        requestFrom(intent)?.let { openRequest = it }
        ComposeIntent.parse(intent)?.let { composeRequest = it }
        intent.getStringExtra(ReminderNotifier.EXTRA_ROUTE)?.let { routeRequest = it }
        resolveFastag(intent)
    }

    /** A FASTag notification action: finds the vehicle's instrument in Finance, then routes to its detail (or the tab). */
    private fun resolveFastag(intent: Intent?) {
        if (intent?.getBooleanExtra(FastagCard.EXTRA_OPEN, false) != true) return
        val vehicle = intent.getStringExtra(FastagCard.EXTRA_VEHICLE)
        val today = intent.getBooleanExtra(FastagCard.EXTRA_TODAY, false)
        val repo = (application as SmsApp).graph.financeRepository
        lifecycleScope.launch {
            val data = withTimeoutOrNull(FASTAG_LOOKUP_MS) { repo.observe().first() }
            routeRequest = data?.let { FastagCard.route(it.summary.instruments, vehicle, today) } ?: Routes.FINANCE
        }
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) (application as SmsApp).graph.financeReveal.hide()
    }

    override fun onResume() {
        super.onResume()
        isDefault = DefaultSmsRole.isHeld(this)
        // Also runs right after the role is granted, so the first import starts without a restart.
        if (isDefault) (application as SmsApp).syncNow()
        requestPermissionsOnce()
        // Covers a grant made in system settings; does nothing when access did not change.
        (application as SmsApp).graph.contacts.onPermissionChanged()
    }

    /** Asks once, after the default role is held, for what makes names, alerts and SIM labels work. Denial is fine. */
    private fun requestPermissionsOnce() {
        if (!isDefault) return
        val prefs = getSharedPreferences("app", MODE_PRIVATE)
        if (prefs.getBoolean(KEY_PERMISSIONS_ASKED, false)) return
        val wanted = buildList {
            add(Manifest.permission.READ_CONTACTS)
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
            add(Manifest.permission.READ_PHONE_STATE)
        }.filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        prefs.edit().putBoolean(KEY_PERMISSIONS_ASKED, true).apply()
        if (wanted.isNotEmpty()) permissionRequest.launch(wanted.toTypedArray())
    }

    private companion object {
        const val KEY_PERMISSIONS_ASKED = "permissions_asked"
        const val FASTAG_LOOKUP_MS = 5_000L
    }

    private fun requestFrom(intent: Intent?): OpenRequest? {
        val key = intent?.getStringExtra(Notifier.EXTRA_SENDER_KEY) ?: return null
        return OpenRequest(key, intent.getStringExtra(Notifier.EXTRA_TAB))
    }
}
