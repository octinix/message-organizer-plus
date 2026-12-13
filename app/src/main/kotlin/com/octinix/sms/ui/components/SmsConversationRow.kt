package com.octinix.sms.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.octinix.sms.ui.common.Avatar
import com.octinix.sms.ui.theme.contrast
import com.octinix.sms.ui.messages.ConversationUi
import com.octinix.sms.ui.theme.LocalSmsDesign
import com.octinix.sms.ui.theme.RowVariant

/** A conversation list row, drawn in the current design's [RowVariant]. */
@Composable
fun SmsConversationRow(
    item: ConversationUi,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    when (LocalSmsDesign.current.rowVariant) {
        RowVariant.STANDARD -> StandardConversationRow(item, onClick, modifier, onLongClick, trailing)
        RowVariant.LEDGER -> LedgerConversationRow(item, onClick, modifier, onLongClick, trailing)
        RowVariant.BIG -> BigConversationRow(item, onClick, modifier, onLongClick, trailing)
        RowVariant.CARD -> CardConversationRow(item, onClick, modifier, onLongClick, trailing)
        RowVariant.DENSE -> DenseConversationRow(item, onClick, modifier, onLongClick, trailing)
    }
}

@Composable
@OptIn(ExperimentalFoundationApi::class)
private fun StandardConversationRow(
    item: ConversationUi,
    onClick: () -> Unit,
    modifier: Modifier,
    onLongClick: (() -> Unit)?,
    trailing: (@Composable () -> Unit)?,
) {
    val unread = item.unread > 0
    val density = LocalSmsDesign.current.density
    Row(
        modifier = modifier.fillMaxWidth().combinedClickable(onClick = onClick, onLongClick = onLongClick).padding(horizontal = density.rowHorizontal, vertical = density.rowVertical),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Avatar(item.senderKey, item.initials, photoUri = item.photoUri)
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    item.name,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium.withSize(NAME_SIZE),
                    fontWeight = nameWeight(unread),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    item.time,
                    modifier = Modifier.padding(start = 8.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (unread) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = timeWeight(unread),
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    item.preview,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium,
                    color = previewColor(unread),
                    fontWeight = previewWeight(unread),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (unread) {
                    Box(
                        modifier = Modifier.padding(start = 8.dp).widthIn(min = 22.dp).clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary).padding(horizontal = 6.dp, vertical = 2.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            if (item.unread > 99) "99+" else item.unread.toString(),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                    }
                }
            }
        }
        trailing?.invoke()
    }
}

private fun Modifier.rowClick(onClick: () -> Unit, onLongClick: (() -> Unit)?): Modifier =
    this.combinedClickable(onClick = onClick, onLongClick = onLongClick)

/** The unread time colour: primary when it reads on the surface, otherwise the text colour. */
@Composable
private fun unreadTimeColor(): androidx.compose.ui.graphics.Color {
    val scheme = MaterialTheme.colorScheme
    return if (contrast(scheme.primary, scheme.surface) >= 4.5f) scheme.primary else scheme.onSurface
}

// Read rows are plain and unread rows are bold, in every design, so new messages stand out at a glance.
private fun nameWeight(unread: Boolean): FontWeight = if (unread) FontWeight.Bold else FontWeight.Normal
private fun previewWeight(unread: Boolean): FontWeight = if (unread) FontWeight.SemiBold else FontWeight.Normal
private fun timeWeight(unread: Boolean): FontWeight = if (unread) FontWeight.Bold else FontWeight.Normal

@Composable
private fun previewColor(unread: Boolean): androidx.compose.ui.graphics.Color =
    if (unread) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant

private fun ConversationUi.countText(): String = if (unread > 99) "99+" else unread.toString()

/** The unread count pill; [always] keeps it on a read row, muted, instead of hiding it. */
@Composable
private fun CountPill(item: ConversationUi, always: Boolean = false) {
    val unread = item.unread > 0
    if (!unread && !always) return
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = Modifier.padding(start = 8.dp).widthIn(min = 22.dp).clip(CircleShape)
            .background(if (unread) scheme.primary else scheme.surfaceVariant).padding(horizontal = 6.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            item.countText(),
            style = MaterialTheme.typography.labelSmall,
            color = if (unread) scheme.onPrimary else scheme.onSurfaceVariant,
        )
    }
}

/** Sender name size in rows (owner-approved); Dense uses [DENSE_NAME_SIZE]. */
private val NAME_SIZE = 17.sp
private val DENSE_NAME_SIZE = 15.sp

/** The style at [size], with the line height scaled to keep the style's own ratio. */
private fun androidx.compose.ui.text.TextStyle.withSize(size: TextUnit): androidx.compose.ui.text.TextStyle {
    val ratio = if (lineHeight.isSp && fontSize.isSp && fontSize.value > 0f) lineHeight.value / fontSize.value else null
    return copy(fontSize = size, lineHeight = if (ratio != null) (size.value * ratio).sp else lineHeight)
}

@Composable
private fun RowScope.NameText(
    item: ConversationUi,
    style: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.titleMedium,
    weight: FontWeight? = null,
    size: TextUnit? = NAME_SIZE,
) {
    Text(
        item.name,
        modifier = Modifier.weight(1f),
        style = if (size != null) style.withSize(size) else style,
        fontWeight = weight ?: nameWeight(item.unread > 0),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun RowScope.PreviewText(item: ConversationUi, maxLines: Int = 2) {
    Text(
        item.preview,
        modifier = Modifier.weight(1f),
        style = MaterialTheme.typography.bodyMedium,
        color = previewColor(item.unread > 0),
        fontWeight = previewWeight(item.unread > 0),
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun LedgerConversationRow(
    item: ConversationUi,
    onClick: () -> Unit,
    modifier: Modifier,
    onLongClick: (() -> Unit)?,
    trailing: (@Composable () -> Unit)?,
) {
    val unread = item.unread > 0
    val density = LocalSmsDesign.current.density
    Column(modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().rowClick(onClick, onLongClick).padding(horizontal = density.rowHorizontal, vertical = density.rowVertical),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                item.time,
                modifier = Modifier.width(56.dp),
                style = MaterialTheme.typography.labelSmall,
                color = if (unread) unreadTimeColor() else MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = timeWeight(unread),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Avatar(item.senderKey, item.initials, photoUri = item.photoUri)
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) { NameText(item) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PreviewText(item)
                    CountPill(item)
                }
            }
            trailing?.invoke()
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

@Composable
private fun BigConversationRow(
    item: ConversationUi,
    onClick: () -> Unit,
    modifier: Modifier,
    onLongClick: (() -> Unit)?,
    trailing: (@Composable () -> Unit)?,
) {
    val unread = item.unread > 0
    val density = LocalSmsDesign.current.density
    Column(modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().rowClick(onClick, onLongClick).padding(horizontal = density.rowHorizontal, vertical = density.rowVertical),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    NameText(item, MaterialTheme.typography.headlineSmall, if (unread) FontWeight.ExtraBold else FontWeight.Normal, size = null)
                    Text(
                        item.time,
                        modifier = Modifier.padding(start = 8.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (unread) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = timeWeight(unread),
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PreviewText(item)
                    CountPill(item)
                }
            }
            trailing?.invoke()
        }
        HorizontalDivider(thickness = 2.dp, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun CardConversationRow(
    item: ConversationUi,
    onClick: () -> Unit,
    modifier: Modifier,
    onLongClick: (() -> Unit)?,
    trailing: (@Composable () -> Unit)?,
) {
    val unread = item.unread > 0
    val density = LocalSmsDesign.current.density
    // The raised card draws its shadow 4dp outside itself, so the gaps are larger than the shadow.
    SmsCard(modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().rowClick(onClick, onLongClick).padding(horizontal = density.rowHorizontal, vertical = density.rowVertical),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Avatar(item.senderKey, item.initials, photoUri = item.photoUri)
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    NameText(item, weight = if (unread) FontWeight.ExtraBold else FontWeight.Normal)
                    Text(
                        item.time,
                        modifier = Modifier.padding(start = 8.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (unread) unreadTimeColor() else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = timeWeight(unread),
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PreviewText(item)
                    CountPill(item)
                }
            }
            trailing?.invoke()
        }
    }
}

// Dense draws a 3dp strip in the thread's SIM colour when the SIM is known (two or more active SIMs).
@Composable
private fun DenseConversationRow(
    item: ConversationUi,
    onClick: () -> Unit,
    modifier: Modifier,
    onLongClick: (() -> Unit)?,
    trailing: (@Composable () -> Unit)?,
) {
    val unread = item.unread > 0
    val design = LocalSmsDesign.current
    val density = design.density
    val strip = item.simIndex?.let { design.simColors.getOrNull(it) }
    Row(
        modifier = modifier.fillMaxWidth().heightIn(min = 48.dp).rowClick(onClick, onLongClick)
            .drawBehind { if (strip != null) drawRect(strip, size = Size(3.dp.toPx(), size.height)) }
            .padding(horizontal = density.rowHorizontal, vertical = density.rowVertical),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Avatar(item.senderKey, item.initials, photoUri = item.photoUri, size = 36.dp)
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                NameText(item, MaterialTheme.typography.titleSmall, size = DENSE_NAME_SIZE)
                Text(
                    item.time,
                    modifier = Modifier.padding(start = 8.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (unread) unreadTimeColor() else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = timeWeight(unread),
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                PreviewText(item, maxLines = 1)
                CountPill(item, always = true)
            }
        }
        trailing?.invoke()
    }
}
