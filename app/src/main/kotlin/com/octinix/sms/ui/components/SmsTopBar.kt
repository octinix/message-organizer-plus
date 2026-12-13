package com.octinix.sms.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.octinix.sms.R
import com.octinix.sms.ui.theme.LocalSmsDark
import com.octinix.sms.ui.theme.LocalSmsDesign
import com.octinix.sms.ui.theme.TopBarVariant

/**
 * Draws bar actions in [fg], the colour of the band they sit on. Icons already follow the bar's content colour,
 * but a TextButton (such as Finance's Show/Hide) takes the theme's primary, which is the band's own colour here,
 * so primary is swapped for [fg] inside the actions.
 */
@Composable
private fun RowScope.OnBand(fg: androidx.compose.ui.graphics.Color, content: @Composable RowScope.() -> Unit) {
    MaterialTheme(
        colorScheme = MaterialTheme.colorScheme.copy(primary = fg),
        typography = MaterialTheme.typography,
        shapes = MaterialTheme.shapes,
    ) { content() }
}

/**
 * The screen top bar (title, optional back arrow, actions), drawn in the current design's [TopBarVariant].
 * [onSearch] is only used by SEARCH on a screen without a back arrow, where it opens search from the bar's field.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SmsTopBar(
    title: String,
    onBack: (() -> Unit)? = null,
    onSearch: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val design = LocalSmsDesign.current
    val back: @Composable () -> Unit = {
        if (onBack != null) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
            }
        }
    }
    val titleText: @Composable () -> Unit = {
        Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = design.titleStyle)
    }
    when (design.topBarVariant) {
        TopBarVariant.STANDARD -> TopAppBar(title = titleText, navigationIcon = back, actions = actions)

        TopBarVariant.BAND -> {
            val fg = MaterialTheme.colorScheme.onPrimary
            TopAppBar(
                title = titleText,
                navigationIcon = back,
                actions = { OnBand(fg) { actions() } },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = design.band(LocalSmsDark.current) ?: MaterialTheme.colorScheme.primary,
                    titleContentColor = fg,
                    navigationIconContentColor = fg,
                    actionIconContentColor = fg,
                ),
            )
        }

        TopBarVariant.LARGE -> Surface(color = MaterialTheme.colorScheme.background) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    back()
                    Box(modifier = Modifier.weight(1f))
                    actions()
                }
                Text(
                    title,
                    modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = design.titleStyle,
                )
                if (design.topBarRule) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }

        TopBarVariant.SEARCH -> if (onBack == null && onSearch != null) {
            Surface(color = MaterialTheme.colorScheme.background) {
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Surface(
                        onClick = onSearch,
                        modifier = Modifier.weight(1f).height(48.dp),
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                Icons.Default.Search,
                                contentDescription = stringResource(R.string.action_search),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                title,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    actions()
                }
            }
        } else {
            TopAppBar(title = titleText, navigationIcon = back, actions = actions)
        }
    }
}
