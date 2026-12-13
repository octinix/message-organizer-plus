package com.octinix.sms.ui.common

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.octinix.sms.ui.theme.LocalSmsDesign
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun Avatar(key: String, initials: String, modifier: Modifier = Modifier, size: Dp = 44.dp, photoUri: Uri? = null) {
    val design = LocalSmsDesign.current
    val shape = design.avatarShape
    val colors = design.avatarColor(key)
    val context = LocalContext.current
    val photo by produceState<ImageBitmap?>(null, photoUri) {
        value = if (photoUri == null) null else withContext(Dispatchers.IO) {
            try {
                context.contentResolver.openInputStream(photoUri)?.use { BitmapFactory.decodeStream(it) }?.asImageBitmap()
            } catch (e: Exception) {
                null
            }
        }
    }
    Box(
        modifier = modifier.size(size).clip(shape).background(colors.background),
        contentAlignment = Alignment.Center,
    ) {
        val bitmap = photo
        if (bitmap != null) {
            Image(bitmap, contentDescription = null, modifier = Modifier.size(size), contentScale = ContentScale.Crop)
        } else {
            Text(initials, color = colors.text, style = MaterialTheme.typography.titleSmall)
        }
    }
}
