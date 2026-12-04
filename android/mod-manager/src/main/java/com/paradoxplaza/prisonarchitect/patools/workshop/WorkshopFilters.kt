package com.paradoxplaza.prisonarchitect.patools.workshop

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntSize
import com.paradoxplaza.prisonarchitect.patools.R

@Composable
internal fun WorkshopFilters(
    query: WorkshopQuery,
    active: Boolean,
    onSort: (WorkshopSort) -> Unit,
    onPeriod: (WorkshopPeriod) -> Unit,
) {
    var showPeriod by remember { mutableStateOf(false) }
    LaunchedEffect(active, query.sort) { showPeriod = false }
    val browseSorts = WorkshopSort.entries.filter { it != WorkshopSort.Relevance }
    val sizeAnimation = MaterialTheme.motionScheme.defaultSpatialSpec<IntSize>()
    val fadeAnimation = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
        AnimatedVisibility(visible = query.text.isNotEmpty(),
            enter = expandHorizontally(sizeAnimation, expandFrom = Alignment.Start) + fadeIn(fadeAnimation),
            exit = shrinkHorizontally(sizeAnimation, shrinkTowards = Alignment.Start) + fadeOut(fadeAnimation)) {
            Row {
                FilterChip(selected = query.sort == WorkshopSort.Relevance, enabled = active && query.text.isNotEmpty(),
                    onClick = { onSort(WorkshopSort.Relevance) },
                    label = { Text(stringResource(R.string.ws_relevance)) })
                Spacer(Modifier.width(8.dp))
            }
        }
        browseSorts.forEachIndexed { index, sort ->
            if (index > 0) Spacer(Modifier.width(8.dp))
            key(sort) {
                if (sort == WorkshopSort.Trending) Box {
                    FilterChip(selected = query.sort == sort, enabled = active, onClick = { showPeriod = true },
                        label = { Text(if (query.sort == sort)
                            stringResource(R.string.ws_trending_period, periodLabel(query.period))
                            else stringResource(R.string.ws_trending), Modifier.animateContentSize(sizeAnimation)) },
                        trailingIcon = { Icon(painterResource(R.drawable.ms_chevron_right_24), null, Modifier.rotate(90f)) })
                    DropdownMenu(expanded = showPeriod, onDismissRequest = { showPeriod = false }) {
                        for (period in WorkshopPeriod.entries) DropdownMenuItem(
                            text = { Text(periodLabel(period)) },
                            leadingIcon = { RadioButton(selected = query.period == period, onClick = null) },
                            onClick = { showPeriod = false; onPeriod(period) })
                    }
                } else FilterChip(selected = query.sort == sort, enabled = active, onClick = { onSort(sort) },
                    label = { Text(stringResource(sort.label)) })
            }
        }
    }
}

private val WorkshopSort.label: Int get() = when (this) {
    WorkshopSort.Trending -> R.string.ws_trending
    WorkshopSort.Newest -> R.string.ws_recent
    WorkshopSort.MostSubscribed -> R.string.ws_subscribed
    WorkshopSort.TopRated -> R.string.ws_top_rated
    WorkshopSort.Updated -> R.string.ws_recently_updated
    WorkshopSort.Relevance -> R.string.ws_relevance
}

@Composable
private fun periodLabel(period: WorkshopPeriod): String = if (period == WorkshopPeriod.AllTime)
    stringResource(R.string.ws_all_time) else pluralStringResource(R.plurals.ws_past_days, period.days, period.days)
