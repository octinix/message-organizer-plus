package com.octinix.sms.ui.theme.designs

import androidx.annotation.StringRes
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.octinix.sms.ui.theme.AvatarColors
import com.octinix.sms.ui.theme.CardStyle
import com.octinix.sms.ui.theme.DefaultBankBrands
import com.octinix.sms.ui.theme.DefaultBankFallbacks
import com.octinix.sms.ui.theme.MoneySummaryVariant
import com.octinix.sms.ui.theme.OtpVariant
import com.octinix.sms.ui.theme.RowVariant
import com.octinix.sms.ui.theme.SmsDensity
import com.octinix.sms.ui.theme.SmsDesign
import com.octinix.sms.ui.theme.SupportedModes
import com.octinix.sms.ui.theme.TabsVariant
import com.octinix.sms.ui.theme.TopBarVariant
import com.octinix.sms.ui.theme.withFamily

/** Spec colour keys as 0xRRGGBB, in the order of the spec table. */
internal class Tokens(
    val bg: Long, val sf: Long, val sf2: Long, val tx: Long, val mu: Long, val ln: Long,
    val pr: Long, val onpr: Long, val prc: Long, val onprc: Long, val ac: Long, val cr: Long,
    val bin: Long, val bout: Long, val onbout: Long,
)

internal fun c(rgb: Long): Color = Color(0xFF000000 or rgb)

/** Avatar pairs as (background, text) 0xRRGGBB. */
internal fun pairs(vararg p: Pair<Int, Int>): List<AvatarColors> = p.map { AvatarColors(c(it.first.toLong()), c(it.second.toLong())) }

private fun Tokens.scheme(dark: Boolean): ColorScheme {
    val onAc = if (c(ac).luminance() > 0.4f) Color.Black else Color.White
    return if (dark) {
        darkColorScheme(
            primary = c(pr), onPrimary = c(onpr), primaryContainer = c(prc), onPrimaryContainer = c(onprc),
            secondaryContainer = c(prc), onSecondaryContainer = c(onprc),
            tertiary = c(ac), onTertiary = onAc,
            background = c(bg), onBackground = c(tx), surface = c(sf), onSurface = c(tx),
            surfaceVariant = c(sf2), onSurfaceVariant = c(mu), outline = c(mu), outlineVariant = c(ln),
            surfaceContainerLowest = c(bg), surfaceContainerLow = c(sf), surfaceContainer = c(sf2),
            surfaceContainerHigh = c(sf2), surfaceContainerHighest = c(sf2),
        )
    } else {
        lightColorScheme(
            primary = c(pr), onPrimary = c(onpr), primaryContainer = c(prc), onPrimaryContainer = c(onprc),
            secondaryContainer = c(prc), onSecondaryContainer = c(onprc),
            tertiary = c(ac), onTertiary = onAc,
            background = c(bg), onBackground = c(tx), surface = c(sf), onSurface = c(tx),
            surfaceVariant = c(sf2), onSurfaceVariant = c(mu), outline = c(mu), outlineVariant = c(ln),
            surfaceContainerLowest = c(bg), surfaceContainerLow = c(sf), surfaceContainer = c(sf2),
            surfaceContainerHigh = c(sf2), surfaceContainerHighest = c(sf2),
        )
    }
}

internal val MIN_POPUP_RADIUS = 4.dp
internal val MAX_POPUP_RADIUS = 8.dp

/** Builds a design from the spec table row. [dark] tokens are used for dark-capable designs, otherwise the single set is used for both. */
internal fun buildDesign(
    id: String,
    @StringRes nameRes: Int,
    light: Tokens?,
    dark: Tokens?,
    modes: SupportedModes,
    family: FontFamily,
    titleStyle: TextStyle,
    amountFamily: FontFamily,
    avatarPalette: List<AvatarColors>,
    avatarShape: Shape,
    cardRadius: Dp,
    chipRadius: Dp,
    pillChip: Boolean,
    bubbleRadius: Dp,
    density: SmsDensity = SmsDensity(16.dp, 10.dp),
    typography: Typography = Typography().withFamily(family),
    band: Color? = null,
    bandDark: Color? = null,
    simColors: List<Color> = emptyList(),
    otpAccent: Color,
    otpAccentDark: Color = otpAccent,
    cardStyle: CardStyle = CardStyle.FILLED,
    moneySummaryVariant: MoneySummaryVariant = MoneySummaryVariant.STANDARD,
    listAmountFamily: FontFamily = amountFamily,
    topBarVariant: TopBarVariant = TopBarVariant.STANDARD,
    tabsVariant: TabsVariant = TabsVariant.STANDARD,
    topBarRule: Boolean = false,
    tabCountAlways: Boolean = false,
    rowVariant: RowVariant = RowVariant.STANDARD,
    otpVariant: OtpVariant = OtpVariant.STANDARD,
): SmsDesign {
    val l = light ?: dark!!
    val d = dark ?: light!!
    val chip = if (pillChip) RoundedCornerShape(50) else RoundedCornerShape(chipRadius)
    val card = RoundedCornerShape(cardRadius)
    // Menus, snackbars and text fields read extraSmall. They keep a modest radius even when the design's chips are pills.
    val popup = RoundedCornerShape(chipRadius.coerceIn(MIN_POPUP_RADIUS, MAX_POPUP_RADIUS))
    return SmsDesign(
        id = id,
        nameRes = nameRes,
        lightColors = l.scheme(false),
        darkColors = d.scheme(true),
        typography = typography,
        shapes = Shapes(extraSmall = popup, small = chip, medium = card, large = card, extraLarge = card),
        density = density,
        supportedModes = modes,
        creditLight = c(l.cr),
        creditDark = c(d.cr),
        deliveredTick = c(l.onbout),
        deliveredTickDark = c(d.onbout),
        avatarPalette = avatarPalette,
        bankBrands = DefaultBankBrands,
        bankFallbacks = DefaultBankFallbacks,
        amountFamily = amountFamily,
        titleStyle = titleStyle,
        avatarShape = avatarShape,
        bubbleRadius = bubbleRadius,
        bubbleOutLight = c(l.bout),
        bubbleOutDark = c(d.bout),
        onBubbleOutLight = c(l.onbout),
        onBubbleOutDark = c(d.onbout),
        bubbleInLight = c(l.bin),
        bubbleInDark = c(d.bin),
        onBubbleInLight = c(l.tx),
        onBubbleInDark = c(d.tx),
        band = band,
        bandDark = bandDark ?: band,
        simColors = simColors,
        otpAccent = otpAccent,
        otpAccentDark = otpAccentDark,
        cardStyle = cardStyle,
        moneySummaryVariant = moneySummaryVariant,
        listAmountFamily = listAmountFamily,
        topBarVariant = topBarVariant,
        tabsVariant = tabsVariant,
        topBarRule = topBarRule,
        tabCountAlways = tabCountAlways,
        rowVariant = rowVariant,
        otpVariant = otpVariant,
    )
}
