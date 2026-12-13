package com.octinix.sms.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.octinix.sms.data.DarkMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class DesignsTest {
    @Test fun unknownIdFallsBackToClassic() {
        assertSame(Designs.CLASSIC, Designs.byId("no-such-theme"))
        assertSame(Designs.CLASSIC, Designs.byId(null))
        assertSame(Designs.CLASSIC, Designs.byId("classic"))
    }

    @Test fun allTenThemesAfterClassic() {
        assertEquals(
            listOf("classic", "tonal", "passbook", "swiss", "oled", "marigold", "bento", "clay", "dense", "gallery", "receipt"),
            Designs.all.map { it.id },
        )
        assertSame(Designs.CLASSIC, Designs.all.first())
    }

    private fun modesOf(d: SmsDesign) = when (d.supportedModes) {
        SupportedModes.LIGHT_AND_DARK -> listOf(false, true)
        SupportedModes.LIGHT_ONLY -> listOf(false)
        SupportedModes.DARK_ONLY -> listOf(true)
    }

    @Test fun textIsReadable() {
        for (d in Designs.all) {
            for (dark in modesOf(d)) {
                val c = d.colors(dark)
                val tag = "${d.id} dark=$dark"
                assertTrue("$tag surface", contrast(c.onSurface, c.surface) >= 4.5f)
                assertTrue("$tag background", contrast(c.onBackground, c.background) >= 4.5f)
                assertTrue("$tag primaryContainer", contrast(c.onPrimaryContainer, c.primaryContainer) >= 4.5f)
                assertTrue("$tag onPrimary on primary", contrast(c.onPrimary, c.primary) >= 4.5f)
                assertTrue("$tag primary on background", contrast(c.primary, c.background) >= 4.5f)
                assertTrue("$tag primary on surface", contrast(c.primary, c.surface) >= 4.5f)
                // Classic keeps Material's own scheme and must not change, so the new muted and credit checks cover the ten themes.
                if (d.id != "classic") for ((name, bg) in listOf("background" to c.background, "surface" to c.surface, "container" to c.surfaceContainer)) {
                    assertTrue("$tag muted on $name", contrast(c.onSurfaceVariant, bg) >= 4.5f)
                    assertTrue("$tag credit on $name", contrast(d.credit(dark), bg) >= 4.5f)
                }
                assertTrue("$tag outgoing bubble", contrast(d.onBubbleOut(dark), d.bubbleOut(dark)) >= 4.5f)
                assertTrue("$tag incoming bubble", contrast(d.onBubbleIn(dark), d.bubbleIn(dark)) >= 4.5f)
            }
        }
    }

    @Test fun popupShapesAreNeverPills() {
        val size = androidx.compose.ui.geometry.Size(1000f, 1000f)
        val density = androidx.compose.ui.unit.Density(1f)
        for (d in Designs.all) {
            val s = d.shapes.extraSmall as androidx.compose.foundation.shape.CornerBasedShape
            for (corner in listOf(s.topStart, s.topEnd, s.bottomStart, s.bottomEnd)) {
                assertTrue("${d.id} extraSmall corner", corner.toPx(size, density) <= 12f)
            }
        }
    }

    @Test fun barContentReadsOnItsBar() {
        for (d in Designs.all) for (dark in modesOf(d)) {
            val c = d.colors(dark)
            val bar = if (d.topBarVariant == TopBarVariant.BAND) d.band(dark) ?: c.primary else c.background
            val fg = if (d.topBarVariant == TopBarVariant.BAND) c.onPrimary else c.onBackground
            assertTrue("${d.id} bar text and icons", contrast(fg, bar) >= 4.5f)
            // A text action (Show/Hide) is drawn in the primary colour on every bar except the band, where it takes the band's content colour.
            if (d.topBarVariant != TopBarVariant.BAND) assertTrue("${d.id} bar action", contrast(c.primary, bar) >= 4.5f)
        }
    }

    @Test fun notificationColoursReadOnTheShadeInEveryMode() {
        // Resource colours from values/colors.xml and values-night/colors.xml.
        val fallback = mapOf(
            false to (Color(0xFF2E7D32) to Color(0xFF1B6B5A)),
            true to (Color(0xFF5BD27A) to Color(0xFF8AD6C0)),
        )
        for (d in Designs.all) for (night in listOf(false, true)) {
            val (fbCredit, fbAccent) = fallback.getValue(night)
            val shade = if (night) NotificationShadeDark else NotificationShadeLight
            val credit = notificationColor(d.credit(night), d.hasMode(night), fbCredit, night)
            val accent = notificationColor(d.colors(night).primary, d.hasMode(night), fbAccent, night)
            assertTrue("${d.id} night=$night credit", contrast(credit, shade) >= 4.5f)
            assertTrue("${d.id} night=$night accent", contrast(accent, shade) >= 4.5f)
        }
    }

    @Test fun modesMatchSpec() {
        assertEquals(SupportedModes.DARK_ONLY, Designs.OLED.supportedModes)
        assertEquals(SupportedModes.DARK_ONLY, Designs.DENSE.supportedModes)
        assertEquals(SupportedModes.LIGHT_AND_DARK, Designs.CLASSIC.supportedModes)
        assertEquals(SupportedModes.LIGHT_AND_DARK, Designs.TONAL.supportedModes)
        for (d in listOf(Designs.PASSBOOK, Designs.SWISS, Designs.MARIGOLD, Designs.BENTO, Designs.CLAY, Designs.GALLERY, Designs.RECEIPT)) {
            assertEquals(d.id, SupportedModes.LIGHT_AND_DARK, d.supportedModes)
        }
    }

    @Test fun darkVersionsKeepTheirIdentity() {
        // Debits stay red, credits green-ish, and each theme's dark surface is actually dark.
        for (d in listOf(Designs.PASSBOOK, Designs.SWISS, Designs.MARIGOLD, Designs.BENTO, Designs.CLAY, Designs.GALLERY, Designs.RECEIPT)) {
            assertTrue("${d.id} dark surface", d.darkColors.background.luminance() < 0.05f)
            assertTrue("${d.id} dark differs from light", d.darkColors.background != d.lightColors.background)
            assertTrue("${d.id} dark credit green", d.credit(true).let { it.green > it.red && it.green > it.blue })
        }
        assertEquals(Color(0xFF000000), Designs.SWISS.darkColors.background)
    }

    @Test fun variantsMatchSpec() {
        val expected = mapOf(
            "classic" to (CardStyle.FILLED to MoneySummaryVariant.STANDARD),
            "tonal" to (CardStyle.FILLED to MoneySummaryVariant.CARD),
            "passbook" to (CardStyle.OUTLINED to MoneySummaryVariant.LEDGER),
            "swiss" to (CardStyle.RULE to MoneySummaryVariant.BIG),
            "oled" to (CardStyle.OUTLINED to MoneySummaryVariant.GLOW),
            "marigold" to (CardStyle.FILLED to MoneySummaryVariant.BAND),
            "bento" to (CardStyle.FILLED to MoneySummaryVariant.CARD),
            "clay" to (CardStyle.CLAY to MoneySummaryVariant.CARD),
            "dense" to (CardStyle.OUTLINED to MoneySummaryVariant.CARD),
            "gallery" to (CardStyle.FILLED to MoneySummaryVariant.STANDARD),
            "receipt" to (CardStyle.DASHED to MoneySummaryVariant.RECEIPT),
        )
        for (d in Designs.all) {
            assertEquals(d.id, expected.getValue(d.id), d.cardStyle to d.moneySummaryVariant)
        }
        val bars = mapOf(
            "classic" to (TopBarVariant.STANDARD to TabsVariant.STANDARD),
            "tonal" to (TopBarVariant.LARGE to TabsVariant.CHIPS),
            "passbook" to (TopBarVariant.LARGE to TabsVariant.UNDERLINE),
            "swiss" to (TopBarVariant.LARGE to TabsVariant.TEXT),
            "oled" to (TopBarVariant.SEARCH to TabsVariant.SEGMENTED),
            "marigold" to (TopBarVariant.BAND to TabsVariant.PILLS),
            "bento" to (TopBarVariant.LARGE to TabsVariant.TILES),
            "clay" to (TopBarVariant.LARGE to TabsVariant.SEGMENTED),
            "dense" to (TopBarVariant.STANDARD to TabsVariant.UNDERLINE),
            "gallery" to (TopBarVariant.LARGE to TabsVariant.OUTLINE),
            "receipt" to (TopBarVariant.STANDARD to TabsVariant.CHIPS),
        )
        for (d in Designs.all) {
            assertEquals(d.id, bars.getValue(d.id), d.topBarVariant to d.tabsVariant)
        }
    }

    @Test fun rowAndOtpVariantsMatchSpec() {
        val rowOtp = mapOf(
            "classic" to (RowVariant.STANDARD to OtpVariant.STANDARD),
            "tonal" to (RowVariant.STANDARD to OtpVariant.CARD),
            "passbook" to (RowVariant.LEDGER to OtpVariant.STAMP),
            "swiss" to (RowVariant.BIG to OtpVariant.BIG),
            "oled" to (RowVariant.STANDARD to OtpVariant.BIG),
            "marigold" to (RowVariant.STANDARD to OtpVariant.CARD),
            "bento" to (RowVariant.STANDARD to OtpVariant.CARD),
            "clay" to (RowVariant.CARD to OtpVariant.CARD),
            "dense" to (RowVariant.DENSE to OtpVariant.CARD),
            "gallery" to (RowVariant.STANDARD to OtpVariant.CARD),
            "receipt" to (RowVariant.STANDARD to OtpVariant.TICKET),
        )
        for (d in Designs.all) {
            assertEquals(d.id, rowOtp.getValue(d.id), d.rowVariant to d.otpVariant)
        }
    }

    @Test fun barFlagsMatchSpec() {
        assertEquals(true, Designs.PASSBOOK.topBarRule)
        assertEquals(true, Designs.DENSE.tabCountAlways)
        assertEquals(false, Designs.CLASSIC.topBarRule)
        assertEquals(false, Designs.CLASSIC.tabCountAlways)
    }

    @Test fun tokensMatchSpec() {
        assertEquals(Color(0xFF1F3A8A), Designs.PASSBOOK.lightColors.primary)
        assertEquals(Color(0xFF000000), Designs.OLED.darkColors.background)
        assertEquals(Color(0xFF23205C), Designs.MARIGOLD.band(false))
        assertEquals(listOf(Color(0xFF5B9BFF), Color(0xFFFF7A9C)), Designs.DENSE.simColors)
        assertEquals(RoundedCornerShape(2.dp), Designs.SWISS.avatarShape)
        assertEquals(AvatarColors(Color(0xFFDCE5F7), Color(0xFF1F3A8A)), Designs.PASSBOOK.avatarColor("x"))
    }

    @Test fun classicKeepsItsLook() {
        val d = Designs.CLASSIC
        assertEquals(d.lightColors.primaryContainer, d.bubbleOut(false))
        assertEquals(d.darkColors.primaryContainer, d.bubbleOut(true))
        assertEquals(Color(0xFFE3EBE8), d.bubbleIn(false))
        assertEquals(Color(0xFF27322F), d.bubbleIn(true))
        assertTrue(d.avatarPalette.all { it.text == Color.White })
        assertEquals(androidx.compose.material3.Typography().titleLarge, d.titleStyle)
    }

    @Test fun bankColoursUseBrandThenFallback() {
        val d = Designs.CLASSIC
        assertEquals(d.bankColor("Federal Bank"), d.bankColor("federal bank"))
        assertTrue(d.bankColor("IDFC FIRST Bank") != d.bankColor("Federal Bank"))
        assertTrue(d.bankColor("Some Other Bank") in d.bankFallbacks)
        assertEquals(d.bankColor("Some Other Bank"), d.bankColor("Some Other Bank"))
    }

    @Test fun noColorLiteralsOutsideTheme() {
        val root = listOf("src/main/kotlin", "app/src/main/kotlin").map(::File).first { it.isDirectory }
        val offenders = root.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .filter { !it.invariantSeparatorsPath.contains("/ui/theme/") }
            .filter { it.readText().contains("Color(0x") }
            .map { it.name }
            .toList()
        assertTrue("Color(0x literals outside ui/theme: $offenders", offenders.isEmpty())
    }

    @Test fun darkResolutionFollowsChoiceAndSupportedModes() {
        val both = SupportedModes.LIGHT_AND_DARK
        assertTrue(resolveDark(DarkMode.SYSTEM, both, true))
        assertFalse(resolveDark(DarkMode.SYSTEM, both, false))
        assertFalse(resolveDark(DarkMode.LIGHT, both, true))
        assertTrue(resolveDark(DarkMode.DARK, both, false))
        for (m in DarkMode.entries) {
            assertTrue(resolveDark(m, SupportedModes.DARK_ONLY, false))
            assertFalse(resolveDark(m, SupportedModes.LIGHT_ONLY, true))
        }
    }

    @Test fun creditIsGreenInTheShadeForEveryDesign() {
        val fallbacks = mapOf(false to Color(0xFF2E7D32), true to Color(0xFF5BD27A))
        for (d in Designs.all) for (shadeDark in listOf(false, true)) {
            val c = notificationColor(d.credit(shadeDark), d.hasMode(shadeDark), fallbacks.getValue(shadeDark), shadeDark)
            assertTrue("${d.id} dark=$shadeDark $c", c.green > c.red && c.green > c.blue)
        }
    }
}
