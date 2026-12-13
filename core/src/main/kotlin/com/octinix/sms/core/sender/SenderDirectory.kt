package com.octinix.sms.core.sender

enum class SenderCategory { BANK, CARD, FINANCE, TELECOM, TRAVEL, GOVERNMENT, UTILITY, DELIVERY, SHOPPING, OTHER }

data class DirectoryEntry(val key: String, val name: String, val category: SenderCategory)

class SenderDirectory(entries: List<DirectoryEntry>) {
    private val byKey: Map<String, DirectoryEntry> = entries.associateBy { it.key.uppercase() }

    fun lookup(key: String): DirectoryEntry? = byKey[key.uppercase()]

    /** Upper-case keys of every entry in one of [categories]. */
    fun keysIn(vararg categories: SenderCategory): List<String> =
        byKey.values.filter { it.category in categories }.map { it.key.uppercase() }

    companion object {
        private val bundled: SenderDirectory by lazy {
            val text = SenderDirectory::class.java.getResource("/sender-directory.tsv")!!.readText()
            SenderDirectory(parse(text))
        }

        fun bundled(): SenderDirectory = bundled

        private fun parse(text: String): List<DirectoryEntry> =
            text.lines()
                .filter { it.isNotBlank() && !it.startsWith("#") }
                .map { line ->
                    val (key, name, category) = line.trimEnd('\r').split('\t')
                    DirectoryEntry(key.uppercase(), name, SenderCategory.valueOf(category))
                }
    }
}
