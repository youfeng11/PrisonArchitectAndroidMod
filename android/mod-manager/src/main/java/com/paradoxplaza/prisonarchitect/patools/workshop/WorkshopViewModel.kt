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

internal data class WorkshopQuery(
    val text: String = "",
    val page: Int = 1,
    val sort: String = "trend",
    val language: String = "",
)

internal data class WorkshopUiState(
    val query: WorkshopQuery = WorkshopQuery(),
    val result: SteamWorkshop.Page? = null,
    val failure: String? = null,
) {
    val loading get() = result == null && failure == null
}

@HiltViewModel
internal class WorkshopViewModel @Inject constructor(
    private val saved: SavedStateHandle,
    private val repository: WorkshopRepository,
) : ViewModel() {
    private val mutableState = MutableStateFlow(WorkshopUiState(WorkshopQuery(
        text = saved["query"] ?: "",
        page = saved["page"] ?: 1,
        sort = saved["sort"] ?: "trend",
    )))
    val uiState = mutableState.asStateFlow()
    private var request: Job? = null
    private val query get() = uiState.value.query

    fun show(language: String) = load(query.copy(language = language))
    fun search(text: String) = load(query.copy(text = text.trim(), page = 1))
    fun sort(value: String) = load(query.copy(sort = value, page = 1))
    fun retry() = load(query, force = true)

    fun goTo(page: Int) {
        val last = uiState.value.result?.lastPage ?: return
        if (page in 1..last) load(query.copy(page = page))
    }

    fun leave() {
        request?.cancel()
        request = null
        save(WorkshopQuery())
    }

    private fun save(next: WorkshopQuery) {
        saved["query"] = next.text
        saved["page"] = next.page
        saved["sort"] = next.sort
        mutableState.value = WorkshopUiState(next)
    }

    private fun load(next: WorkshopQuery, force: Boolean = false) {
        if (!force && next == query && request != null) return
        request?.cancel()
        save(next)
        request = viewModelScope.launch {
            try {
                mutableState.value = WorkshopUiState(next, result = repository.browse(next))
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (failure: Exception) {
                val cause = failure.cause ?: failure
                mutableState.value = WorkshopUiState(next, failure = cause.localizedMessage ?: cause.javaClass.simpleName)
            }
        }
    }
}
