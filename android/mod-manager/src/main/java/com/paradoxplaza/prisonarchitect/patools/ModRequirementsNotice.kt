package com.paradoxplaza.prisonarchitect.patools

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

@Composable
internal fun ModRequirementsNotice(requirements: WorkshopRequirements) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (!requirements.checked) {
            Text(stringResource(R.string.ws_requirements_unknown), style = MaterialTheme.typography.bodySmall)
        } else if (requirements.mods.isNotEmpty()) {
            Text(stringResource(R.string.ws_required_mods), style = MaterialTheme.typography.titleSmall)
            for (mod in requirements.mods) Text("${mod.name} (${mod.id})", style = MaterialTheme.typography.bodyMedium)
        } else if (requirements.dlc.isEmpty()) {
            Text(stringResource(R.string.ws_requirements_none), style = MaterialTheme.typography.bodySmall)
        }
    }
}
