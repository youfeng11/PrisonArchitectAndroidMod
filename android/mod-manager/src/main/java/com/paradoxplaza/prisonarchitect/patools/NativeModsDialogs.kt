package com.paradoxplaza.prisonarchitect.patools

import android.content.ClipData
import android.content.ClipboardManager
import androidx.annotation.StringRes
import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp

@Composable
internal fun ModErrorDialog(message: String, details: String, onClose: () -> Unit, onRetry: (() -> Unit)? = null) {
    val context = LocalContext.current
    val title = stringResource(R.string.mods_error_title)
    var expanded by rememberSaveable { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onClose,
        icon = { Icon(painterResource(R.drawable.ic_dlc_warning), null, tint = MaterialTheme.colorScheme.error) },
        title = { Text(title) },
        text = {
            SelectionContainer {
                Column(
                    Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(message)
                    if (onRetry != null) OutlinedButton(onClick = onRetry) { Text(stringResource(R.string.mods_workshop_retry_install)) }
                    if (details.isNotBlank()) TextButton(onClick = { expanded = !expanded }) { Text(stringResource(R.string.ws_error_details)) }
                    if (expanded && details.isNotBlank()) Text(
                        details,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.mods_close)) } },
        dismissButton = {
            TextButton(onClick = {
                context.getSystemService(ClipboardManager::class.java).setPrimaryClip(
                    ClipData.newPlainText(title, if (details.isBlank()) message else "$message\n\n$details"),
                )
            }) { Text(stringResource(R.string.mods_copy_error)) }
        },
    )
}

@Composable
internal fun ModConfirmationDialog(
    @StringRes title: Int,
    message: String,
    @StringRes confirmLabel: Int,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    confirmEnabled: Boolean = true,
    @StringRes cancelLabel: Int = R.string.mods_cancel,
    onCancel: () -> Unit = onDismiss,
    @DrawableRes icon: Int? = null,
    destructive: Boolean = false,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = icon?.let { resource -> { Icon(painterResource(resource), null) } },
        title = { Text(stringResource(title)) },
        text = { Text(message) },
        confirmButton = {
            TextButton(onClick = onConfirm, enabled = confirmEnabled,
                colors = ButtonDefaults.textButtonColors(contentColor = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)) {
                Text(stringResource(confirmLabel))
            }
        },
        dismissButton = {
            TextButton(onClick = onCancel) { Text(stringResource(cancelLabel)) }
        },
    )
}

@Composable
internal fun ModInstallDialog(
    name: String,
    warning: ModDlcWarning?,
    replacing: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    requirements: WorkshopRequirements? = null,
) {
    val confirmLabel = when {
        warning == null -> if (replacing) R.string.mods_replace else R.string.mods_import
        replacing -> R.string.mods_dlc_replace_anyway
        else -> R.string.mods_dlc_install_anyway
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(painterResource(R.drawable.ms_add_24), null) },
        title = { Text(stringResource(if (replacing) R.string.mods_replace_title else R.string.mods_import)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(if (replacing) stringResource(R.string.mods_replace_message, name) else name)
                warning?.let { ModDlcNotice(it, detailed = true) }
                requirements?.let { ModRequirementsNotice(it) }
            }
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text(stringResource(confirmLabel)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.mods_cancel)) } },
    )
}

@Composable
internal fun ModDetailsDialog(mod: InstalledMod, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        icon = { Icon(painterResource(R.drawable.ms_extension_24), null) },
        title = { Text(mod.name) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                mod.dlcWarning?.let { ModDlcNotice(it, detailed = true) }
                mod.requirements?.let { ModRequirementsNotice(it) }
                if (mod.author.isNotBlank()) Text(stringResource(R.string.mods_author, mod.author))
                if (mod.version.isNotBlank()) Text(stringResource(R.string.mods_version, mod.version))
                if (mod.date.isNotBlank()) Text(stringResource(R.string.mods_date, mod.date))
                Text(mod.description.ifBlank { stringResource(R.string.mods_no_description) })
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.mods_close)) } },
    )
}
