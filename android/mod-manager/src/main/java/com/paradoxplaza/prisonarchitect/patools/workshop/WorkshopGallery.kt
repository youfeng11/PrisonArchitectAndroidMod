package com.paradoxplaza.prisonarchitect.patools.workshop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.paradoxplaza.prisonarchitect.patools.ModActionLabel
import com.paradoxplaza.prisonarchitect.patools.R
import kotlinx.coroutines.launch

@Composable
internal fun WorkshopGallery(item: SteamWorkshop.Item, state: WorkshopDetailsUiState, retry: () -> Unit) {
    val selected = state.detailId == item.id
    val images = remember(item, state.screenshots, selected) {
        (listOfNotNull(item.cover) + if (selected) state.screenshots else emptyList()).distinct()
    }
    val pager = rememberPagerState(pageCount = { images.size })
    val scope = rememberCoroutineScope()
    Column(Modifier.widthIn(max = 720.dp).fillMaxWidth()) {
        if (images.isNotEmpty()) {
            HorizontalPager(pager, modifier = Modifier.fillMaxWidth().aspectRatio(1.6f)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)) { page ->
                AsyncImage(model = images[page],
                    contentDescription = stringResource(R.string.ws_image_page, page + 1, images.size),
                    modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            }
            if (images.size > 1) {
                Text(stringResource(R.string.ws_image_page, pager.currentPage + 1, images.size),
                    Modifier.align(Alignment.End).padding(horizontal = 16.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelMedium)
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    itemsIndexed(images, key = { _, url -> url }) { index, url ->
                        OutlinedCard(onClick = { scope.launch { pager.animateScrollToPage(index) } },
                            border = CardDefaults.outlinedCardBorder(enabled = pager.currentPage == index)) {
                            AsyncImage(model = url, contentDescription = stringResource(R.string.ws_image_page, index + 1, images.size),
                                modifier = Modifier.size(80.dp, 52.dp), contentScale = ContentScale.Crop)
                        }
                    }
                }
            }
        }
        if (selected && state.galleryLoading) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (selected && state.galleryFailure != null) {
            TextButton(onClick = retry) {
                ModActionLabel(R.drawable.ms_refresh_24, R.string.ws_gallery_retry)
            }
        }
    }
}
