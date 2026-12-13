package com.octinix.sms.ui.common

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.octinix.sms.R
import com.octinix.sms.telephony.Sim

/** Chip showing the SIM a message goes out on; tapping it lists the SIMs. Draws nothing with fewer than two SIMs. */
@Composable
fun SimPicker(sims: List<Sim>, selectedSubId: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    if (sims.size < 2) return
    var open by remember { mutableStateOf(false) }
    val selected = sims.firstOrNull { it.subId == selectedSubId } ?: sims.first()
    Box(modifier) {
        AssistChip(onClick = { open = true }, label = { Text(selected.label, maxLines = 1) })
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            sims.forEach { sim ->
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.sim_picker, sim.label)) },
                    onClick = { onSelect(sim.subId); open = false },
                )
            }
        }
    }
}
