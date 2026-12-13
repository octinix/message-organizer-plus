package com.octinix.sms.ui.finance

import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import android.app.KeyguardManager
import android.widget.Toast
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.octinix.sms.R

private const val ALLOWED = BIOMETRIC_WEAK or DEVICE_CREDENTIAL

/**
 * Asks for the device lock (biometric or PIN, pattern, password) and calls [onSuccess] once it is passed.
 * With no lock set on the phone there is nothing to ask, so [onSuccess] runs at once.
 */
fun FragmentActivity.requireDeviceLock(title: String, onSuccess: () -> Unit) {
    if (!(getSystemService(android.content.Context.KEYGUARD_SERVICE) as KeyguardManager).isDeviceSecure) {
        onSuccess()
        return
    }
    val prompt = BiometricPrompt(
        this,
        ContextCompat.getMainExecutor(this),
        object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onSuccess()

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                val cancelled = errorCode == BiometricPrompt.ERROR_USER_CANCELED ||
                    errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON ||
                    errorCode == BiometricPrompt.ERROR_CANCELED
                if (!cancelled) Toast.makeText(this@requireDeviceLock, R.string.finance_lock_failed, Toast.LENGTH_SHORT).show()
            }
        },
    )
    val info = BiometricPrompt.PromptInfo.Builder().setTitle(title).setAllowedAuthenticators(ALLOWED).build()
    prompt.authenticate(info)
}
