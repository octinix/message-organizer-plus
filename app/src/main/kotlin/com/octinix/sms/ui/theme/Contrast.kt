package com.octinix.sms.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

/** WCAG contrast ratio between two colours, 1 to 21. */
fun contrast(a: Color, b: Color): Float {
    val hi = maxOf(a.luminance(), b.luminance())
    val lo = minOf(a.luminance(), b.luminance())
    return (hi + 0.05f) / (lo + 0.05f)
}

/** Light and dark notification shade colours to check text against; set by the system, so these are the lightest and darkest it uses. */
val NotificationShadeLight = Color(0xFFF2F2F2)
val NotificationShadeDark = Color(0xFF2B2B2B)

/**
 * The colour for notification text or icons: [design] when this design ships the shade's mode and the colour reads on the shade (4.5:1),
 * otherwise [fallback], the plain resource colour made for that mode. The shade follows the system, not the design.
 */
fun notificationColor(design: Color, designHasMode: Boolean, fallback: Color, shadeDark: Boolean): Color {
    val shade = if (shadeDark) NotificationShadeDark else NotificationShadeLight
    return if (designHasMode && contrast(design, shade) >= 4.5f) design else fallback
}

/** Whether this design has colours for the light or dark mode. */
fun SmsDesign.hasMode(dark: Boolean): Boolean = when (supportedModes) {
    SupportedModes.LIGHT_ONLY -> !dark
    SupportedModes.DARK_ONLY -> dark
    SupportedModes.LIGHT_AND_DARK -> true
}
