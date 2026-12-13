package com.octinix.sms.core.text

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

const val TRAI_SHORT_CODE = "1909"
const val REPORT_WINDOW_MS: Long = 7 * 24 * 60 * 60_000L

/** Builds the complaint text TRAI's 1909 service expects, and decides which messages may be reported. */
object TraiComplaint {
    private val mobile = Regex("""^(?:\+?91|0)?([6-9]\d{9})$""")
    private val day = DateTimeFormatter.ofPattern("dd/MM/yy")

    /** An Indian mobile number becomes its 10 digits; anything else is the trimmed address. */
    fun sender(address: String): String {
        val trimmed = address.trim()
        val compact = trimmed.replace(" ", "").replace("-", "")
        return mobile.matchEntire(compact)?.groupValues?.get(1) ?: trimmed
    }

    fun text(body: String, address: String, date: Long, zone: ZoneId): String =
        "${body.trim()}, ${sender(address)}, ${day.format(Instant.ofEpochMilli(date).atZone(zone))}"

    fun reportable(box: Int, date: Long, now: Long): Boolean = box == 1 && now - date <= REPORT_WINDOW_MS
}
