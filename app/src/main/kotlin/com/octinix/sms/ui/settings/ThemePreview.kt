package com.octinix.sms.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.octinix.sms.ui.theme.SmsDesign

/** A tiny sketch of [design] in the given mode: top bar, one received and one sent bubble, and the accent. Drawn from the design's own colours. */
@Composable
fun ThemePreview(design: SmsDesign, dark: Boolean, modifier: Modifier = Modifier) {
    val colors = design.colors(dark)
    val shape = RoundedCornerShape(6.dp)
    Column(
        modifier.size(width = 64.dp, height = 44.dp).clip(shape).background(colors.background)
            .border(1.dp, colors.outlineVariant, shape),
    ) {
        Row(
            Modifier.fillMaxWidth().height(12.dp).background(design.band(dark) ?: colors.surfaceVariant).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(6.dp).clip(CircleShape).background(colors.primary))
        }
        Column(Modifier.padding(horizontal = 4.dp, vertical = 3.dp)) {
            Box(Modifier.size(width = 28.dp, height = 8.dp).clip(RoundedCornerShape(3.dp)).background(design.bubbleIn(dark)))
            Box(Modifier.height(3.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(colors.primary))
                androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
                Box(Modifier.width(26.dp).height(8.dp).clip(RoundedCornerShape(3.dp)).background(design.bubbleOut(dark)))
            }
        }
    }
}
