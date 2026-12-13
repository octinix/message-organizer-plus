package com.octinix.sms.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.octinix.sms.ui.theme.LocalSmsDark
import com.octinix.sms.ui.theme.LocalSmsDesign
import com.octinix.sms.ui.theme.TabsVariant

/** Fully rounded ends, shared so the shape is not rebuilt on every recomposition. */
private val pill = RoundedCornerShape(50)

private fun countText(count: Int): String = if (count > 99) "99+" else count.toString()

/** Label on one line with an ellipsis, then the count badge, which always keeps its room. */
@Composable
private fun TabLabel(label: String, count: Int, showZero: Boolean, color: Color, weight: FontWeight? = null) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            label,
            modifier = Modifier.weight(1f, fill = false),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = weight,
            color = color,
        )
        if (count > 0) {
            Badge { Text(countText(count), maxLines = 1) }
        } else if (showZero) {
            Badge(
                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            ) { Text("0", maxLines = 1) }
        }
    }
}

/** One equal-width tab: a full-width slot holding the variant's own shape. */
@Composable
private fun TabSlot(
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = RectangleShape,
    color: Color = Color.Transparent,
    border: BorderStroke? = null,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = modifier.heightIn(min = 48.dp).selectable(selected = selected, role = Role.Tab, onClick = onClick),
        shape = shape,
        color = color,
        border = border,
    ) {
        Box(modifier = Modifier.padding(horizontal = 3.dp), contentAlignment = Alignment.Center) { content() }
    }
}

/** The tab row under the top bar, drawn in the current design's [TabsVariant]. [badge] is the unread count, hidden at 0 and "99+" above 99. */
@Composable
fun <T> SmsTabs(
    tabs: List<T>,
    selected: T,
    label: @Composable (T) -> String,
    icon: (T) -> ImageVector,
    badge: (T) -> Int,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    val design = LocalSmsDesign.current
    val scheme = MaterialTheme.colorScheme
    val zero = design.tabCountAlways

    if (design.tabsVariant == TabsVariant.STANDARD) {
        TabRow(
            selectedTabIndex = tabs.indexOf(selected).coerceAtLeast(0),
            modifier = modifier,
        ) {
            tabs.forEach { t ->
                val count = badge(t)
                Tab(
                    selected = t == selected,
                    onClick = { onSelect(t) },
                    text = { Text(label(t), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall) },
                    icon = {
                        BadgedBox(badge = {
                            if (count > 0) Badge { Text(countText(count)) }
                        }) {
                            Icon(icon(t), contentDescription = null)
                        }
                    },
                )
            }
        }
        return
    }

    // Every other variant: a full-width row, each tab the same width, in a background that suits the variant.
    val variant = design.tabsVariant
    val bg = when (variant) {
        TabsVariant.PILLS -> design.band(LocalSmsDark.current) ?: scheme.primary
        TabsVariant.SEGMENTED -> Color.Transparent
        else -> scheme.surface
    }
    val rowPadding = when (variant) {
        TabsVariant.CHIPS, TabsVariant.PILLS, TabsVariant.OUTLINE -> Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
        TabsVariant.TILES -> Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
        else -> Modifier
    }
    val gap = when (variant) {
        TabsVariant.CHIPS, TabsVariant.OUTLINE, TabsVariant.PILLS -> 6.dp
        TabsVariant.TILES -> 8.dp
        else -> 0.dp
    }

    @Composable
    fun Items() {
        Row(
            modifier = Modifier.fillMaxWidth().then(rowPadding).selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            tabs.forEach { t ->
                val isSel = t == selected
                val count = badge(t)
                val name = label(t)
                val slot = Modifier.weight(1f)
                val click = { onSelect(t) }
                when (variant) {
                    TabsVariant.CHIPS -> TabSlot(
                        isSel, click, slot, shape = MaterialTheme.shapes.small,
                        color = if (isSel) scheme.secondaryContainer else Color.Transparent,
                        border = if (isSel) null else BorderStroke(1.dp, scheme.outlineVariant),
                    ) { TabLabel(name, count, zero, if (isSel) scheme.onSecondaryContainer else scheme.onSurfaceVariant) }

                    TabsVariant.UNDERLINE -> Column(slot) {
                        TabSlot(isSel, click, Modifier.fillMaxWidth()) {
                            TabLabel(name, count, zero, if (isSel) scheme.primary else scheme.onSurfaceVariant)
                        }
                        Box(
                            Modifier.fillMaxWidth().height(2.dp)
                                .background(if (isSel) scheme.primary else Color.Transparent),
                        )
                    }

                    TabsVariant.TEXT -> TabSlot(isSel, click, slot) {
                        TabLabel(
                            name, count, zero,
                            if (isSel) scheme.onSurface else scheme.onSurfaceVariant,
                            if (isSel) FontWeight.ExtraBold else FontWeight.Normal,
                        )
                    }

                    TabsVariant.PILLS -> TabSlot(
                        isSel, click, slot, shape = pill,
                        color = if (isSel) scheme.tertiary else scheme.onPrimary.copy(alpha = 0.14f),
                    ) { TabLabel(name, count, zero, if (isSel) scheme.onTertiary else scheme.onPrimary) }

                    TabsVariant.TILES -> TabSlot(
                        isSel, click, slot, shape = MaterialTheme.shapes.medium,
                        color = if (isSel) scheme.primaryContainer else scheme.surfaceVariant,
                    ) {
                        val fg = if (isSel) scheme.onPrimaryContainer else scheme.onSurfaceVariant
                        Column(
                            modifier = Modifier.padding(vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(countText(count), maxLines = 1, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = fg)
                            Text(
                                name, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                                style = MaterialTheme.typography.labelMedium, color = fg,
                            )
                        }
                    }

                    TabsVariant.OUTLINE -> TabSlot(
                        isSel, click, slot, shape = pill,
                        border = BorderStroke(1.dp, if (isSel) scheme.primary else scheme.outlineVariant),
                    ) { TabLabel(name, count, zero, if (isSel) scheme.primary else scheme.onSurfaceVariant) }

                    TabsVariant.STANDARD, TabsVariant.SEGMENTED -> Unit
                }
            }
        }
    }

    Column(modifier = modifier.fillMaxWidth().background(bg)) {
        if (variant == TabsVariant.SEGMENTED) {
            Surface(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                shape = pill,
                color = scheme.surfaceVariant,
            ) {
                Box(Modifier.padding(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().selectableGroup(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // Tabs sit flush inside the pill.
                        tabs.forEach { t ->
                            val isSel = t == selected
                            TabSlot(
                                isSel, { onSelect(t) }, Modifier.weight(1f), shape = pill,
                                color = if (isSel) scheme.primaryContainer else Color.Transparent,
                            ) { TabLabel(label(t), badge(t), zero, if (isSel) scheme.onPrimaryContainer else scheme.onSurfaceVariant) }
                        }
                    }
                }
            }
        } else {
            Items()
            if (variant == TabsVariant.UNDERLINE) HorizontalDivider(color = scheme.outlineVariant)
        }
    }
}
