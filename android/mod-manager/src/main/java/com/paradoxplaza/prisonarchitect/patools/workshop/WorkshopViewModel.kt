package com.paradoxplaza.prisonarchitect.patools.workshop

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

@HiltViewModel
internal class WorkshopViewModel @Inject constructor(
    private val saved: SavedStateHandle,
    private val repository: WorkshopRepository,
) : ViewModel() {
    private val mutableState = MutableStateFlow(WorkshopUiState(WorkshopQuery(
        text = saved["query"] ?: "",
        page = saved["page"] ?: 1,
        sort = WorkshopSort.fromValue(saved["sort"]),
        period = WorkshopPeriod.fromDays(saved["periodDays"]),
    )))
    val uiState = mutableState.asStateFlow()
    private val mutableDetailsState = MutableStateFlow(WorkshopDetailsUiState())
    val detailsState = mutableDetailsState.asStateFlow()
    private var request: Job? = null
    private var detailRequest: Job? = null
    private val query get() = uiState.value.query

    fun show(language: String) = load(query.copy(language = language))
    fun search(text: String) {
        val next = text.trim()
        val sort = when {
            next.isNotEmpty() && query.text.isEmpty() -> WorkshopSort.Relevance
            next.isEmpty() && query.sort == WorkshopSort.Relevance -> WorkshopSort.Trending
            else -> query.sort
        }
        load(query.copy(text = next, sort = sort, page = 1))
    }
    fun sort(value: WorkshopSort) {
        if (value in uiState.value.filters.availableSorts) load(query.copy(sort = value, page = 1))
    }
    fun period(value: WorkshopPeriod) = load(query.copy(sort = WorkshopSort.Trending, period = value, page = 1))
    fun retry() = load(query, force = true)

    fun showDetails(id: String, retry: Boolean = false) {
        if (!retry && detailsState.value.detailId == id && detailRequest != null) return
        detailRequest?.cancel()
        mutableDetailsState.value = detailsState.value.copy(detailId = id, details = null, detailFailure = null,
            screenshots = emptyList(), galleryLoading = true, galleryFailure = null, requirements = null)
        detailRequest = viewModelScope.launch {
            try {
                val details = repository.details(id)
                mutableDetailsState.value = detailsState.value.copy(details = details)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (failure: Exception) {
                mutableDetailsState.value = detailsState.value.copy(detailFailure = failure.localizedMessage ?: failure.javaClass.simpleName)
            }
            try {
                val page = repository.page(id)
                mutableDetailsState.value = detailsState.value.copy(screenshots = page.screenshots, requirements = page.requirements, galleryLoading = false)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (failure: Exception) {
                mutableDetailsState.value = detailsState.value.copy(galleryLoading = false,
                    galleryFailure = failure.localizedMessage ?: failure.javaClass.simpleName)
            }
        }
    }

    fun goTo(page: Int) {
        val last = uiState.value.result?.lastPage ?: return
        if (page in 1..last) load(query.copy(page = page))
    }

    private fun save(next: WorkshopQuery) {
        saved["query"] = next.text
        saved["page"] = next.page
        saved["sort"] = next.sort.value
        saved["periodDays"] = next.period.days
        mutableState.value = uiState.value.copy(query = next, result = null, failure = null)
    }

    private fun load(next: WorkshopQuery, force: Boolean = false) {
        if (!force && next == query && request != null) return
        request?.cancel()
        save(next)
        request = viewModelScope.launch {
            try {
                val page = repository.browse(next)
                mutableState.value = uiState.value.copy(query = next, result = page, failure = null)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (failure: Exception) {
                val cause = failure.cause ?: failure
                mutableState.value = uiState.value.copy(query = next, result = null,
                    failure = cause.localizedMessage ?: cause.javaClass.simpleName)
            }
        }
    }
}
