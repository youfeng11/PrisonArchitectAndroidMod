package com.paradoxplaza.prisonarchitect.patools.workshop

import android.text.format.Formatter
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.paradoxplaza.prisonarchitect.patools.*
import com.paradoxplaza.prisonarchitect.patools.R
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WorkshopDetails(item: WorkshopItem, canEdit: Boolean, showProgress: Boolean,
                             onBack: () -> Unit, download: (String) -> Unit, state: WorkshopDetailsUiState,
                             load: (String, Boolean) -> Unit, installed: Boolean, downloading: Boolean) {
    LaunchedEffect(item.id) { load(item.id, false) }
    val selected = state.detailId == item.id
    val details = state.details.takeIf { selected }
    val failed = state.detailFailure.takeIf { selected }
    val description = remember(details?.description) { details?.let { workshopDescription(it.description) } }
    val context = LocalContext.current
    val links = LocalUriHandler.current
    val locale = LocalConfiguration.current.locales[0]
    val dates = remember(locale) { DateFormat.getDateInstance(DateFormat.MEDIUM, locale) }
    Scaffold(modifier = Modifier.workshopSharedBounds(item.id, WorkshopSharedPart.Container),
        containerColor = MaterialTheme.colorScheme.surface,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(title = { Text(stringResource(R.string.mods_workshop_browse), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ms_arrow_back_24), stringResource(R.string.ws_back))
                    }
                })
        }, bottomBar = {
            ManagerPrimaryActionBar(R.drawable.ms_download_24,
                if (installed) R.string.ws_reinstall else R.string.mods_workshop_install,
                enabled = canEdit, onClick = { download(item.id) }, progress = showProgress,
                message = if (downloading) stringResource(R.string.ws_preparing_install) else null)
        }) { insets ->
        Column(Modifier.fillMaxSize().padding(insets).consumeWindowInsets(insets).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Column(Modifier.widthIn(max = 960.dp).fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(details?.title ?: item.title, Modifier.workshopSharedBounds(item.id, WorkshopSharedPart.Title),
                        style = MaterialTheme.typography.headlineSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
                        itemVerticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.ws_subscribers, details?.subscriptions ?: item.subscriptions),
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (installed) ManagerTag(stringResource(R.string.ws_installed))
                    }
                }
                WorkshopGallery(item, state, retry = { load(item.id, true) })
                state.visibleRequirements?.takeIf { selected }?.let { requirements ->
                    ManagerSection(stringResource(R.string.ws_dependencies)) {
                        if (requirements.dlc.isNotEmpty()) ModDlcNotice(
                            ModDlcWarning(emptyList(), emptyList(), requirements.dlc), detailed = true)
                        ModRequirementsNotice(requirements)
                    }
                }
                if (selected && state.galleryFailure != null) Text(stringResource(R.string.ws_requirements_unknown),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (details != null) {
                    ManagerSection(stringResource(R.string.ws_file_details)) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            FileFact(stringResource(R.string.ws_size_label), Formatter.formatFileSize(context, details.size))
                            if (details.created > 0) FileFact(stringResource(R.string.ws_created_label), dates.format(Date(details.created * 1000)))
                            if (details.updated > 0) FileFact(stringResource(R.string.ws_updated_label), dates.format(Date(details.updated * 1000)))
                        }
                        if (details.tags.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            details.tags.forEach { ManagerTag(it) }
                        }
                        if (details.creator.matches(Regex("[0-9]+"))) TextButton(onClick = {
                            links.openUri("https://steamcommunity.com/profiles/${details.creator}")
                        }) { ModActionLabel(R.drawable.ms_link_24, R.string.ws_author) }
                    }
                } else if (failed != null) {
                    ManagerSection(stringResource(R.string.ws_details_error)) {
                        Text(failed, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        OutlinedButton(onClick = { load(item.id, true) }) {
                            ModActionLabel(R.drawable.ms_refresh_24, R.string.mods_workshop_retry_list)
                        }
                    }
                } else LinearProgressIndicator(Modifier.fillMaxWidth())
                ManagerSection(stringResource(R.string.ws_description)) {
                    SelectionContainer(Modifier.widthIn(max = 720.dp)) {
                        if (description != null) Text(description, style = MaterialTheme.typography.bodyLarge)
                        else Text(item.description, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        }
    }
}

@Composable
private fun FileFact(label: String, value: String) {
    Column(Modifier.widthIn(min = 120.dp, max = 220.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}
