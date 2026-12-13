package com.octinix.sms.core.classify

import com.octinix.sms.core.sender.SenderParser
import kotlin.test.Test
import kotlin.test.assertTrue

class FixtureSuiteTest {
    @Test fun screenshotFixturesClassifyAsExpected() {
        val text = javaClass.getResource("/fixtures/screenshots.tsv")!!.readText()
        val rows = text.lines().filter { it.isNotBlank() && !it.startsWith("#") }
        assertTrue(rows.size >= 30, "expected at least 30 fixture rows, got ${rows.size}")
        val failures = rows.mapNotNull { line ->
            val (address, body, expectedTab, expectedKey) = line.trimEnd('\r').split('\t')
            val sender = SenderParser.parse(address)
            val tab = Classifier.classify(sender, body).autoTab
            val problems = buildList {
                if (tab.name != expectedTab) add("tab was $tab, expected $expectedTab")
                if (sender.key != expectedKey.uppercase()) add("key was ${sender.key}, expected $expectedKey")
            }
            if (problems.isEmpty()) null else "$address | ${body.take(50)} -> ${problems.joinToString("; ")}"
        }
        assertTrue(failures.isEmpty(), "${failures.size} fixture rows wrong:\n" + failures.joinToString("\n"))
    }
}
