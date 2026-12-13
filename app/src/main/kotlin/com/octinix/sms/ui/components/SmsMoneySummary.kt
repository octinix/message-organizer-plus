package com.octinix.sms.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.ui.draw.clip
import com.octinix.sms.ui.theme.CardStyle
import com.octinix.sms.ui.theme.LocalSmsDark
import com.octinix.sms.ui.theme.LocalSmsDesign
import com.octinix.sms.ui.theme.MoneySummaryVariant
import com.octinix.sms.ui.theme.SmsDesign

/** Same as [amountStyle] but only asks for tabular figures, for lines that mix a label with an amount. */
fun SmsDesign.tnumStyle(base: TextStyle): TextStyle =
    if (!tabularAmounts) base else base.copy(fontFeatureSettings = "tnum")

/**
 * An amount on one line: the space after the rupee sign cannot break, and the text shrinks (down to [minSize])
 * instead of wrapping. Masked text goes through the same path, so it lays out like a real amount.
 */
@Composable
fun AmountText(text: String, style: TextStyle, modifier: Modifier = Modifier, color: Color = Color.Unspecified, minSize: TextUnit = 12.sp) {
    Text(
        text.replace(' ', '\u00A0'),
        modifier = modifier,
        color = color,
        style = style,
        maxLines = 1,
        softWrap = false,
        autoSize = if (style.fontSize.isSp && style.fontSize > minSize) TextAutoSize.StepBased(minFontSize = minSize, maxFontSize = style.fontSize) else null,
    )
}

/** A Finance list amount style: the design's list figure font, with tabular figures where the design asks for them. */
fun SmsDesign.amountStyle(base: TextStyle): TextStyle =
    if (!tabularAmounts) base else base.copy(fontFamily = listAmountFamily, fontFeatureSettings = "tnum")

/** The hero total's style: the design's amount font (serif in Gallery, mono in Passbook and Receipt).
 * Like [amountStyle] it does nothing when [SmsDesign.tabularAmounts] is false (Classic). */
private fun SmsDesign.heroStyle(base: TextStyle): TextStyle =
    if (!tabularAmounts) base else base.copy(fontFamily = amountFamily, fontFeatureSettings = "tnum")

/** A bottom edge cut into small teeth, like a torn receipt. */
private fun zigzagBottom(tooth: Float): Shape = GenericShape { size, _ ->
    moveTo(0f, 0f)
    lineTo(size.width, 0f)
    var x = size.width
    var low = true
    lineTo(x, size.height)
    while (x > 0f) {
        x = (x - tooth).coerceAtLeast(0f)
        low = !low
        lineTo(x, if (low) size.height else size.height - tooth)
    }
    close()
}

/**
 * The hero of the Finance overview: a label, the large total, and one line under it.
 * Texts arrive formatted (and masked when amounts are hidden); the variant decides only how they are laid out.
 */
@Composable
fun SmsMoneySummary(label: String, total: String, detail: String, modifier: Modifier = Modifier) {
    val design = LocalSmsDesign.current
    val scheme = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val inset = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
    when (design.moneySummaryVariant) {
        MoneySummaryVariant.STANDARD -> Hero(modifier.fillMaxWidth().then(inset), label, detail, total, design.heroStyle(type.displaySmall))

        MoneySummaryVariant.CARD -> {
            val fill = if (design.cardStyle == CardStyle.FILLED) scheme.primaryContainer else null
            SmsCard(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), containerColor = fill, contentColor = fill?.let { scheme.onPrimaryContainer }) {
                Hero(Modifier.padding(20.dp), label, detail, total, design.heroStyle(type.displaySmall), labelColor = if (fill != null) scheme.onPrimaryContainer else scheme.onSurfaceVariant)
            }
        }

        MoneySummaryVariant.LEDGER -> Box(
            modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
                .border(1.dp, scheme.onSurface, MaterialTheme.shapes.medium),
        ) {
            Hero(Modifier.padding(16.dp), label, detail, total, design.heroStyle(type.headlineLarge))
        }

        MoneySummaryVariant.BIG -> Column(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
            Box(Modifier.fillMaxWidth().height(3.dp).background(scheme.onSurface))
            Hero(Modifier.padding(top = 12.dp), label, detail, total, design.heroStyle(type.displayMedium))
        }

        MoneySummaryVariant.GLOW -> Box(
            modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
                .clip(MaterialTheme.shapes.large)
                .background(scheme.surface)
                .drawBehind {
                    drawRect(
                        Brush.radialGradient(
                            listOf(scheme.primary.copy(alpha = 0.35f), Color.Transparent),
                            center = Offset(size.width * 0.8f, 0f),
                            radius = size.width * 0.7f,
                        ),
                    )
                },
        ) {
            Hero(Modifier.padding(20.dp), label, detail, total, design.heroStyle(type.displaySmall))
        }

        MoneySummaryVariant.BAND -> Box(modifier.fillMaxWidth().background(design.band(LocalSmsDark.current) ?: scheme.primary)) {
            Hero(
                Modifier.padding(horizontal = 16.dp, vertical = 16.dp), label, detail, total,
                design.heroStyle(type.displaySmall).copy(color = scheme.tertiary),
                labelColor = scheme.surface, detailColor = scheme.surface,
            )
        }

        MoneySummaryVariant.RECEIPT -> {
            val tooth = with(LocalDensity.current) { 8.dp.toPx() }
            Box(
                modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
                    .background(scheme.surface, remember(tooth) { zigzagBottom(tooth) }),
            ) {
                Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 24.dp)) {
                    DashedRule(scheme.outline)
                    Hero(Modifier.padding(vertical = 12.dp), label, detail, total, design.heroStyle(type.headlineLarge))
                    DashedRule(scheme.outline)
                }
            }
        }
    }
}

@Composable
private fun Hero(
    modifier: Modifier,
    label: String,
    detail: String,
    total: String,
    totalStyle: TextStyle,
    labelColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    detailColor: Color = labelColor,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = labelColor)
        AmountText(total, totalStyle, minSize = 20.sp)
        Text(detail, style = LocalSmsDesign.current.tnumStyle(MaterialTheme.typography.bodyMedium), color = detailColor)
    }
}

@Composable
private fun DashedRule(color: Color) {
    Box(
        Modifier.fillMaxWidth().height(1.dp).drawBehind {
            drawLine(color, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), strokeWidth = size.height, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)))
        },
    )
}
