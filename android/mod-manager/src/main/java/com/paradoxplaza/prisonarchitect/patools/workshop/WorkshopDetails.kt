package com.paradoxplaza.prisonarchitect.patools.workshop

import android.text.format.Formatter
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.paradoxplaza.prisonarchitect.patools.ModActionLabel
import com.paradoxplaza.prisonarchitect.patools.R
import com.paradoxplaza.prisonarchitect.patools.ModRequirementsNotice
import com.paradoxplaza.prisonarchitect.patools.ModDlcWarning
import com.paradoxplaza.prisonarchitect.patools.ModDlcNotice
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WorkshopDetails(item: SteamWorkshop.Item, canEdit: Boolean, showProgress: Boolean,
                             onBack: () -> Unit, download: (String) -> Unit, state: WorkshopDetailsUiState,
                             load: (String, Boolean) -> Unit, installed: Boolean, downloading: Boolean) {
    LaunchedEffect(item.id) { load(item.id, false) }
    val details = state.details.takeIf { state.detailId == item.id }
    val failed = state.detailFailure.takeIf { state.detailId == item.id }
    val description = remember(details?.description) { details?.let { workshopDescription(it.description) } }
    val context = LocalContext.current
    val links = LocalUriHandler.current
    val dates = remember { DateFormat.getDateInstance(DateFormat.MEDIUM) }
    Scaffold(contentWindowInsets = WindowInsets.safeDrawing, topBar = {
        TopAppBar(title = { Text(stringResource(R.string.mods_workshop_browse)) }, navigationIcon = {
            IconButton(onClick = onBack) { Icon(painterResource(R.drawable.ms_arrow_back_24), stringResource(R.string.ws_back)) }
        })
    }, bottomBar = {
        Surface(tonalElevation = 3.dp) {
            Column(Modifier.fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                .padding(16.dp)) {
                if (showProgress) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (downloading) Text(stringResource(R.string.ws_downloading), Modifier.padding(vertical = 8.dp),
                    style = MaterialTheme.typography.bodyMedium)
                Button(onClick = { download(item.id) }, enabled = canEdit, modifier = Modifier.fillMaxWidth()) {
                    ModActionLabel(R.drawable.ms_download_24, if (installed) R.string.ws_download_again else R.string.mods_workshop_download)
                }
            }
        }
    }) { insets ->
        Column(Modifier.fillMaxSize().padding(insets).consumeWindowInsets(insets).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally) {
            WorkshopGallery(item, state, retry = { load(item.id, true) })
            Column(Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(details?.title ?: item.title, style = MaterialTheme.typography.headlineSmall)
                Text(stringResource(R.string.ws_subscribers, item.subscriptions), color = MaterialTheme.colorScheme.primary)
                if (installed) Text(stringResource(R.string.ws_installed), color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.labelLarge)
                state.requirements?.takeIf { state.detailId == item.id }?.let { requirements ->
                    if (requirements.dlc.isNotEmpty()) {
                        ModDlcNotice(ModDlcWarning(emptyList(), emptyList(), requirements.dlc), detailed = true)
                    }
                    ModRequirementsNotice(requirements)
                }
                if (state.detailId == item.id && state.galleryFailure != null) {
                    Text(stringResource(R.string.ws_requirements_unknown), style = MaterialTheme.typography.bodySmall)
                }
                if (details != null) {
                    HorizontalDivider()
                    Text(stringResource(R.string.ws_file_details), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.ws_file_size, Formatter.formatFileSize(context, details.size)))
                    if (details.created > 0) Text(stringResource(R.string.ws_created, dates.format(Date(details.created * 1000))))
                    if (details.updated > 0) Text(stringResource(R.string.ws_updated, dates.format(Date(details.updated * 1000))))
                    if (details.tags.isNotEmpty()) Text(details.tags.joinToString(" · "), style = MaterialTheme.typography.labelLarge)
                    if (details.creator.matches(Regex("[0-9]+"))) TextButton(onClick = {
                        links.openUri("https://steamcommunity.com/profiles/${details.creator}")
                    }) { ModActionLabel(R.drawable.ms_link_24, R.string.ws_author) }
                } else if (failed != null) {
                    Text(stringResource(R.string.ws_details_error))
                    Text(failed, style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = { load(item.id, true) }) { ModActionLabel(R.drawable.ms_refresh_24, R.string.mods_workshop_retry_list) }
                } else {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
                HorizontalDivider()
                Text(stringResource(R.string.ws_description), style = MaterialTheme.typography.titleMedium)
                if (description != null) Text(description, style = MaterialTheme.typography.bodyLarge)
                else Text(item.description, style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}
