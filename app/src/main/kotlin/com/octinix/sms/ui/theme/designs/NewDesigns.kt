package com.octinix.sms.ui.theme.designs

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.octinix.sms.R
import com.octinix.sms.ui.theme.CardStyle
import com.octinix.sms.ui.theme.Fonts
import com.octinix.sms.ui.theme.MoneySummaryVariant
import com.octinix.sms.ui.theme.OtpVariant
import com.octinix.sms.ui.theme.RowVariant
import com.octinix.sms.ui.theme.SmsDensity
import com.octinix.sms.ui.theme.SupportedModes
import com.octinix.sms.ui.theme.TabsVariant
import com.octinix.sms.ui.theme.TopBarVariant
import com.octinix.sms.ui.theme.withFamily

// Values below are the mockup tokens from the themes design.

private fun title(family: FontFamily, size: Int, weight: FontWeight) =
    TextStyle(fontFamily = family, fontSize = size.sp, lineHeight = (size + 6).sp, fontWeight = weight)

private val TonalLight = Tokens(
    0xF5FAF7, 0xFFFFFF, 0xE4EFEA, 0x161D1A, 0x56635E, 0xDAE5E0, 0x1B6B5A, 0xFFFFFF, 0xB4EFDC, 0x00201A, 0x1B6B5A, 0x2C7830,
    0xE4EFEA, 0x1B6B5A, 0xFFFFFF,
)

/** Dark side of Tonal: Classic's dark roles, retuned to the Tonal surfaces. */
private val TonalDark = Tokens(
    0x0F1513, 0x161D1A, 0x232B28, 0xE1E8E4, 0x9BA8A2, 0x2F3A36, 0x8AD6C0, 0x00382D, 0x005142, 0xA6F2DC, 0x8AD6C0, 0x5BD27A,
    0x232B28, 0x005142, 0xA6F2DC,
)

internal val TonalDesign = buildDesign(
    id = "tonal", nameRes = R.string.theme_tonal, light = TonalLight, dark = TonalDark, modes = SupportedModes.LIGHT_AND_DARK,
    family = FontFamily.Default, titleStyle = TextStyle(fontSize = 34.sp, lineHeight = 40.sp, fontWeight = FontWeight.Normal),
    amountFamily = FontFamily.Default,
    avatarPalette = pairs(
        0xB4EFDC to 0x00382D, 0xCDE5FF to 0x003355, 0xFFDDB3 to 0x4A2800, 0xE8DEF8 to 0x2D2050, 0xFFD8E4 to 0x4A1029,
    ),
    avatarShape = CircleShape, cardRadius = 24.dp, chipRadius = 10.dp, pillChip = false, bubbleRadius = 20.dp,
    typography = Typography(),
    otpAccent = c(0x1B6B5A),
    cardStyle = CardStyle.FILLED, moneySummaryVariant = MoneySummaryVariant.CARD,
    topBarVariant = TopBarVariant.LARGE, tabsVariant = TabsVariant.CHIPS,
    rowVariant = RowVariant.STANDARD, otpVariant = OtpVariant.CARD,
)

internal val PassbookDesign = buildDesign(
    id = "passbook", nameRes = R.string.theme_passbook,
    light = Tokens(
        0xF3F6FA, 0xFFFFFF, 0xE6ECF5, 0x1A2747, 0x55627F, 0xC8D2E2, 0x1F3A8A, 0xFFFFFF, 0xDCE5F7, 0x0E1F52, 0xB3261E, 0x1D7845,
        0xFFFFFF, 0x1F3A8A, 0xFFFFFF,
    ),
    dark = Tokens(
        0x0E1424, 0x172036, 0x1F2A45, 0xE6ECF8, 0xA3B0CC, 0x2E3B5C, 0x9DB5FF, 0x0B1A4D, 0x22336E, 0xDCE5F7, 0xFF8A80, 0x5BD39A,
        0x1F2A45, 0x2A3F8F, 0xFFFFFF,
    ),
    modes = SupportedModes.LIGHT_AND_DARK,
    family = Fonts.PlexSans, titleStyle = title(Fonts.PlexSans, 22, FontWeight.SemiBold), amountFamily = Fonts.PlexMono,
    avatarPalette = pairs(0xDCE5F7 to 0x1F3A8A),
    avatarShape = RoundedCornerShape(6.dp), cardRadius = 6.dp, chipRadius = 4.dp, pillChip = false, bubbleRadius = 6.dp,
    otpAccent = c(0xB3261E),
    otpAccentDark = c(0xFF8A80),
    cardStyle = CardStyle.OUTLINED, moneySummaryVariant = MoneySummaryVariant.LEDGER,
    topBarVariant = TopBarVariant.LARGE, tabsVariant = TabsVariant.UNDERLINE, topBarRule = true,
    rowVariant = RowVariant.LEDGER, otpVariant = OtpVariant.STAMP,
)

internal val SwissDesign = buildDesign(
    id = "swiss", nameRes = R.string.theme_swiss,
    light = Tokens(
        0xFFFFFF, 0xFFFFFF, 0xF2F2F2, 0x000000, 0x5E5E5E, 0x000000, 0x000000, 0xFFFFFF, 0xF2F2F2, 0x000000, 0x000000, 0x0A7B4F,
        0xF2F2F2, 0x000000, 0xFFFFFF,
    ),
    dark = Tokens(
        0x000000, 0x0D0D0D, 0x1A1A1A, 0xFFFFFF, 0xB5B5B5, 0xFFFFFF, 0xFFFFFF, 0x000000, 0x1A1A1A, 0xFFFFFF, 0xFF4D4D, 0x4FD18B,
        0x1A1A1A, 0xFFFFFF, 0x000000,
    ),
    modes = SupportedModes.LIGHT_AND_DARK,
    family = Fonts.Archivo, titleStyle = title(Fonts.Archivo, 40, FontWeight.ExtraBold), amountFamily = Fonts.Archivo,
    avatarPalette = pairs(0x000000 to 0xFFFFFF),
    avatarShape = RoundedCornerShape(2.dp), cardRadius = 2.dp, chipRadius = 2.dp, pillChip = false, bubbleRadius = 2.dp,
    otpAccent = c(0x000000),
    otpAccentDark = c(0xFFFFFF),
    cardStyle = CardStyle.RULE, moneySummaryVariant = MoneySummaryVariant.BIG,
    topBarVariant = TopBarVariant.LARGE, tabsVariant = TabsVariant.TEXT,
    rowVariant = RowVariant.BIG, otpVariant = OtpVariant.BIG,
)

internal val OledDesign = buildDesign(
    id = "oled", nameRes = R.string.theme_oled,
    light = null,
    dark = Tokens(
        0x000000, 0x0F1514, 0x18201E, 0xE7EEEB, 0x93A19C, 0x202B28, 0x8AD6C0, 0x00382D, 0x123A31, 0xA6F2DC, 0xF2B84B, 0x5BD27A,
        0x18201E, 0x123A31, 0xD5F7EC,
    ),
    modes = SupportedModes.DARK_ONLY,
    family = Fonts.Manrope, titleStyle = title(Fonts.Manrope, 22, FontWeight.SemiBold), amountFamily = Fonts.Manrope,
    avatarPalette = pairs(0x123A31 to 0xA6F2DC, 0x1E2A44 to 0xB9CCFF, 0x3A2C12 to 0xF2CF8B, 0x33203A to 0xE6C2F2),
    avatarShape = CircleShape, cardRadius = 24.dp, chipRadius = 0.dp, pillChip = true, bubbleRadius = 22.dp,
    otpAccent = c(0xF2B84B),
    cardStyle = CardStyle.OUTLINED, moneySummaryVariant = MoneySummaryVariant.GLOW,
    topBarVariant = TopBarVariant.SEARCH, tabsVariant = TabsVariant.SEGMENTED,
    rowVariant = RowVariant.STANDARD, otpVariant = OtpVariant.BIG,
)

internal val MarigoldDesign = buildDesign(
    id = "marigold", nameRes = R.string.theme_marigold,
    light = Tokens(
        0xFFFFFF, 0xFFFFFF, 0xFFF3D6, 0x1D1A3A, 0x5D5978, 0xECE7F1, 0x2B2770, 0xFFFFFF, 0xFFE2A0, 0x3A2600, 0xF4A300, 0x1F7A4D,
        0xF3F1F8, 0x2B2770, 0xFFFFFF,
    ),
    dark = Tokens(
        0x16120B, 0x211A10, 0x2D2315, 0xF5EBD9, 0xBFAE92, 0x3A2E1C, 0xFFB938, 0x2B1A00, 0x4A3410, 0xFFE2A0, 0x3A2400, 0x5BD39A,
        0x2D2315, 0xFFB938, 0x2B1A00,
    ),
    modes = SupportedModes.LIGHT_AND_DARK,
    family = Fonts.Mukta, titleStyle = title(Fonts.Mukta, 22, FontWeight.SemiBold), amountFamily = Fonts.Mukta,
    avatarPalette = pairs(0xFFE2A0 to 0x5A3A00, 0xDCD8FF to 0x23205C, 0xFFD5C2 to 0x6A2400, 0xCFEBDD to 0x0E4A2E),
    avatarShape = RoundedCornerShape(14.dp), cardRadius = 16.dp, chipRadius = 0.dp, pillChip = true, bubbleRadius = 18.dp,
    band = c(0x23205C),
    otpAccent = c(0x2B2770),
    bandDark = c(0xFFB938), otpAccentDark = c(0xFFB938),
    cardStyle = CardStyle.FILLED, moneySummaryVariant = MoneySummaryVariant.BAND,
    topBarVariant = TopBarVariant.BAND, tabsVariant = TabsVariant.PILLS,
    rowVariant = RowVariant.STANDARD, otpVariant = OtpVariant.CARD,
)

internal val BentoDesign = buildDesign(
    id = "bento", nameRes = R.string.theme_bento,
    light = Tokens(
        0xECEEF4, 0xFFFFFF, 0xE3E1FA, 0x17162B, 0x5F5E78, 0xE6E7EF, 0x5B4BDB, 0xFFFFFF, 0xE3E1FA, 0x231A6E, 0x5B4BDB, 0x117343,
        0xFFFFFF, 0x5B4BDB, 0xFFFFFF,
    ),
    dark = Tokens(
        0x0F0F1A, 0x1A1A2C, 0x24243C, 0xECEBFA, 0xA9A8C4, 0x2B2B44, 0xB0A8FF, 0x1C1459, 0x3A2FA0, 0xE3E1FA, 0xB0A8FF, 0x5BD39A,
        0x24243C, 0x5B4BDB, 0xFFFFFF,
    ),
    modes = SupportedModes.LIGHT_AND_DARK,
    family = Fonts.JakartaSans, titleStyle = title(Fonts.JakartaSans, 28, FontWeight.Bold), amountFamily = Fonts.JakartaSans,
    avatarPalette = pairs(0xE3E1FA to 0x231A6E, 0xD7F0E4 to 0x0B4A2C, 0xFFE6D1 to 0x5A2B00, 0xDDEBFF to 0x0F2E66),
    avatarShape = CircleShape, cardRadius = 22.dp, chipRadius = 14.dp, pillChip = false, bubbleRadius = 20.dp,
    otpAccent = c(0x5B4BDB),
    otpAccentDark = c(0xB0A8FF),
    cardStyle = CardStyle.FILLED, moneySummaryVariant = MoneySummaryVariant.CARD,
    topBarVariant = TopBarVariant.LARGE, tabsVariant = TabsVariant.TILES,
    rowVariant = RowVariant.STANDARD, otpVariant = OtpVariant.CARD,
)

internal val ClayDesign = buildDesign(
    id = "clay", nameRes = R.string.theme_clay,
    light = Tokens(
        0xE4F1EC, 0xF6FBF9, 0xD4EAE1, 0x1E3A33, 0x516A61, 0xCFE3DB, 0x237560, 0xFFFFFF, 0xC9EBDD, 0x0F3A2E, 0x6F5FE0, 0x247247,
        0xF6FBF9, 0x2B836C, 0xFFFFFF,
    ),
    dark = Tokens(
        0x131C19, 0x1B2824, 0x253630, 0xDDEEE7, 0x9DB5AC, 0x2C3F38, 0x7FD4BC, 0x06302A, 0x1F5446, 0xC9EBDD, 0xA79CFF, 0x5BD39A,
        0x1B2824, 0x2B836C, 0xFFFFFF,
    ),
    modes = SupportedModes.LIGHT_AND_DARK,
    family = Fonts.Nunito, titleStyle = title(Fonts.Nunito, 30, FontWeight.Bold), amountFamily = Fonts.Nunito,
    typography = Typography().withFamily(Fonts.Nunito, bodyWeight = FontWeight.SemiBold, nameWeight = FontWeight.ExtraBold),
    avatarPalette = pairs(0xFFE1C9 to 0x6A3510, 0xE3DCFF to 0x3A2C8A, 0xCDEFFF to 0x0F4766, 0xFFD6E2 to 0x6E1D3A),
    avatarShape = RoundedCornerShape(40), cardRadius = 28.dp, chipRadius = 0.dp, pillChip = true, bubbleRadius = 24.dp,
    otpAccent = c(0x237560),
    otpAccentDark = c(0x7FD4BC),
    cardStyle = CardStyle.CLAY, moneySummaryVariant = MoneySummaryVariant.CARD,
    topBarVariant = TopBarVariant.LARGE, tabsVariant = TabsVariant.SEGMENTED,
    rowVariant = RowVariant.CARD, otpVariant = OtpVariant.CARD,
)

internal val DenseDesign = buildDesign(
    id = "dense", nameRes = R.string.theme_dense,
    light = null,
    dark = Tokens(
        0x12161C, 0x1A2029, 0x222A35, 0xE4E8EE, 0x929CAB, 0x262E3A, 0x7FB2FF, 0x0A1E3D, 0x1F3354, 0xCFE0FF, 0xFFC857, 0x4FD18B,
        0x222A35, 0x1F3354, 0xDCE8FF,
    ),
    modes = SupportedModes.DARK_ONLY,
    family = Fonts.SpaceGrotesk, titleStyle = title(Fonts.SpaceGrotesk, 20, FontWeight.Medium), amountFamily = Fonts.SpaceGrotesk,
    avatarPalette = pairs(0x1F3354 to 0xCFE0FF, 0x3A1F2A to 0xFFC9D7, 0x2A3320 to 0xD6F2B0),
    avatarShape = RoundedCornerShape(8.dp), cardRadius = 10.dp, chipRadius = 6.dp, pillChip = false, bubbleRadius = 12.dp,
    density = SmsDensity(12.dp, 6.dp),
    simColors = listOf(c(0x5B9BFF), c(0xFF7A9C)),
    otpAccent = c(0xFFC857),
    cardStyle = CardStyle.OUTLINED, moneySummaryVariant = MoneySummaryVariant.CARD,
    topBarVariant = TopBarVariant.STANDARD, tabsVariant = TabsVariant.UNDERLINE, tabCountAlways = true,
    rowVariant = RowVariant.DENSE, otpVariant = OtpVariant.CARD,
)

internal val GalleryDesign = buildDesign(
    id = "gallery", nameRes = R.string.theme_gallery,
    light = Tokens(
        0xEDF0F2, 0xFFFFFF, 0xE1E7E9, 0x14201B, 0x56625D, 0xD2D9DC, 0x1E4D3A, 0xFFFFFF, 0xD0E4D9, 0x0C2A1E, 0x1E4D3A, 0x277348,
        0xFFFFFF, 0x1E4D3A, 0xFFFFFF,
    ),
    dark = Tokens(
        0x101412, 0x181D1B, 0x222826, 0xE8ECEA, 0xA0A9A5, 0x2F3734, 0x8FCBAA, 0x0A2A1B, 0x24503C, 0xD0E4D9, 0x8FCBAA, 0x5BD39A,
        0x181D1B, 0x2F6B50, 0xFFFFFF,
    ),
    modes = SupportedModes.LIGHT_AND_DARK,
    family = Fonts.Inter, titleStyle = title(Fonts.FrauncesDisplay, 24, FontWeight.Medium), amountFamily = Fonts.FrauncesDisplay,
    avatarPalette = pairs(0xD0E4D9 to 0x0C2A1E, 0xE6DCCB to 0x3D2E12, 0xD5DCEC to 0x1A2A4F),
    avatarShape = CircleShape, cardRadius = 18.dp, chipRadius = 0.dp, pillChip = true, bubbleRadius = 18.dp,
    density = SmsDensity(20.dp, 14.dp),
    otpAccent = c(0x1E4D3A),
    otpAccentDark = c(0x8FCBAA),
    cardStyle = CardStyle.FILLED, moneySummaryVariant = MoneySummaryVariant.STANDARD,
    topBarVariant = TopBarVariant.LARGE, tabsVariant = TabsVariant.OUTLINE,
    listAmountFamily = Fonts.Inter,
    rowVariant = RowVariant.STANDARD, otpVariant = OtpVariant.CARD,
)

internal val ReceiptDesign = buildDesign(
    id = "receipt", nameRes = R.string.theme_receipt,
    light = Tokens(
        0xE8EBEF, 0xFFFFFF, 0xF1F3F6, 0x1B1F24, 0x5C636D, 0xD3D8DF, 0x2350D8, 0xFFFFFF, 0xDCE4FB, 0x0C1F5C, 0x2350D8, 0x107845,
        0xFFFFFF, 0x2350D8, 0xFFFFFF,
    ),
    dark = Tokens(
        0x14171C, 0x1D2128, 0x262B34, 0xE6E9EE, 0xA0A8B5, 0x333A45, 0x8DA9FF, 0x0A1A52, 0x1F3270, 0xDCE4FB, 0x8DA9FF, 0x5BD39A,
        0x1D2128, 0x2350D8, 0xFFFFFF,
    ),
    modes = SupportedModes.LIGHT_AND_DARK,
    family = Fonts.DmSans, titleStyle = title(Fonts.DmSans, 20, FontWeight.Medium), amountFamily = Fonts.JetBrainsMono,
    avatarPalette = pairs(0xDCE4FB to 0x0C1F5C, 0xFFE7C7 to 0x5A3300, 0xD8F0E2 to 0x0C4A2A),
    avatarShape = CircleShape, cardRadius = 10.dp, chipRadius = 8.dp, pillChip = false, bubbleRadius = 16.dp,
    otpAccent = c(0x2350D8),
    otpAccentDark = c(0x8DA9FF),
    cardStyle = CardStyle.DASHED, moneySummaryVariant = MoneySummaryVariant.RECEIPT,
    topBarVariant = TopBarVariant.STANDARD, tabsVariant = TabsVariant.CHIPS,
    rowVariant = RowVariant.STANDARD, otpVariant = OtpVariant.TICKET,
)
