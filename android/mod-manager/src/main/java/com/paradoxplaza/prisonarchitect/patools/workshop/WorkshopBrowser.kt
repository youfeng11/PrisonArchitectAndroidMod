package com.paradoxplaza.prisonarchitect.patools.workshop

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.paradoxplaza.prisonarchitect.patools.ManagerStateMessage
import com.paradoxplaza.prisonarchitect.patools.ManagerTag
import com.paradoxplaza.prisonarchitect.patools.ModActionLabel
import com.paradoxplaza.prisonarchitect.patools.R
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WorkshopBrowser(
    state: WorkshopUiState,
    showProgress: Boolean,
    active: Boolean,
    installed: Set<String>,
    onSelect: (WorkshopItem) -> Unit,
    actions: WorkshopActions,
) {
    val (query, page, sort) = state.query
    val input = rememberTextFieldState(initialText = query)
    val searchState = rememberSearchBarState()
    val scope = rememberCoroutineScope()
    var showErrorDetails by rememberSaveable(query, page) { mutableStateOf(false) }
    val language = if (LocalConfiguration.current.locales[0].language == "zh") "schinese" else "english"
    LaunchedEffect(language, active) { if (active) actions.show(language) }
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val dismissSearch: () -> Unit = {
        focusManager.clearFocus(force = true)
        keyboard?.hide()
        scope.launch { searchState.snapTo(0f) }
    }
    val search: () -> Unit = {
        dismissSearch()
        actions.search(input.text.toString())
    }
    LaunchedEffect(active) { if (!active) dismissSearch() }
    // The keyboard resizes the page; system bars only inset controls and scrollable content.
    val bottomInsets = WindowInsets.safeDrawing.exclude(WindowInsets.ime).only(WindowInsetsSides.Bottom)
    val bottomPadding = bottomInsets.asPaddingValues().calculateBottomPadding()
    Box(Modifier.fillMaxSize().imePadding(),
        contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 1120.dp).fillMaxSize().padding(horizontal = 16.dp)) {
            // Results remain in the grid, so editing stays inline rather than in an
            // expanded search dialog. The collapsed SearchBar API disables its IME.
            val searchColors = SearchBarDefaults.colors()
            Surface(shape = SearchBarDefaults.dockedShape, color = searchColors.containerColor,
                tonalElevation = SearchBarDefaults.TonalElevation,
                shadowElevation = SearchBarDefaults.ShadowElevation,
                modifier = Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(top = 8.dp, bottom = 4.dp),
            ) {
                SearchBarDefaults.InputField(enabled = active, textFieldState = input, searchBarState = searchState,
                    onSearch = { search() },
                    // Restored navigation focus must not reopen a dismissed keyboard.
                    // State-based fields still show it when the user taps the input.
                    keyboardOptions = KeyboardOptions(showKeyboardOnFocus = false),
                    shape = SearchBarDefaults.dockedShape, colors = searchColors.inputFieldColors,
                    placeholder = { Text(stringResource(R.string.mods_workshop_search)) },
                    leadingIcon = {
                        IconButton(onClick = search, enabled = active) {
                            Icon(painterResource(R.drawable.ms_search_24), stringResource(R.string.mods_workshop_search_go))
                        }
                    }, trailingIcon = {
                        if (input.text.isNotEmpty() || query.isNotEmpty()) IconButton(onClick = {
                            input.edit { replace(0, length, "") }
                            search()
                        }, enabled = active) {
                            Icon(painterResource(R.drawable.ms_close_24), stringResource(R.string.ws_clear_search))
                        }
                    })
            }
            WorkshopFilters(state.filters, active, actions.sort, actions.period)
            val grid = key(query, page, sort, state.query.period) { rememberLazyGridState() }
            if (showProgress) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
            val current = state.result
            when {
                state.failure != null -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Column(Modifier.widthIn(max = 640.dp).verticalScroll(rememberScrollState()),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        ManagerStateMessage(R.drawable.ic_dlc_warning, stringResource(R.string.mods_workshop_list_error))
                        FilledTonalButton(onClick = actions.retry) {
                            ModActionLabel(R.drawable.ms_refresh_24, R.string.mods_workshop_retry_list)
                        }
                        TextButton(onClick = { showErrorDetails = !showErrorDetails }) { Text(stringResource(R.string.ws_error_details)) }
                        if (showErrorDetails) Text(state.failure, Modifier.padding(16.dp),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                state.loading -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                current != null && current.items.isEmpty() -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    ManagerStateMessage(R.drawable.ms_search_24, stringResource(R.string.mods_workshop_empty),
                        stringResource(R.string.ws_empty_suggestion))
                }
                current != null -> Box(Modifier.weight(1f).fillMaxWidth()) {
                    var paginationHeight by remember { mutableIntStateOf(0) }
                    val paginationSpace = with(LocalDensity.current) { paginationHeight.toDp() }
                    LazyVerticalGrid(columns = GridCells.Adaptive(160.dp), state = grid,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(top = 12.dp,
                            bottom = paginationSpace + FloatingToolbarDefaults.ScreenOffset + 16.dp + bottomPadding),
                        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(current.items, key = { it.id }) { item ->
                            WorkshopCard(item, item.id in installed, onClick = {
                                dismissSearch()
                                onSelect(item)
                            })
                        }
                    }
                    WorkshopPagination(page, current.lastPage, actions.goToPage,
                        Modifier.align(Alignment.BottomCenter).windowInsetsPadding(bottomInsets)
                            .padding(bottom = FloatingToolbarDefaults.ScreenOffset)
                            .onSizeChanged { paginationHeight = it.height })
                }
            }
        }
    }
}

@Composable
private fun WorkshopCard(item: WorkshopItem, installed: Boolean, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = Modifier.workshopSharedBounds(item.id, WorkshopSharedPart.Container),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f)) {
            WorkshopImage(item.cover, null, Modifier.workshopSharedBounds(item.id, WorkshopSharedPart.Cover).fillMaxSize())
            if (installed) ManagerTag(stringResource(R.string.ws_installed), Modifier.align(Alignment.TopStart).padding(8.dp))
        }
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val titleHeight = with(LocalDensity.current) { (MaterialTheme.typography.titleSmall.lineHeight * 2).toDp() }
            Box(Modifier.heightIn(min = titleHeight)) {
                Text(item.title, Modifier.workshopSharedBounds(item.id, WorkshopSharedPart.Title),
                    style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Text(stringResource(R.string.ws_subscribers, item.subscriptions), style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun WorkshopPagination(page: Int, lastPage: Int, onPage: (Int) -> Unit, modifier: Modifier = Modifier) {
    HorizontalFloatingToolbar(expanded = true, modifier = modifier.widthIn(max = 360.dp)) {
        IconButton(enabled = page > 1, onClick = { onPage(page - 1) }) {
            Icon(painterResource(R.drawable.ms_chevron_left_24), stringResource(R.string.mods_workshop_previous))
        }
        Text(stringResource(R.string.ws_page, page, lastPage),
            Modifier.weight(1f, fill = false).align(Alignment.CenterVertically).padding(horizontal = 12.dp),
            style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
        IconButton(enabled = page < lastPage, onClick = { onPage(page + 1) }) {
            Icon(painterResource(R.drawable.ms_chevron_right_24), stringResource(R.string.mods_workshop_next))
        }
    }
}
