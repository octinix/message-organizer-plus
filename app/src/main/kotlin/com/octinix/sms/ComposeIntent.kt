package com.octinix.sms

import android.content.Intent
import android.net.Uri

/** Who to message and what to say, from an sms:, smsto:, mms: or mmsto: link or a text share. */
data class ComposeRequest(val addresses: List<String>, val body: String?)

object ComposeIntent {
    private val SCHEMES = setOf("sms", "smsto", "mms", "mmsto")
    private val ACTIONS = setOf(Intent.ACTION_SENDTO, Intent.ACTION_SEND, Intent.ACTION_VIEW)
    private const val EXTRA_SMS_BODY = "sms_body"

    private val NUMERIC = Regex("^\\+?\\d+$")

    /**
     * Drops the punctuation people type in phone numbers, keeping a leading plus. Anything that is not a number
     * after that (a sender header, an email address) is returned trimmed and unchanged. One place so every path agrees on the key.
     */
    fun cleanAddress(raw: String): String {
        val trimmed = raw.trim()
        val stripped = trimmed.filterNot { it == '(' || it == ')' || it == '.' || it == '-' || it.isWhitespace() }
        return if (NUMERIC.matches(stripped)) stripped else trimmed
    }

    fun parse(intent: Intent): ComposeRequest? {
        if (intent.action !in ACTIONS) return null
        val data = intent.data
        val extraBody = (intent.getStringExtra(EXTRA_SMS_BODY) ?: intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString())
            ?.takeIf { it.isNotBlank() }

        if (data != null) {
            if (data.scheme?.lowercase() !in SCHEMES) return null
            // Work on the encoded form so each piece is decoded exactly once.
            val spec = data.encodedSchemeSpecificPart.orEmpty()
            val addressPart = spec.substringBefore('?')
            val queryBody = if ('?' in spec) {
                spec.substringAfter('?').split('&')
                    .firstOrNull { it.startsWith("body=") }
                    ?.substringAfter('=')?.let(Uri::decode)
            } else {
                null
            }
            val addresses = addressPart.split(',', ';').map { Uri.decode(it).trim() }.filter { it.isNotEmpty() }
            return ComposeRequest(addresses, extraBody ?: queryBody?.takeIf { it.isNotBlank() })
        }

        // A plain text share has no recipient yet.
        if (intent.action == Intent.ACTION_SEND && intent.type?.startsWith("text/plain") == true) {
            return extraBody?.let { ComposeRequest(emptyList(), it) }
        }
        return null
    }
}
