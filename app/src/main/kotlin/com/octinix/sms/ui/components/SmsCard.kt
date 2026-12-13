package com.octinix.sms.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.octinix.sms.ui.theme.CardStyle
import com.octinix.sms.ui.theme.LocalSmsDesign

/** A dashed outline following [shape], drawn above the content so a card fill cannot hide it. */
internal fun Modifier.dashedBorder(color: Color, shape: Shape, width: Dp = 1.dp): Modifier =
    drawWithContent {
        drawContent()
        val w = width.toPx()
        val outline = shape.createOutline(Size(size.width - w, size.height - w), layoutDirection, this)
        translate(w / 2, w / 2) {
            drawOutline(outline, color, style = Stroke(w, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))))
        }
    }

/**
 * A Finance card drawn in the design's [CardStyle]. [containerColor] and [contentColor] override the fill
 * (used by bank coloured cards); every style keeps that fill and adds its own edge treatment.
 */
@Composable
fun SmsCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    containerColor: Color? = null,
    contentColor: Color? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val design = LocalSmsDesign.current
    val scheme = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.medium
    when (design.cardStyle) {
        CardStyle.FILLED -> StyledCard(modifier, onClick, shape, containerColor, contentColor, null, content)
        CardStyle.OUTLINED -> StyledCard(modifier, onClick, shape, containerColor ?: scheme.surface, contentColor, BorderStroke(1.dp, scheme.outlineVariant), content)
        CardStyle.RULE -> StyledCard(
            modifier.drawWithContent {
                drawContent()
                drawRect(scheme.onSurface, size = Size(size.width, 2.dp.toPx()))
            },
            onClick, RoundedCornerShape(0.dp), containerColor ?: scheme.surface,
            contentColor ?: if (containerColor == null) scheme.onSurface else null, null, content,
        )
        // propagateMinConstraints makes the card fill the Box, so the shadow and the card are the same size.
        CardStyle.CLAY -> Box(
            modifier.shadow(
                elevation = 10.dp, shape = shape, clip = false,
                ambientColor = scheme.primary.copy(alpha = 0.30f), spotColor = scheme.primary.copy(alpha = 0.45f),
            ),
            propagateMinConstraints = true,
        ) {
            StyledCard(Modifier, onClick, shape, containerColor ?: scheme.surface, contentColor ?: if (containerColor == null) scheme.onSurface else null, null, content)
        }
        CardStyle.DASHED -> StyledCard(
            modifier.dashedBorder(scheme.outline, shape),
            onClick, shape, containerColor ?: scheme.surface, contentColor, null, content,
        )
    }
}

@Composable
private fun StyledCard(
    modifier: Modifier,
    onClick: (() -> Unit)?,
    shape: Shape,
    container: Color?,
    content: Color?,
    border: BorderStroke?,
    body: @Composable ColumnScope.() -> Unit,
) {
    val colors = if (container == null && content == null) {
        CardDefaults.cardColors()
    } else {
        val c = container ?: CardDefaults.cardColors().containerColor
        val fg = content ?: androidx.compose.material3.contentColorFor(c)
        CardDefaults.cardColors(containerColor = c, contentColor = fg)
    }
    if (onClick != null) Card(onClick, modifier, shape = shape, colors = colors, border = border, content = body)
    else Card(modifier, shape = shape, colors = colors, border = border, content = body)
}
