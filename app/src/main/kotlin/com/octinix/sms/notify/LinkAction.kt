package com.octinix.sms.notify

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.core.graphics.drawable.IconCompat
import com.octinix.sms.R
import com.octinix.sms.core.text.LinkType
import com.octinix.sms.core.text.TextLinks

/** The first web link in a message, or null. */
fun firstUrl(body: String): String? = TextLinks.find(body).firstOrNull { it.type == LinkType.URL }?.value

/** The site a link points to, without "www.", or null when it has none. */
fun siteOf(url: String): String? =
    runCatching { Uri.parse(url).host }.getOrNull()?.removePrefix("www.")?.takeIf { it.isNotBlank() }

/**
 * An "Open <site>" chip with a teal globe, so the shade shows where a link goes before it is tapped.
 * Android's own link chip comes out blank on some phones, so the caller turns that one off when it adds this.
 */
fun openLinkAction(context: Context, url: String, requestCode: Int): NotificationCompat.Action {
    val view = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        .addCategory(Intent.CATEGORY_BROWSABLE)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    val pending = PendingIntent.getActivity(
        context, requestCode, view,
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
    val label = siteOf(url)?.let { context.getString(R.string.action_open_site, it) }
        ?: context.getString(R.string.action_open_link)
    return NotificationCompat.Action.Builder(IconCompat.createWithResource(context, R.drawable.ic_open_link), label, pending)
        .setContextual(true)
        .build()
}
