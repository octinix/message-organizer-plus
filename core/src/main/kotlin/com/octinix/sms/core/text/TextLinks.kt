package com.octinix.sms.core.text

enum class LinkType { URL, PHONE, AMOUNT }

data class LinkSpan(val start: Int, val end: Int, val type: LinkType, val value: String)

object TextLinks {
    private val url = Regex("""(?:https?://|www\.)\S+""", RegexOption.IGNORE_CASE)
    private val amount = Regex("""(?<![A-Za-z])(?:Rs\.?|INR|\u20B9)\s?\d+(?:,\d+)*(?:\.\d+)?""", RegexOption.IGNORE_CASE)
    private val phone = Regex("""(?<!\d)(?:(?:\+91[\s-]?)?[6-9]\d{9}|1[89]00[\s-]?\d{3}[\s-]?\d{3,4})(?!\d)""")
    private const val TRAILING = ".,;:!?)]}'\""

    fun find(text: String): List<LinkSpan> {
        val spans = mutableListOf<LinkSpan>()
        fun add(start: Int, end: Int, type: LinkType, value: String) {
            if (end > start && spans.none { start < it.end && it.start < end }) {
                spans += LinkSpan(start, end, type, value)
            }
        }
        for (m in url.findAll(text)) {
            val raw = m.value.trimEnd { it in TRAILING }
            val value = if (raw.startsWith("www.", ignoreCase = true)) "https://$raw" else raw
            add(m.range.first, m.range.first + raw.length, LinkType.URL, value)
        }
        for (m in amount.findAll(text)) add(m.range.first, m.range.last + 1, LinkType.AMOUNT, m.value)
        for (m in phone.findAll(text)) {
            add(m.range.first, m.range.last + 1, LinkType.PHONE, m.value.filter { it.isDigit() })
        }
        return spans.sortedBy { it.start }
    }
}
