package com.paradoxplaza.prisonarchitect.patools

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
internal fun NativeModCard(
    mod: InstalledMod,
    controlsEnabled: Boolean,
    showDragHandle: Boolean,
    canMoveToTop: Boolean,
    elevated: Boolean,
    thumbnailRevision: Int,
    onToggle: (Boolean) -> Unit,
    onMoveToTop: () -> Unit,
    onDetails: () -> Unit,
    onRemove: () -> Unit,
    priority: Int? = null,
    modifier: Modifier = Modifier,
) {
    var menuExpanded by rememberSaveable(mod.directory.toString()) { mutableStateOf(false) }
    LaunchedEffect(controlsEnabled) {
        if (!controlsEnabled) menuExpanded = false
    }
    Card(onClick = onDetails, enabled = controlsEnabled, modifier = modifier,
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = if (elevated)
            MaterialTheme.colorScheme.surfaceContainerHighest else MaterialTheme.colorScheme.surfaceContainerLow),
        elevation = CardDefaults.cardElevation(defaultElevation = if (elevated) 6.dp else 0.dp)) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val menu: @Composable () -> Unit = {
                Box {
                    IconButton(onClick = { menuExpanded = true }, enabled = controlsEnabled) {
                        Icon(painterResource(R.drawable.ms_more_vert_24), stringResource(R.string.mods_more_actions, mod.name))
                    }
                    DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                        if (mod.enabled) DropdownMenuItem(
                            text = { Text(stringResource(R.string.mods_move_to_top)) },
                            leadingIcon = { Icon(painterResource(R.drawable.ms_vertical_align_top_24), null) },
                            enabled = controlsEnabled && canMoveToTop,
                            onClick = { menuExpanded = false; onMoveToTop() })
                        DropdownMenuItem(text = { Text(stringResource(R.string.mods_details)) },
                            leadingIcon = { Icon(painterResource(R.drawable.ms_extension_24), null) },
                            enabled = controlsEnabled, onClick = { menuExpanded = false; onDetails() })
                        DropdownMenuItem(text = { Text(stringResource(R.string.mods_delete)) },
                            leadingIcon = { Icon(painterResource(R.drawable.ms_delete_24), null) },
                            colors = MenuDefaults.itemColors(textColor = MaterialTheme.colorScheme.error,
                                leadingIconColor = MaterialTheme.colorScheme.error),
                            enabled = controlsEnabled, onClick = { menuExpanded = false; onRemove() })
                    }
                }
            }
            val fontScale = LocalDensity.current.fontScale
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                if (maxWidth < 300.dp || fontScale >= 1.25f) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            ModThumbnail(mod.directory, thumbnailRevision)
                            ModIdentity(mod, Modifier.weight(1f))
                            menu()
                        }
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            if (priority != null) ModPriority(priority, showDragHandle, Modifier.weight(1f))
                            else Spacer(Modifier.weight(1f))
                            Text(stringResource(if (mod.enabled) R.string.mods_active else R.string.mods_inactive),
                                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.width(8.dp))
                            ModEnableSwitch(mod, controlsEnabled, onToggle)
                        }
                    }
                } else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    ModThumbnail(mod.directory, thumbnailRevision)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        ModIdentity(mod)
                        if (priority != null) ModPriority(priority, showDragHandle)
                    }
                    ModEnableSwitch(mod, controlsEnabled, onToggle)
                    menu()
                }
            }
            if (mod.dlcWarning != null || mod.requirements?.mods?.isNotEmpty() == true) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    mod.dlcWarning?.let { ModDlcNotice(it) }
                    mod.requirements?.mods?.takeIf { it.isNotEmpty() }?.let {
                        ManagerTag(stringResource(R.string.ws_required_mod_count, it.size))
                    }
                }
            }
        }
    }
}

@Composable
private fun ModIdentity(mod: InstalledMod, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(mod.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        val summary = listOf(mod.author, mod.version).filter { it.isNotBlank() }.joinToString(" · ")
        if (summary.isNotEmpty()) Text(summary, style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun ModPriority(priority: Int, showHandle: Boolean, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (showHandle) Icon(painterResource(R.drawable.ms_drag_indicator_24), stringResource(R.string.mods_drag_label),
            Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(stringResource(R.string.mods_priority_position, priority), style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ModEnableSwitch(mod: InstalledMod, enabled: Boolean, onToggle: (Boolean) -> Unit) {
    val label = stringResource(R.string.mods_enable_label, mod.name)
    Switch(checked = mod.enabled, enabled = enabled, onCheckedChange = onToggle,
        modifier = Modifier.semantics { contentDescription = label })
}

@Composable
internal fun ModActionLabel(@DrawableRes icon: Int, @StringRes label: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(20.dp))
        Text(stringResource(label))
    }
}
