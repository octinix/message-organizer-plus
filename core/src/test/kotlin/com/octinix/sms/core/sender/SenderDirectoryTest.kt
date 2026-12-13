package com.octinix.sms.core.sender

import com.octinix.sms.core.sender.SenderCategory.BANK
import com.octinix.sms.core.sender.SenderCategory.CARD
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SenderDirectoryTest {
    private val dir = SenderDirectory.bundled()

    @Test fun seededScreenshotSenders() {
        val seeded = listOf("IDFCFB","FEDBNK","FEDSCP","GSTIND","AIRTEL","IRCTCI","IRSMSA","UPPCLT","BLUDRT","DTDCRD",
            "CIBILP","PNBHFL","ICICIT","PYTMPS","LZYPAY","SBYONO","SBICRD","TRAIND","BSNLUE","CDSLTX","LINKIO","57575022")
        assertEquals(emptyList(), seeded.filter { dir.lookup(it) == null })
    }

    @Test fun namesAndCategories() {
        assertEquals(DirectoryEntry("IDFCFB", "IDFC FIRST Bank", BANK), dir.lookup("IDFCFB"))
        assertEquals("Federal Bank", dir.lookup("FEDBNK")!!.name)
        assertEquals(CARD, dir.lookup("FEDSCP")!!.category)
        assertEquals("Amazon", dir.lookup("57575022")!!.name)
    }

    @Test fun lookupIsCaseInsensitive() { assertEquals("IRCTC", dir.lookup("irctci")!!.name) }

    @Test fun unknownKeyIsNull() { assertNull(dir.lookup("ARWINF")) }

    @Test fun bundledFileHasNoDuplicateKeys() {
        val keys = javaClass.getResource("/sender-directory.tsv")!!.readText().lines()
            .filter { it.isNotBlank() && !it.startsWith("#") }.map { it.substringBefore('\t') }
        assertEquals(keys.size, keys.toSet().size)
    }
}
