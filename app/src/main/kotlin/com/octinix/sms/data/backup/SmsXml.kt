package com.octinix.sms.data.backup

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlSerializer
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** One message of the backup file, in the "SMS Backup & Restore" XML layout. */
data class XmlSms(
    val address: String,
    val date: Long,
    val type: Int,
    val body: String,
    val read: Int = 1,
    val dateSent: Long? = null,
    val subId: Int? = null,
    val status: Int? = null,
)

/** Stable identity of a message across phones: provider ids change, these fields do not. */
fun fingerprint(address: String, date: Long, type: Int, body: String): String =
    "${xmlSafe(address)}|$date|$type|${sha1(xmlSafe(body))}"

/**
 * Keeps only characters XML 1.0 can carry: drops most control characters, lone surrogates and
 * U+FFFE/U+FFFF, and keeps valid surrogate pairs (emoji). Fingerprints use it too, so a message
 * with a dropped character still matches itself after a round trip.
 */
internal fun xmlSafe(s: String): String {
    var i = 0
    while (i < s.length && isPlain(s[i])) i++
    if (i == s.length) return s
    val sb = StringBuilder(s.length)
    i = 0
    while (i < s.length) {
        val c = s[i]
        when {
            Character.isHighSurrogate(c) && i + 1 < s.length && Character.isLowSurrogate(s[i + 1]) -> {
                sb.append(c).append(s[i + 1]); i++
            }
            isPlain(c) -> sb.append(c)
        }
        i++
    }
    return sb.toString()
}

private fun isPlain(c: Char): Boolean =
    (c >= ' ' && c < '\uD800') || (c > '\uDFFF' && c < '\uFFFE') || c == '\n' || c == '\r' || c == '\t'


private fun sha1(s: String): String =
    MessageDigest.getInstance("SHA-1").digest(s.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

/** Writes and reads `sms.xml` one row at a time. */
object SmsXml {
    class Writer(out: OutputStream, count: Int) {
        private val xml: XmlSerializer = Xml.newSerializer()
        private val dateFormat = SimpleDateFormat("MMM d, yyyy h:mm:ss a", Locale.US)

        init {
            xml.setOutput(out, "UTF-8")
            xml.startDocument("UTF-8", true)
            xml.text("\n")
            xml.startTag(null, "smses")
            xml.attribute(null, "count", count.toString())
        }

        fun write(m: XmlSms) {
            xml.text("\n  ")
            xml.startTag(null, "sms")
            attr("protocol", "0")
            attr("address", m.address)
            attr("date", m.date.toString())
            attr("type", m.type.toString())
            attr("subject", "null")
            attr("body", m.body)
            attr("toa", "null")
            attr("sc_toa", "null")
            attr("service_center", "")
            attr("read", m.read.toString())
            attr("status", (m.status ?: -1).toString())
            attr("locked", "0")
            attr("date_sent", (m.dateSent ?: 0L).toString())
            attr("sub_id", (m.subId ?: -1).toString())
            attr("readable_date", dateFormat.format(Date(m.date)))
            attr("contact_name", "(Unknown)")
            xml.endTag(null, "sms")
        }

        fun finish() {
            xml.text("\n")
            xml.endTag(null, "smses")
            xml.endDocument()
            xml.flush()
        }

        private fun attr(name: String, value: String) = xml.attribute(null, name, xmlSafe(value))
    }

    /** Calls [onCount] once with the declared total (0 when absent), then [onSms] for every row. */
    suspend fun read(input: InputStream, onCount: (Int) -> Unit, onSms: suspend (XmlSms) -> Unit) {
        val p = Xml.newPullParser()
        p.setInput(input, "UTF-8")
        var event = p.eventType
        var sawRoot = false
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                when (p.name) {
                    "smses" -> {
                        sawRoot = true
                        onCount(p.getAttributeValue(null, "count")?.toIntOrNull() ?: 0)
                    }
                    "sms" -> onSms(p.toSms())
                }
            }
            event = p.next()
        }
        if (!sawRoot) throw IllegalArgumentException("Not an SMS backup file")
    }

    private fun XmlPullParser.toSms(): XmlSms {
        fun s(n: String) = getAttributeValue(null, n)
        fun real(n: String) = s(n)?.takeIf { it != "null" }
        return XmlSms(
            address = s("address") ?: "",
            date = s("date")?.toLongOrNull() ?: 0L,
            type = s("type")?.toIntOrNull() ?: 0,
            body = s("body") ?: "",
            read = s("read")?.toIntOrNull() ?: 1,
            dateSent = real("date_sent")?.toLongOrNull(),
            subId = real("sub_id")?.toIntOrNull()?.takeIf { it >= 0 },
            status = real("status")?.toIntOrNull(),
        )
    }
}
