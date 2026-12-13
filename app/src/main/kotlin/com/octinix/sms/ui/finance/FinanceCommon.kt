package com.octinix.sms.ui.finance

import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Alignment
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.octinix.sms.R
import java.math.BigDecimal
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private const val EYE =
    "M12,4.5C7,4.5 2.73,7.61 1,12c1.73,4.39 6,7.5 11,7.5s9.27,-3.11 11,-7.5c-1.73,-4.39 -6,-7.5 -11,-7.5z" +
        "M12,17c-2.76,0 -5,-2.24 -5,-5s2.24,-5 5,-5 5,2.24 5,5 -2.24,5 -5,5z" +
        "M12,9c-1.66,0 -3,1.34 -3,3s1.34,3 3,3 3,-1.34 3,-3 -3,-3 -3,-3z"
private const val SLASH = "M3.3,4.7L4.7,3.3L20.7,19.3L19.3,20.7z"

private fun eyeIcon(slashed: Boolean): ImageVector = ImageVector.Builder(
    name = if (slashed) "EyeOff" else "Eye",
    defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f,
).apply {
    addPath(addPathNodes(EYE), fill = SolidColor(Color.Black), pathFillType = PathFillType.EvenOdd)
    if (slashed) addPath(addPathNodes(SLASH), fill = SolidColor(Color.Black))
}.build()

private val EYE_ON = eyeIcon(false)
private val EYE_OFF = eyeIcon(true)

private fun Context.fragmentActivity(): FragmentActivity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is FragmentActivity) return c
        c = c.baseContext
    }
    return null
}

/** The Show/Hide control for the top bar. Showing asks for the device lock. */
@Composable
fun RevealAction(reveal: FinanceReveal) {
    val shown by reveal.shown.collectAsState()
    val activity = LocalContext.current.fragmentActivity()
    val title = stringResource(R.string.finance_unlock_title)
    val label = stringResource(if (shown) R.string.finance_hide else R.string.finance_show)
    TextButton(onClick = {
        reveal.toggle { onSuccess -> if (activity != null) activity.requireDeviceLock(title, onSuccess) }
    }) {
        Icon(if (shown) EYE_OFF else EYE_ON, contentDescription = null)
        Text(label, modifier = Modifier.padding(start = 6.dp))
    }
}

/** Shown while Finance builds its first result: a centred spinner in the design's accent. */
@Composable
fun FinanceLoading() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
    }
}

/** Text for an amount: the figure, or the mask while hidden. */
@Composable
fun amountText(shown: Boolean, amount: BigDecimal?): String =
    if (!shown) stringResource(R.string.finance_masked) else amount?.let { formatRupees(it) }.orEmpty()

/** Black or white, whichever reads on [background]. */
fun contentOn(background: Color): Color = if (background.luminance() > 0.5f) Color.Black else Color.White

fun formatMillis(millis: Long, pattern: String, zone: ZoneId = ZoneId.systemDefault()): String =
    DateTimeFormatter.ofPattern(pattern, Locale.getDefault()).format(Instant.ofEpochMilli(millis).atZone(zone))
