package com.octinix.sms.ui.reminders

import android.content.Context
import android.content.Intent
import android.net.Uri

object TravelLinks {
    private val cabPackages = listOf("com.ubercab", "com.olacabs.customer", "com.rapido.passenger")

    fun trainStatusUri(train: String): Uri = Uri.parse("https://www.google.com/search?q=${Uri.encode(train)}+running+status")

    /** Launches the first installed cab app, else opens the Uber site. */
    fun cabIntent(context: Context): Intent {
        val pm = context.packageManager
        for (p in cabPackages) {
            pm.getLaunchIntentForPackage(p)?.let { return it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        }
        return Intent(Intent.ACTION_VIEW, Uri.parse("https://m.uber.com")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
