package com.octinix.sms.core.sender

enum class DltSuffix { S, T, P, G }

enum class SenderKind { PERSON, BUSINESS }

private val DLT_HEADER = Regex("^([A-Za-z]{2})-([A-Za-z0-9]{3,9})(?:-([SPTGsptg]))?$")
private val NUMBER = Regex("^\\+?\\d+$")
private val INDIAN_MOBILE = Regex("^[6-9]\\d{9}$")

data class Sender(
    val key: String,
    val kind: SenderKind,
    val suffix: DltSuffix?,
    val raw: String,
) {
    /** True for people and numeric short codes; false for alphanumeric headers and UNKNOWN. */
    val canReply: Boolean
        get() = kind == SenderKind.PERSON ||
            (key.length in 3..8 && key.all { it.isDigit() } && !DLT_HEADER.matches(raw.trim()))
}

object SenderParser {
    private const val UNKNOWN_KEY = "UNKNOWN"

    fun parse(raw: String?): Sender {
        val original = raw ?: ""
        val text = original.trim()
        if (text.isEmpty()) return Sender(UNKNOWN_KEY, SenderKind.BUSINESS, null, original)

        DLT_HEADER.matchEntire(text)?.let { m ->
            val suffix = m.groupValues[3].takeIf { it.isNotEmpty() }?.let { DltSuffix.valueOf(it.uppercase()) }
            return Sender(m.groupValues[2].uppercase(), SenderKind.BUSINESS, suffix, original)
        }

        val compact = text.filterNot { it == ' ' || it == '-' || it == '(' || it == ')' }
        if (NUMBER.matches(compact)) {
            val plus = compact.startsWith("+")
            val digits = compact.removePrefix("+")
            if (!plus && digits.length in 3..8) {
                return Sender(digits, SenderKind.BUSINESS, null, original)
            }
            val local = when {
                digits.length == 10 -> digits
                digits.length == 11 && digits.startsWith("0") -> digits.substring(1)
                digits.length == 12 && digits.startsWith("91") -> digits.substring(2)
                else -> null
            }
            if (local != null && INDIAN_MOBILE.matches(local)) {
                return Sender(local, SenderKind.PERSON, null, original)
            }
            return Sender(if (plus) "+$digits" else digits, SenderKind.PERSON, null, original)
        }

        // Bare headers (e.g. HDFCBK) and anything else are businesses keyed by the upper-cased text.
        return Sender(text.uppercase(), SenderKind.BUSINESS, null, original)
    }
}
