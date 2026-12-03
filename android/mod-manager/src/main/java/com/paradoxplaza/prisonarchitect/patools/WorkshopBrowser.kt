package com.paradoxplaza.prisonarchitect.patools

import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class WorkshopQuery(val text: String, val page: Int, val language: String, val sort: String)

/** Holds the visible page while its Workshop entry is below the details entry. */
internal class WorkshopListing {
    private var lastPage by mutableStateOf<Pair<WorkshopQuery, SteamWorkshop.Page>?>(null)

    fun page(query: WorkshopQuery) = lastPage?.takeIf { it.first == query }?.second

    suspend fun load(query: WorkshopQuery) {
        if (page(query) != null) return
        val result = withContext(Dispatchers.IO) {
            SteamWorkshop.browse(query.text, query.page, query.language, query.sort)
        }
        lastPage = query to result
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WorkshopBrowser(state: NativeModsUiState, listing: WorkshopListing, onBack: () -> Unit,
                             onPaste: () -> Unit, onSelect: (SteamWorkshop.Item) -> Unit) {
    var input by rememberSaveable { mutableStateOf("") }
    var query by rememberSaveable { mutableStateOf("") }
    var page by rememberSaveable { mutableIntStateOf(1) }
    var retry by remember { mutableIntStateOf(0) }
    var sort by rememberSaveable { mutableStateOf("trend") }
    val language = if (LocalConfiguration.current.locales[0].language == "zh") "schinese" else "english"
    val request = WorkshopQuery(query, page, language, sort)
    val result = listing.page(request)
    var failure by remember(request, retry) { mutableStateOf<String?>(null) }
    val keyboard = LocalSoftwareKeyboardController.current
    val search = {
        query = input.trim()
        page = 1
        keyboard?.hide()
        Unit
    }

    LaunchedEffect(listing, request, retry) {
        try {
            listing.load(request)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Exception) {
            android.util.Log.w("PAToolsMods", "Workshop browse failed", error)
            val reason = error.cause ?: error
            failure = reason.localizedMessage ?: reason.javaClass.simpleName
        }
    }
    Scaffold(topBar = {
        TopAppBar(title = { Text(stringResource(R.string.mods_workshop_browse)) },
            navigationIcon = { IconButton(onClick = onBack) {
                Icon(painterResource(R.drawable.ms_arrow_back_24), stringResource(R.string.ws_back))
            } },
            actions = { IconButton(enabled = state.canEdit, onClick = onPaste) {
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
                    FilterChip(selected = sort == value, onClick = { sort = value; page = 1 },
                        label = { Text(stringResource(label)) })
                }
            }
            val grid = key(query, page, sort) { rememberLazyGridState() }
            if (state.showProgress || result == null && failure == null) LinearProgressIndicator(Modifier.fillMaxWidth())
            val current = result
            when {
                failure != null -> {
                    Text(stringResource(R.string.mods_workshop_list_error), modifier = Modifier.padding(vertical = 12.dp))
                    Text(failure.orEmpty(), style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = { retry++ }) { ModActionLabel(R.drawable.ms_refresh_24, R.string.mods_workshop_retry_list) }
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
                        IconButton(enabled = page > 1, onClick = { page-- }) {
                            Icon(painterResource(R.drawable.ms_chevron_left_24), stringResource(R.string.mods_workshop_previous))
                        }
                        Text(page.toString(), Modifier.align(androidx.compose.ui.Alignment.CenterVertically))
                        IconButton(enabled = page < current.lastPage, onClick = { page++ }) {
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
internal fun WorkshopDetails(item: SteamWorkshop.Item, state: NativeModsUiState, onBack: () -> Unit, download: (String) -> Unit) {
    Scaffold(topBar = {
        TopAppBar(title = { Text(stringResource(R.string.mods_workshop_browse)) }, navigationIcon = {
            IconButton(onClick = onBack) { Icon(painterResource(R.drawable.ms_arrow_back_24), stringResource(R.string.ws_back)) }
        })
    }, bottomBar = {
        Surface(tonalElevation = 3.dp) {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp)) {
                if (state.showProgress) LinearProgressIndicator(Modifier.fillMaxWidth())
                Button(onClick = { download(item.id) }, enabled = state.canEdit, modifier = Modifier.fillMaxWidth()) {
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
