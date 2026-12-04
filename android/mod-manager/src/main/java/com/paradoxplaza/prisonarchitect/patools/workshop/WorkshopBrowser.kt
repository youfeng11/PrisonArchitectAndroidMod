package com.paradoxplaza.prisonarchitect.patools.workshop

import androidx.compose.foundation.background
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
    showProgress: Boolean,
    active: Boolean,
    installed: Set<String>,
    onSelect: (WorkshopItem) -> Unit,
    onShow: (String) -> Unit,
    onSearch: (String) -> Unit,
    onSort: (String) -> Unit,
    onPage: (Int) -> Unit,
    onRetry: () -> Unit,
) {
    val (query, page, sort) = state.query
    var input by rememberSaveable { mutableStateOf(query) }
    var searchFocused by remember { mutableStateOf(false) }
    val language = if (LocalConfiguration.current.locales[0].language == "zh") "schinese" else "english"
    LaunchedEffect(language, active) { if (active) onShow(language) }
    val keyboard = LocalSoftwareKeyboardController.current
    val search: () -> Unit = {
        onSearch(input)
        searchFocused = false
        keyboard?.hide()
    }
    Column(Modifier.fillMaxSize()
        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
        .padding(horizontal = 16.dp)) {
            DockedSearchBar(
                expanded = false,
                onExpandedChange = {},
                modifier = Modifier.fillMaxWidth(),
                inputField = {
                    SearchBarDefaults.InputField(
                        enabled = active,
                        query = input, onQueryChange = { input = it }, onSearch = { search() },
                        expanded = searchFocused, onExpandedChange = { searchFocused = it },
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
            ) {}
            if (query.isEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((value, label) in listOf("trend" to R.string.ws_trending, "mostrecent" to R.string.ws_recent,
                    "totaluniquesubscribers" to R.string.ws_subscribed)) {
                    FilterChip(selected = sort == value, onClick = { onSort(value) },
                        label = { Text(stringResource(label)) })
                }
            }
            val grid = key(query, page, sort) { rememberLazyGridState() }
            if (showProgress) LinearProgressIndicator(Modifier.fillMaxWidth())
            val current = state.result
            when {
                state.failure != null -> {
                    var expanded by rememberSaveable { mutableStateOf(false) }
                    Column(Modifier.weight(1f).fillMaxWidth().padding(24.dp),
                        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(stringResource(R.string.mods_workshop_list_error), style = MaterialTheme.typography.titleMedium)
                        TextButton(onClick = onRetry) { ModActionLabel(R.drawable.ms_refresh_24, R.string.mods_workshop_retry_list) }
                        TextButton(onClick = { expanded = !expanded }) { Text(stringResource(R.string.ws_error_details)) }
                        if (expanded) Text(state.failure, style = MaterialTheme.typography.bodySmall)
                    }
                }
                state.loading -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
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
                                    if (item.id in installed) Text(stringResource(R.string.ws_installed),
                                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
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


@Composable
private fun WorkshopCover(item: WorkshopItem, modifier: Modifier) {
    Box(modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
        Icon(painterResource(R.drawable.ms_extension_24), null, tint = MaterialTheme.colorScheme.outline)
        AsyncImage(model = item.cover, contentDescription = null, modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Fit)
    }
}
