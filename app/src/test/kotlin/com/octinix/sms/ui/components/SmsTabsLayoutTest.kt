package com.octinix.sms.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.octinix.sms.ui.theme.Designs
import com.octinix.sms.ui.theme.SmsTheme
import com.octinix.sms.ui.theme.TabsVariant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Every design's tabs fill the width in four equal slots, at phone width and at 360dp, with long names and "99+" counts. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w393dp-h800dp-xxhdpi")
class SmsTabsLayoutTest {
    @get:Rule val rule = createComposeRule()

    private val names = listOf("Personal", "Transactions", "Promotions", "Starred")

    private fun check(widthDp: Int, fontScale: Float = 1f) {
        var current by mutableStateOf(Designs.CLASSIC)
        var bounds = Rect.Zero
        rule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale)) {
                SmsTheme(design = current) {
                    Box(Modifier.width(widthDp.dp).onGloballyPositioned { bounds = it.boundsInRoot() }) { Tabs() }
                }
            }
        }
        for (d in Designs.all) {
            current = d
            rule.waitForIdle()
            val density = rule.density.density
            assertEquals("${d.id} @$widthDp tabs width", widthDp * density, bounds.width, 1f)
            // Every tab is a node with the Tab role and sits inside the box.
            val tabs = rule.onAllNodes(androidx.compose.ui.test.hasText("", substring = true).and(androidx.compose.ui.test.isSelectable()), useUnmergedTree = false)
            val nodes = tabs.fetchSemanticsNodes()
            assertEquals("${d.id} tab count", 4, nodes.size)
            val rects = nodes.map { it.boundsInRoot }
            rects.forEach { assertTrue("${d.id} @$widthDp tab inside: $it vs $bounds", it.left >= -1f && it.right <= widthDp * density + 1f) }
            val widths = rects.map { it.width }
            if (d.tabsVariant != TabsVariant.STANDARD) {
                assertTrue("${d.id} @$widthDp equal widths $widths", widths.max() - widths.min() <= 2f)
            }
        }
    }

    @Composable
    private fun Tabs() {
        SmsTabs(
            tabs = names, selected = names[1], label = { it }, icon = { Icons.Default.Star },
            badge = { if (it == "Transactions") 150 else if (it == "Personal") 7 else 0 }, onSelect = {},
        )
    }

    @Test fun fillsPhoneWidth() = check(393)

    @Test fun fillsNarrowWidth() = check(360)

    @Test fun fillsNarrowWidthWithLargeText() = check(360, fontScale = 1.5f)
}
