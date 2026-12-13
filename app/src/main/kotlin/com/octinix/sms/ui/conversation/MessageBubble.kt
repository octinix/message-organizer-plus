package com.octinix.sms.ui.conversation

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import com.octinix.sms.R
import com.octinix.sms.core.text.LinkSpan
import com.octinix.sms.ui.components.SmsOtpCode
import com.octinix.sms.ui.theme.LocalSmsDark
import com.octinix.sms.ui.theme.contrast
import com.octinix.sms.ui.theme.LocalSmsDesign

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MessageBubble(
    bubble: ConversationItem.Bubble,
    onLink: (LinkSpan) -> Unit,
    onCopyOtp: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
) {
    val outgoing = bubble.outgoing
    val failed = bubble.status == SendStatus.FAILED
    val design = LocalSmsDesign.current
    val dark = LocalSmsDark.current
    val fill = if (outgoing) design.bubbleOut(dark) else design.bubbleIn(dark)
    val onFill = if (outgoing) design.onBubbleOut(dark) else design.onBubbleIn(dark)
    Column(
        modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 2.dp),
        horizontalAlignment = if (outgoing) Alignment.End else Alignment.Start,
    ) {
        Surface(
            shape = RoundedCornerShape(design.bubbleRadius),
            color = fill,
            contentColor = onFill,
            modifier = Modifier.widthIn(max = 320.dp).then(
                when {
                    // Only a failed bubble reacts to a tap; the others take long-press only, without a ripple.
                    failed -> Modifier.combinedClickable(onClick = onRetry, onLongClick = onLongClick)
                    // combinedClickable keeps the long-click accessibility action, so TalkBack can open the menu.
                    onLongClick != null -> Modifier.combinedClickable(interactionSource = null, indication = null, onClick = {}, onLongClick = onLongClick)
                    else -> Modifier
                },
            ),
        ) {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                val text = bubble.body.ifEmpty { if (bubble.hasAttachment) stringResource(R.string.attachment) else "" }
                if (text.isNotEmpty()) Text(linkedText(text, bubble, fill, onFill, onLink), style = MaterialTheme.typography.bodyLarge)
                Row(
                    Modifier.align(Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    bubble.simLabel?.let { Text(it, style = MaterialTheme.typography.labelSmall) }
                    Text(bubble.time, style = MaterialTheme.typography.labelSmall)
                    if (outgoing) StatusMark(bubble.status, fill, onFill)
                }
            }
        }
        if (failed) {
            Text(
                stringResource(R.string.send_failed),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.clickable(onClick = onRetry).padding(horizontal = 4.dp, vertical = 2.dp),
            )
        }
        bubble.otp?.let { SmsOtpCode(code = it, onCopy = onCopyOtp) }
    }
}

@Composable
private fun linkedText(text: String, bubble: ConversationItem.Bubble, fill: Color, onFill: Color, onLink: (LinkSpan) -> Unit) = buildAnnotatedString {
    // Primary when it reads as text on the bubble (4.5:1), otherwise the bubble text colour (the underline still marks the link).
    val primary = MaterialTheme.colorScheme.primary
    val linkColor = if (contrast(primary, fill) >= 4.5f) primary else onFill
    val style = TextLinkStyles(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline))
    var at = 0
    // Spans were found on the body; they only apply when the shown text is the body.
    val spans = if (text == bubble.body) bubble.links.filter { it.start >= 0 && it.end <= text.length } else emptyList()
    for (span in spans) {
        if (span.start < at) continue
        append(text.substring(at, span.start))
        withLink(LinkAnnotation.Clickable(span.type.name, style) { onLink(span) }) {
            append(text.substring(span.start, span.end))
        }
        at = span.end
    }
    append(text.substring(at))
}

@Composable
private fun StatusMark(status: SendStatus, fill: Color, onFill: Color) {
    // Muted tint by default; a bubble too dark for it takes its own text colour.
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val tint = if (contrast(muted, fill) >= 3f) muted else onFill
    val delivered = LocalSmsDesign.current.deliveredTick(LocalSmsDark.current)
    when (status) {
        SendStatus.SENDING -> Clock(tint, stringResource(R.string.status_sending))
        SendStatus.SENT -> Icon(Icons.Default.Check, stringResource(R.string.status_sent), Modifier.size(14.dp), tint)
        SendStatus.DELIVERED -> Row(
            horizontalArrangement = Arrangement.spacedBy((-9).dp),
        ) {
            Icon(Icons.Default.Check, null, Modifier.size(14.dp), delivered)
            Icon(Icons.Default.Check, stringResource(R.string.status_delivered), Modifier.size(14.dp), delivered)
        }
        SendStatus.FAILED -> Icon(Icons.Default.Warning, stringResource(R.string.send_failed), Modifier.size(14.dp), MaterialTheme.colorScheme.error)
        SendStatus.NONE -> Unit
    }
}

@Composable
private fun Clock(tint: Color, description: String) {
    Canvas(Modifier.size(12.dp).semantics { contentDescription = description }) {
        val stroke = Stroke(width = 1.5.dp.toPx())
        drawCircle(tint, radius = size.minDimension / 2 - stroke.width / 2, style = stroke)
        val c = center
        drawLine(tint, c, Offset(c.x, c.y - size.height * 0.28f), strokeWidth = stroke.width)
        drawLine(tint, c, Offset(c.x + size.width * 0.22f, c.y), strokeWidth = stroke.width)
    }
}
