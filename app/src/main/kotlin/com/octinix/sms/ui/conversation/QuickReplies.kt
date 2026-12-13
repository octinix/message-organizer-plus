package com.octinix.sms.ui.conversation

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** The chip row shows only while the box is empty (blank counts as empty) and there is something to show. */
fun chipsVisible(text: String, replies: List<String>): Boolean = text.isBlank() && replies.isNotEmpty()

@Composable
fun QuickReplyRow(replies: List<String>, onPick: (String) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        replies.forEach { r -> SuggestionChip(onClick = { onPick(r) }, label = { Text(r) }) }
    }
}
