package com.paradoxplaza.prisonarchitect.patools.workshop

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import com.paradoxplaza.prisonarchitect.patools.ModActionLabel
import com.paradoxplaza.prisonarchitect.patools.R
import kotlinx.coroutines.launch

@Composable
internal fun WorkshopGallery(item: WorkshopItem, state: WorkshopDetailsUiState, retry: () -> Unit) {
    val isCurrentItem = state.detailId == item.id
    val images = remember(item, state.screenshots, isCurrentItem) {
        (listOfNotNull(item.cover) + if (isCurrentItem) state.screenshots else emptyList()).distinct()
    }
    val pager = rememberPagerState(pageCount = { images.size })
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Card(modifier = if (pager.currentPage == 0) Modifier.workshopSharedBounds(item.id, WorkshopSharedPart.Cover) else Modifier,
            shape = MaterialTheme.shapes.large,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
            if (images.isNotEmpty()) {
                HorizontalPager(pager, modifier = Modifier.fillMaxWidth().heightIn(max = 440.dp).aspectRatio(1.6f)) { page ->
                    WorkshopImage(images[page], stringResource(R.string.ws_image_page, page + 1, images.size),
                        Modifier.fillMaxSize())
                }
            } else Box(Modifier.fillMaxWidth().heightIn(max = 440.dp).aspectRatio(1.6f), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(painterResource(R.drawable.ms_extension_24), null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.outline)
                    Text(stringResource(R.string.ws_no_preview), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (images.size > 1) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                Text(stringResource(R.string.ws_image_page, pager.currentPage + 1, images.size),
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(images, key = { _, url -> url }) { index, url ->
                    OutlinedCard(onClick = { scope.launch { pager.animateScrollToPage(index) } },
                        modifier = Modifier.semantics { selected = pager.currentPage == index },
                        shape = MaterialTheme.shapes.small,
                        border = BorderStroke(if (pager.currentPage == index) 2.dp else 1.dp,
                            if (pager.currentPage == index) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant)) {
                        WorkshopImage(url, stringResource(R.string.ws_image_page, index + 1, images.size),
                            Modifier.size(88.dp, 56.dp), ContentScale.Crop)
                    }
                }
            }
        }
        if (isCurrentItem && state.galleryLoading) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (isCurrentItem && state.galleryFailure != null) TextButton(onClick = retry) {
            ModActionLabel(R.drawable.ms_refresh_24, R.string.ws_gallery_retry)
        }
    }
}
