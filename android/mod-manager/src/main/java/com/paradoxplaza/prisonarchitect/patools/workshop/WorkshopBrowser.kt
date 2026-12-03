package com.paradoxplaza.prisonarchitect.patools.workshop

import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.paradoxplaza.prisonarchitect.patools.R
import com.paradoxplaza.prisonarchitect.patools.ModActionLabel
import coil3.compose.AsyncImage
import androidx.compose.foundation.layout.*

import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WorkshopBrowser(
    state: WorkshopUiState,
    canEdit: Boolean,
    showProgress: Boolean,
    onBack: () -> Unit,
    onPaste: () -> Unit,
    onSelect: (SteamWorkshop.Item) -> Unit,
    onShow: (String) -> Unit,
    onSearch: (String) -> Unit,
    onSort: (String) -> Unit,
    onPage: (Int) -> Unit,
    onRetry: () -> Unit,
) {
    val (query, page, sort) = state.query
    var input by rememberSaveable { mutableStateOf(query) }
    val language = if (LocalConfiguration.current.locales[0].language == "zh") "schinese" else "english"
    LaunchedEffect(language) { onShow(language) }
    val keyboard = LocalSoftwareKeyboardController.current
    val search: () -> Unit = {
        onSearch(input)
        keyboard?.hide()
    }
    Scaffold(topBar = {
        TopAppBar(title = { Text(stringResource(R.string.mods_workshop_browse)) },
            navigationIcon = { IconButton(onClick = onBack) {
                Icon(painterResource(R.drawable.ms_arrow_back_24), stringResource(R.string.ws_back))
            } },
            actions = { IconButton(enabled = canEdit, onClick = onPaste) {
                Icon(painterResource(R.drawable.ms_link_24), stringResource(R.string.mods_workshop_paste))
            } })
    }) { insets ->
        Column(Modifier.fillMaxSize().padding(insets).padding(horizontal = 16.dp)) {
            SearchBar(
                state = rememberSearchBarState(),
                modifier = Modifier.fillMaxWidth(),
                inputField = {
                    SearchBarDefaults.InputField(
                        query = input, onQueryChange = { input = it }, onSearch = { search() },
                        expanded = false, onExpandedChange = {},
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text(stringResource(R.string.mods_workshop_search)) },
                        leadingIcon = { IconButton(onClick = search) {
                            Icon(painterResource(R.drawable.ms_search_24), stringResource(R.string.mods_workshop_search_go))
                        } },
                        trailingIcon = {
                            if (input.isNotEmpty() || query.isNotEmpty()) IconButton(onClick = {
                                input = ""
                                search()
                            }) {
                                Icon(painterResource(R.drawable.ms_close_24), stringResource(R.string.ws_clear_search))
                            }
                        },
                    )
                },
            )
            if (query.isEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((value, label) in listOf("trend" to R.string.ws_trending, "mostrecent" to R.string.ws_recent,
                    "totaluniquesubscribers" to R.string.ws_subscribed)) {
                    FilterChip(selected = sort == value, onClick = { onSort(value) },
                        label = { Text(stringResource(label)) })
                }
            }
            val grid = key(query, page, sort) { rememberLazyGridState() }
            if (showProgress || state.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            val current = state.result
            when {
                state.failure != null -> {
                    Text(stringResource(R.string.mods_workshop_list_error), modifier = Modifier.padding(vertical = 12.dp))
                    Text(state.failure, style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = onRetry) { ModActionLabel(R.drawable.ms_refresh_24, R.string.mods_workshop_retry_list) }
                }
                current != null -> key(query, page) {
                    LazyVerticalGrid(columns = GridCells.Adaptive(155.dp), state = grid,
                        modifier = Modifier.weight(1f), contentPadding = PaddingValues(vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (current.items.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                            Text(stringResource(R.string.mods_workshop_empty), Modifier.padding(16.dp))
                        }
                        items(current.items, key = { it.id }) { item ->
                            ElevatedCard(onClick = { onSelect(item) }) {
                                WorkshopCover(item, Modifier.fillMaxWidth().aspectRatio(1f))
                                Column(Modifier.padding(12.dp)) {
                                    Text(item.title, style = MaterialTheme.typography.titleSmall, minLines = 2,
                                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    Text(stringResource(R.string.ws_subscribers, item.subscriptions),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        IconButton(enabled = page > 1, onClick = { onPage(page - 1) }) {
                            Icon(painterResource(R.drawable.ms_chevron_left_24), stringResource(R.string.mods_workshop_previous))
                        }
                        Text(page.toString(), Modifier.align(androidx.compose.ui.Alignment.CenterVertically))
                        IconButton(enabled = page < current.lastPage, onClick = { onPage(page + 1) }) {
                            Icon(painterResource(R.drawable.ms_chevron_right_24), stringResource(R.string.mods_workshop_next))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WorkshopCover(item: SteamWorkshop.Item, modifier: Modifier) {
    Box(modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
        Icon(painterResource(R.drawable.ms_extension_24), null, tint = MaterialTheme.colorScheme.outline)
        AsyncImage(model = item.cover, contentDescription = null, modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Fit)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WorkshopDetails(item: SteamWorkshop.Item, canEdit: Boolean, showProgress: Boolean, onBack: () -> Unit, download: (String) -> Unit) {
    Scaffold(topBar = {
        TopAppBar(title = { Text(stringResource(R.string.mods_workshop_browse)) }, navigationIcon = {
            IconButton(onClick = onBack) { Icon(painterResource(R.drawable.ms_arrow_back_24), stringResource(R.string.ws_back)) }
        })
    }, bottomBar = {
        Surface(tonalElevation = 3.dp) {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp)) {
                if (showProgress) LinearProgressIndicator(Modifier.fillMaxWidth())
                Button(onClick = { download(item.id) }, enabled = canEdit, modifier = Modifier.fillMaxWidth()) {
                    ModActionLabel(R.drawable.ms_download_24, R.string.mods_workshop_download)
                }
            }
        }
    }) { insets ->
        Column(Modifier.fillMaxSize().padding(insets).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally) {
            WorkshopCover(item, Modifier.widthIn(max = 560.dp).fillMaxWidth().aspectRatio(1.6f))
            Column(Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(item.title, style = MaterialTheme.typography.headlineSmall)
                Text(stringResource(R.string.ws_subscribers, item.subscriptions), color = MaterialTheme.colorScheme.primary)
                HorizontalDivider()
                Text(item.description, style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}
