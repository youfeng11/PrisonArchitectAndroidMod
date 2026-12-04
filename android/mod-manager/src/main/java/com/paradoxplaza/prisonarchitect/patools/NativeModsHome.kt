package com.paradoxplaza.prisonarchitect.patools

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import com.paradoxplaza.prisonarchitect.patools.workshop.WorkshopBrowser
import com.paradoxplaza.prisonarchitect.patools.workshop.WorkshopItem
import com.paradoxplaza.prisonarchitect.patools.workshop.WorkshopUiState
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NativeModsHome(
    state: NativeModsUiState,
    actions: NativeModsActions,
    snackbar: SnackbarHostState,
    reorder: ModReorderState,
    details: (String) -> Unit,
    remove: (String) -> Unit,
    workshop: WorkshopUiState,
    installed: Set<String>,
    pager: PagerState,
    select: (WorkshopItem) -> Unit,
) {
    val scope = rememberCoroutineScope()
    Scaffold(containerColor = MaterialTheme.colorScheme.surface,
        contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            Column {
                TopAppBar(title = { Text(stringResource(R.string.mods_title)) },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
                    actions = {
                        IconButton(onClick = actions.openRepository) {
                            Icon(painterResource(R.drawable.ic_github), stringResource(R.string.mods_open_repository))
                        }
                    },
                    windowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                PrimaryTabRow(selectedTabIndex = pager.currentPage,
                    containerColor = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
                    Tab(selected = pager.currentPage == 0, onClick = { scope.launch { pager.animateScrollToPage(0) } },
                        text = { Text(stringResource(R.string.mods_installed)) })
                    Tab(selected = pager.currentPage == 1, onClick = { scope.launch { pager.animateScrollToPage(1) } },
                        text = { Text(stringResource(R.string.mods_workshop_tab)) })
                }
            }
        }) { insets ->
        HorizontalPager(pager, userScrollEnabled = reorder.dragging == null,
            modifier = Modifier.fillMaxSize().padding(insets).consumeWindowInsets(insets)) { page ->
            when (page) {
                0 -> Column(Modifier.fillMaxSize()) {
                    NativeModsList(state, actions, reorder,
                        showDetails = { details(it.directory.fileName.toString()) },
                        requestRemoval = { remove(it.directory.fileName.toString()) },
                        modifier = Modifier.weight(1f).fillMaxWidth())
                    ManagerPrimaryActionBar(R.drawable.ms_sports_esports_24,
                        if (state.needsRestart) R.string.mods_apply_and_play else R.string.mods_play,
                        enabled = state.canPlay && reorder.dragging == null, onClick = actions.play,
                        progress = state.loaded && state.showProgress)
                }
                1 -> WorkshopBrowser(state = workshop, showProgress = state.showProgress,
                    installed = installed, active = pager.currentPage == 1,
                    onShow = actions.showWorkshop, onSearch = actions.searchWorkshop,
                    onSort = actions.sortWorkshop, onPage = actions.pageWorkshop,
                    onPeriod = actions.periodWorkshop,
                    onRetry = actions.retryListing, onSelect = select)
            }
        }
    }
}
