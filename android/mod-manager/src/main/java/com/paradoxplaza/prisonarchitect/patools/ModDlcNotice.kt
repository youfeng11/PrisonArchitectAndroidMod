package com.paradoxplaza.prisonarchitect.patools

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

@Composable
internal fun ModDlcNotice(warning: ModDlcWarning, detailed: Boolean = false, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
    ) {
        Column(
            modifier = Modifier.padding(
                horizontal = if (detailed) 12.dp else 8.dp,
                vertical = if (detailed) 10.dp else 4.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painterResource(R.drawable.ic_dlc_warning),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    stringResource(if (warning.declared.isEmpty() && warning.workshop.isEmpty()) R.string.mods_dlc_possible else R.string.mods_dlc_required),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
            if (detailed) {
                if (warning.workshop.isNotEmpty()) Text(
                    stringResource(R.string.mods_dlc_workshop, warning.workshop.joinToString("\n")),
                    style = MaterialTheme.typography.bodySmall,
                )
                if (warning.declared.isNotEmpty()) {
                    Text(
                        stringResource(R.string.mods_dlc_declared, warning.declared.joinToString("\n")),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                if (warning.signals.isNotEmpty()) {
                    Text(
                        stringResource(R.string.mods_dlc_files, warning.signals.joinToString("\n")),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Text(stringResource(R.string.mods_dlc_impact), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
