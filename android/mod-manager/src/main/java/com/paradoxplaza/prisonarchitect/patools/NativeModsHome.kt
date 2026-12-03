package com.paradoxplaza.prisonarchitect.patools

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.paradoxplaza.prisonarchitect.patools.workshop.SteamWorkshop
import com.paradoxplaza.prisonarchitect.patools.workshop.WorkshopBrowser
import com.paradoxplaza.prisonarchitect.patools.workshop.WorkshopUiState
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NativeModsHome(state: NativeModsUiState, actions: NativeModsActions, snackbar: SnackbarHostState,
                        reorder: ModReorderState, details: (String) -> Unit, remove: (String) -> Unit,
                        workshop: WorkshopUiState, installed: Set<String>, pager: PagerState,
                        select: (SteamWorkshop.Item) -> Unit) {
    val scope = rememberCoroutineScope()
    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            Column {
                TopAppBar(
                    title = { Text(stringResource(R.string.mods_title)) },
                    actions = {
                        IconButton(onClick = actions.openRepository) {
                            Icon(painterResource(R.drawable.ic_github), stringResource(R.string.mods_open_repository))
                        }
                    },
                    windowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
                )
                ModDestinations(pager.currentPage == 1,
                    onInstalled = { scope.launch { pager.animateScrollToPage(0) } },
                    onWorkshop = { scope.launch { pager.animateScrollToPage(1) } })
            }
        },
    ) { insets ->
        HorizontalPager(pager, beyondViewportPageCount = 1, userScrollEnabled = reorder.dragging == null,
            modifier = Modifier.fillMaxSize().padding(insets).consumeWindowInsets(insets)) { page ->
            when (page) {
                0 -> Column(Modifier.fillMaxSize()) {
                    NativeModsList(
                        state = state,
                        actions = actions,
                        reorder = reorder,
                        showDetails = { details(it.directory.fileName.toString()) },
                        requestRemoval = { remove(it.directory.fileName.toString()) },
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                    )
                    PlayModBar(state, reorder.dragging == null, actions.play)
                }
                1 -> WorkshopBrowser(
                    state = workshop, showProgress = state.showProgress, installed = installed,
                    active = pager.currentPage == 1,
                    onShow = actions.showWorkshop, onSearch = actions.searchWorkshop,
                    onSort = actions.sortWorkshop, onPage = actions.pageWorkshop,
                    onRetry = actions.retryListing, onSelect = select,
                )
            }
        }
    }
}

@Composable
private fun PlayModBar(state: NativeModsUiState, idle: Boolean, play: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        Box(
            Modifier.fillMaxWidth().windowInsetsPadding(
                WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal),
            ),
            contentAlignment = Alignment.Center,
        ) {
            if (state.showProgress) {
                LinearProgressIndicator(Modifier.fillMaxWidth().align(Alignment.TopCenter))
            }
            Button(
                modifier = Modifier.widthIn(max = 740.dp).fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                enabled = state.canPlay && idle,
                onClick = play,
            ) {
                ModActionLabel(
                    R.drawable.ms_sports_esports_24,
                    if (state.needsRestart) R.string.mods_apply_and_play else R.string.mods_play,
                )
            }
        }
    }
}


@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ModDestinations(workshop: Boolean, onInstalled: () -> Unit, onWorkshop: () -> Unit) {
    PrimaryTabRow(selectedTabIndex = if (workshop) 1 else 0,
        modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
        Tab(selected = !workshop, onClick = onInstalled,
            text = { Text(stringResource(R.string.mods_installed)) },
            icon = { Icon(painterResource(R.drawable.ms_extension_24), null) })
        Tab(selected = workshop, onClick = onWorkshop,
            text = { Text(stringResource(R.string.mods_workshop_browse)) },
            icon = { Icon(painterResource(R.drawable.ms_storefront_24), null) })
    }
}
