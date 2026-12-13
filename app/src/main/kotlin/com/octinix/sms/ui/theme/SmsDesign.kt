package com.octinix.sms.ui.theme

import androidx.annotation.StringRes
import androidx.compose.material3.ColorScheme
import com.octinix.sms.R
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.foundation.shape.CircleShape
import com.octinix.sms.ui.theme.designs.BentoDesign
import com.octinix.sms.ui.theme.designs.ClayDesign
import com.octinix.sms.ui.theme.designs.DenseDesign
import com.octinix.sms.ui.theme.designs.GalleryDesign
import com.octinix.sms.ui.theme.designs.MarigoldDesign
import com.octinix.sms.ui.theme.designs.OledDesign
import com.octinix.sms.ui.theme.designs.PassbookDesign
import com.octinix.sms.ui.theme.designs.ReceiptDesign
import com.octinix.sms.ui.theme.designs.SwissDesign
import com.octinix.sms.ui.theme.designs.TonalDesign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.octinix.sms.data.DarkMode

/** Which look each swappable piece takes. Add a value here, then a branch in the piece's composable in ui/components. */
enum class RowVariant { STANDARD, LEDGER, BIG, CARD, DENSE }

enum class TabsVariant { STANDARD, CHIPS, UNDERLINE, TEXT, SEGMENTED, PILLS, TILES, OUTLINE }

enum class TopBarVariant { STANDARD, LARGE, SEARCH, BAND }

enum class OtpVariant { STANDARD, CARD, STAMP, BIG, TICKET }

enum class MoneySummaryVariant { STANDARD, CARD, LEDGER, BIG, GLOW, BAND, RECEIPT }

/** How Finance cards are drawn (see SmsCard). */
enum class CardStyle { FILLED, OUTLINED, RULE, CLAY, DASHED }

/** An avatar's fill and its initials colour. */
data class AvatarColors(val background: Color, val text: Color)

internal val DefaultBankBrands = listOf(
    "federal" to Color(0xFFF4B400),
    "idfc" to Color(0xFF9C1D27),
)

internal val DefaultBankFallbacks = listOf(
    Color(0xFF455A64), Color(0xFF5D4037), Color(0xFF37474F),
    Color(0xFF4E5D78), Color(0xFF6D4C41), Color(0xFF546E7A),
)

/** Which colour modes a design ships. A single-mode design ignores the user's dark mode choice. */
enum class SupportedModes { LIGHT_AND_DARK, LIGHT_ONLY, DARK_ONLY }

/** Spacing a design sets for list rows. */
data class SmsDensity(val rowHorizontal: Dp, val rowVertical: Dp)

/** The dark flag to use: the user's choice, limited by what the design supports. */
fun resolveDark(darkMode: DarkMode, supported: SupportedModes, systemDark: Boolean): Boolean = when (supported) {
    SupportedModes.LIGHT_ONLY -> false
    SupportedModes.DARK_ONLY -> true
    SupportedModes.LIGHT_AND_DARK -> when (darkMode) {
        DarkMode.SYSTEM -> systemDark
        DarkMode.LIGHT -> false
        DarkMode.DARK -> true
    }
}

/**
 * One theme: Material colours plus the colours Material has no slot for, and the variant chosen for each swappable piece.
 * Screens read it through [LocalSmsDesign]; they never name a colour literal.
 */
data class SmsDesign(
    val id: String,
    @StringRes val nameRes: Int,
    val lightColors: ColorScheme,
    val darkColors: ColorScheme,
    val typography: Typography,
    val shapes: Shapes,
    val density: SmsDensity,
    val supportedModes: SupportedModes,
    val creditLight: Color,
    val creditDark: Color,
    val deliveredTick: Color,
    val deliveredTickDark: Color = deliveredTick,
    val avatarPalette: List<AvatarColors>,
    /** Brand colours by lower-case bank name fragment, tried in order. */
    val bankBrands: List<Pair<String, Color>>,
    /** Used for banks with no brand colour, picked by name hash. */
    val bankFallbacks: List<Color>,
    val rowVariant: RowVariant = RowVariant.STANDARD,
    val tabsVariant: TabsVariant = TabsVariant.STANDARD,
    val topBarVariant: TopBarVariant = TopBarVariant.STANDARD,
    val otpVariant: OtpVariant = OtpVariant.STANDARD,
    val moneySummaryVariant: MoneySummaryVariant = MoneySummaryVariant.STANDARD,
    /** Font for money amounts. */
    val amountFamily: FontFamily,
    /** Style of the top bar title. */
    val titleStyle: TextStyle,
    /** Avatar outline. */
    val avatarShape: Shape,
    val bubbleRadius: Dp,
    val bubbleOutLight: Color,
    val bubbleOutDark: Color,
    val onBubbleOutLight: Color,
    val onBubbleOutDark: Color,
    val bubbleInLight: Color,
    val bubbleInDark: Color,
    val onBubbleInLight: Color,
    val onBubbleInDark: Color,
    /** Colour of the bar some designs put behind the title and tabs. */
    val band: Color? = null,
    /** The band in dark mode; same as [band] when the design does not change it. */
    val bandDark: Color? = band,
    /** SIM 1 and SIM 2 strip colours; empty when the design has none. */
    val simColors: List<Color> = emptyList(),
    /** Colour of a big or stamped OTP code. */
    val otpAccent: Color,
    val otpAccentDark: Color = otpAccent,
    val cardStyle: CardStyle = CardStyle.FILLED,
    /** Font for amounts in Finance lists and cards; defaults to [amountFamily]. Gallery's serif has no tabular figures. */
    val listAmountFamily: FontFamily = amountFamily,
    /** Whether Finance amounts are restyled at all: the design's amount fonts and tabular figures. Off for Classic so it renders as before. */
    val tabularAmounts: Boolean = true,
    /** Whether a LARGE top bar draws a hairline under itself. */
    val topBarRule: Boolean = false,
    /** Whether tabs show their count even at 0. */
    val tabCountAlways: Boolean = false,
) {
    fun colors(dark: Boolean): ColorScheme = if (dark) darkColors else lightColors

    fun band(dark: Boolean): Color? = if (dark) bandDark else band

    fun otpAccent(dark: Boolean): Color = if (dark) otpAccentDark else otpAccent

    fun credit(dark: Boolean): Color = if (dark) creditDark else creditLight

    fun deliveredTick(dark: Boolean): Color = if (dark) deliveredTickDark else deliveredTick

    fun bubbleOut(dark: Boolean): Color = if (dark) bubbleOutDark else bubbleOutLight

    fun onBubbleOut(dark: Boolean): Color = if (dark) onBubbleOutDark else onBubbleOutLight

    fun bubbleIn(dark: Boolean): Color = if (dark) bubbleInDark else bubbleInLight

    fun onBubbleIn(dark: Boolean): Color = if (dark) onBubbleInDark else onBubbleInLight

    fun avatarColor(key: String): AvatarColors = avatarPalette[Math.floorMod(key.hashCode(), avatarPalette.size)]

    fun bankColor(bank: String): Color {
        val name = bank.lowercase()
        return bankBrands.firstOrNull { name.contains(it.first) }?.second
            ?: bankFallbacks[Math.floorMod(name.hashCode(), bankFallbacks.size)]
    }
}

object Designs {
    private val classicLight = lightColorScheme(
        primary = Color(0xFF1B6B5A),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFA6F2DC),
        onPrimaryContainer = Color(0xFF002019),
        background = Color(0xFFFBFDFA),
        onBackground = Color(0xFF191C1B),
        surface = Color(0xFFFBFDFA),
        onSurface = Color(0xFF191C1B),
    )
    private val classicDark = darkColorScheme(
        primary = Color(0xFF8AD6C0),
        onPrimary = Color(0xFF00382D),
        primaryContainer = Color(0xFF005142),
        onPrimaryContainer = Color(0xFFA6F2DC),
        background = Color(0xFF111413),
        onBackground = Color(0xFFE1E3E0),
        surface = Color(0xFF111413),
        onSurface = Color(0xFFE1E3E0),
    )
    private val classicTypography = Typography()

    val CLASSIC = SmsDesign(
        id = "classic",
        nameRes = R.string.theme_classic,
        lightColors = classicLight,
        darkColors = classicDark,
        typography = classicTypography,
        shapes = Shapes(),
        density = SmsDensity(rowHorizontal = 16.dp, rowVertical = 10.dp),
        supportedModes = SupportedModes.LIGHT_AND_DARK,
        creditLight = Color(0xFF2E7D32),
        creditDark = Color(0xFF5BD27A),
        deliveredTick = Color(0xFF2F8FE0),
        avatarPalette = listOf(
            Color(0xFF1B6B5A), Color(0xFF3F5BA9), Color(0xFF8E4585), Color(0xFFB4532A),
            Color(0xFF5B7F2B), Color(0xFF9A6A00), Color(0xFF2E7D8C), Color(0xFF7A4E9C),
        ).map { AvatarColors(it, Color.White) },
        bankBrands = DefaultBankBrands,
        bankFallbacks = DefaultBankFallbacks,
        amountFamily = FontFamily.Default,
        titleStyle = classicTypography.titleLarge,
        avatarShape = CircleShape,
        bubbleRadius = 16.dp,
        bubbleOutLight = classicLight.primaryContainer,
        bubbleOutDark = classicDark.primaryContainer,
        onBubbleOutLight = classicLight.onPrimaryContainer,
        onBubbleOutDark = classicDark.onPrimaryContainer,
        // Teal-tinted greys, so received bubbles sit with the teal links instead of Material's purple-grey.
        bubbleInLight = Color(0xFFE3EBE8),
        bubbleInDark = Color(0xFF27322F),
        onBubbleInLight = classicLight.onSurfaceVariant,
        onBubbleInDark = classicDark.onSurfaceVariant,
        otpAccent = classicLight.primary,
        tabularAmounts = false,
    )

    val TONAL = TonalDesign
    val PASSBOOK = PassbookDesign
    val SWISS = SwissDesign
    val OLED = OledDesign
    val MARIGOLD = MarigoldDesign
    val BENTO = BentoDesign
    val CLAY = ClayDesign
    val DENSE = DenseDesign
    val GALLERY = GalleryDesign
    val RECEIPT = ReceiptDesign

    val all: List<SmsDesign> = listOf(CLASSIC, TONAL, PASSBOOK, SWISS, OLED, MARIGOLD, BENTO, CLAY, DENSE, GALLERY, RECEIPT)

    /** The design with this id, or Classic when the id is unknown (for example a theme removed in an update). */
    fun byId(id: String?): SmsDesign = all.firstOrNull { it.id == id } ?: CLASSIC
}

val LocalSmsDesign = compositionLocalOf { Designs.CLASSIC }

/** Whether the dark colours are in use, for the extra colours that differ by mode. */
val LocalSmsDark = compositionLocalOf { false }
