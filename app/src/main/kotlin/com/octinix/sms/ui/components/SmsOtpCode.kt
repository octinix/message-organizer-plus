package com.octinix.sms.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.octinix.sms.R
import com.octinix.sms.ui.theme.Fonts
import com.octinix.sms.ui.theme.LocalSmsDark
import com.octinix.sms.ui.theme.LocalSmsDesign
import com.octinix.sms.ui.theme.OtpVariant

/** The copy-code control shown under a message that holds an OTP, drawn in the current design's [OtpVariant]. */
@Composable
fun SmsOtpCode(code: String, onCopy: () -> Unit) {
    val design = LocalSmsDesign.current
    val scheme = MaterialTheme.colorScheme
    val copy = stringResource(R.string.action_copy_otp)
    when (design.otpVariant) {
        OtpVariant.STANDARD -> AssistChip(onClick = onCopy, label = { Text(copy) })
        OtpVariant.CARD -> Surface(
            modifier = Modifier.padding(top = 4.dp),
            shape = MaterialTheme.shapes.medium,
            color = scheme.primaryContainer,
            contentColor = scheme.onPrimaryContainer,
        ) {
            Row(
                Modifier.padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(code, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold, letterSpacing = 2.sp)
                Button(onClick = onCopy, modifier = Modifier.heightIn(min = 48.dp)) { Text(copy) }
            }
        }
        OtpVariant.STAMP -> Box(Modifier.padding(horizontal = 8.dp, vertical = 10.dp)) {
            Text(
                code,
                modifier = Modifier.rotate(-3f)
                    .border(BorderStroke(2.dp, design.otpAccent(LocalSmsDark.current)), RoundedCornerShape(4.dp))
                    .clickable(onClickLabel = copy, role = Role.Button, onClick = onCopy)
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                color = design.otpAccent(LocalSmsDark.current),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                letterSpacing = 3.sp,
            )
        }
        OtpVariant.BIG -> Column(Modifier.padding(top = 4.dp, start = 4.dp)) {
            Text(code, style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.ExtraBold, color = design.otpAccent(LocalSmsDark.current), letterSpacing = 2.sp)
            TextButton(onClick = onCopy, modifier = Modifier.heightIn(min = 48.dp)) { Text(copy) }
        }
        OtpVariant.TICKET -> {
            val line = scheme.outline
            // The notches sit on the dashed divider, wherever the text sizes put it.
            var notchY by remember { mutableFloatStateOf(-1f) }
            Surface(
                modifier = Modifier.padding(top = 4.dp).widthIn(max = 320.dp),
                shape = TicketShape(notchY),
                color = scheme.surface,
                contentColor = scheme.onSurface,
                border = BorderStroke(1.dp, scheme.outlineVariant),
            ) {
                Column(Modifier.width(IntrinsicSize.Max).padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        code,
                        modifier = Modifier.padding(vertical = 12.dp),
                        fontFamily = Fonts.JetBrainsMono,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 2.sp,
                    )
                    Box(
                        Modifier.fillMaxWidth().height(1.dp).onGloballyPositioned { notchY = it.positionInParent().y + it.size.height / 2f }.drawBehind {
                            drawLine(
                                line, Offset(0f, 0f), Offset(size.width, 0f),
                                strokeWidth = 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)),
                            )
                        },
                    )
                    TextButton(onClick = onCopy, modifier = Modifier.heightIn(min = 48.dp)) { Text(copy) }
                }
            }
        }
    }
}

/** A ticket stub: a rounded rectangle with a half circle cut from each side at the middle. */
private data class TicketShape(private val notchY: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val corner = with(density) { 8.dp.toPx() }
        val notchSize = with(density) { 8.dp.toPx() }
        // No notch until the divider has been measured, so the first frame does not draw one in the wrong place.
        val hasNotch = notchY in 0f..size.height
        val mid = if (hasNotch) notchY else size.height / 2
        val notch = if (hasNotch) notchSize else 0f
        val path = Path().apply {
            moveTo(corner, 0f)
            lineTo(size.width - corner, 0f)
            arcTo(Rect(size.width - 2 * corner, 0f, size.width, 2 * corner), -90f, 90f, false)
            lineTo(size.width, mid - notch)
            arcTo(Rect(size.width - notch, mid - notch, size.width + notch, mid + notch), -90f, -180f, false)
            lineTo(size.width, size.height - corner)
            arcTo(Rect(size.width - 2 * corner, size.height - 2 * corner, size.width, size.height), 0f, 90f, false)
            lineTo(corner, size.height)
            arcTo(Rect(0f, size.height - 2 * corner, 2 * corner, size.height), 90f, 90f, false)
            lineTo(0f, mid + notch)
            arcTo(Rect(-notch, mid - notch, notch, mid + notch), 90f, -180f, false)
            lineTo(0f, corner)
            arcTo(Rect(0f, 0f, 2 * corner, 2 * corner), 180f, 90f, false)
            close()
        }
        return Outline.Generic(path)
    }
}
