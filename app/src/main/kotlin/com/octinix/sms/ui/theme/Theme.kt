package com.octinix.sms.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import android.app.Activity
import android.os.Build
import androidx.compose.ui.graphics.luminance
import androidx.core.view.WindowCompat
import com.octinix.sms.data.DarkMode

@Composable
fun SmsTheme(
    design: SmsDesign = Designs.CLASSIC,
    darkMode: DarkMode = DarkMode.SYSTEM,
    content: @Composable () -> Unit,
) {
    val dark = resolveDark(darkMode, design.supportedModes, isSystemInDarkTheme())
    val view = LocalView.current
    if (!view.isInEditMode) {
        // Set on every change so nothing carries over from the previous design. Classic keeps the window theme's light icons.
        // Only from API 35 (edge to edge) does the app's own background sit under the status bar; before that the bar stays black.
        val darkIcons = design.id != Designs.CLASSIC.id && Build.VERSION.SDK_INT >= 35 &&
            design.colors(dark).background.luminance() >= 0.5f
        SideEffect {
            (view.context as? Activity)?.window?.let { WindowCompat.getInsetsController(it, view).isAppearanceLightStatusBars = darkIcons }
        }
    }
    CompositionLocalProvider(LocalSmsDesign provides design, LocalSmsDark provides dark) {
        MaterialTheme(colorScheme = design.colors(dark), typography = design.typography, shapes = design.shapes, content = content)
    }
}
