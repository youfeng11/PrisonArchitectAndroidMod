package com.paradoxplaza.prisonarchitect.patools.workshop

import androidx.lifecycle.SavedStateHandle
import com.paradoxplaza.prisonarchitect.patools.WorkshopRequirements
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class WorkshopViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @Before fun setMain() = Dispatchers.setMain(dispatcher)
    @After fun resetMain() = Dispatchers.resetMain()

    @Test fun newSearchKeepsItsResultWhenAnOlderRequestFinishes() = runTest(dispatcher) {
        val repository = FakeWorkshopRepository()
        val saved = SavedStateHandle()
        val model = WorkshopViewModel(saved, repository)
        model.search("old")
        runCurrent()
        model.search("new")
        runCurrent()
        repository.listings.getValue("new").complete(listing("2"))
        runCurrent()
        repository.listings.getValue("old").complete(listing("1"))
        runCurrent()

        assertEquals("2", model.uiState.value.result?.items?.single()?.id)
        assertEquals("new", saved.get<String>("query"))
        assertEquals(1, saved.get<Int>("page"))
    }

    @Test fun detailPageFailureDoesNotDiscardMetadataOrReloadTheList() = runTest(dispatcher) {
        val repository = FakeWorkshopRepository()
        val model = WorkshopViewModel(SavedStateHandle(), repository)
        model.show("english")
        runCurrent()
        repository.listings.getValue("").complete(listing("7"))
        runCurrent()
        repository.pageFailure = IOException("community unavailable")
        model.showDetails("7")
        runCurrent()
        repository.metadata.getValue("7").complete(details("Seven"))
        runCurrent()

        assertEquals("Seven", model.detailsState.value.details?.title)
        assertEquals("community unavailable", model.detailsState.value.galleryFailure)
        assertFalse(model.detailsState.value.galleryLoading)
        assertNull(model.detailsState.value.detailFailure)
        model.show("english")
        model.showDetails("7")
        runCurrent()
        assertEquals(1, repository.browseCalls)
        assertEquals(1, repository.detailCalls)
        assertEquals("7", model.uiState.value.result?.items?.single()?.id)
    }

    @Test fun failedSearchCanBeRetriedWithTheSameRestoredQuery() = runTest(dispatcher) {
        val repository = FakeWorkshopRepository()
        val saved = SavedStateHandle(mapOf("query" to "chair", "page" to 2, "sort" to "mostrecent"))
        val model = WorkshopViewModel(saved, repository)
        model.show("english")
        runCurrent()
        repository.listings.getValue("chair").completeExceptionally(IOException("offline"))
        runCurrent()
        assertEquals("offline", model.uiState.value.failure)

        repository.listings["chair"] = CompletableDeferred()
        model.retry()
        runCurrent()
        assertTrue(model.uiState.value.loading)
        repository.listings.getValue("chair").complete(listing("8"))
        runCurrent()
        assertNull(model.uiState.value.failure)
        assertEquals(WorkshopQuery("chair", 2, WorkshopSort.Newest, "english"), model.uiState.value.query)
        assertEquals(2, repository.browseCalls)
    }

    @Test fun filtersResetThePageAndSurviveSearchPaginationAndRestoration() = runTest(dispatcher) {
        val repository = FakeWorkshopRepository()
        val saved = SavedStateHandle(mapOf("query" to "chair", "page" to 3, "periodDays" to 30))
        val model = WorkshopViewModel(saved, repository)
        model.show("english")
        runCurrent()
        repository.listings.getValue("chair").complete(listing("8"))
        runCurrent()

        model.period(WorkshopPeriod.Year)
        runCurrent()
        assertEquals(1, model.uiState.value.query.page)
        model.goTo(2)
        runCurrent()
        assertEquals(WorkshopPeriod.Year, repository.queries.last().period)
        assertEquals(2, repository.queries.last().page)
        model.sort(WorkshopSort.Updated)
        runCurrent()
        assertEquals(1, model.uiState.value.query.page)
        model.search("garden")
        runCurrent()
        assertEquals(WorkshopSort.Updated, repository.queries.last().sort)
        assertEquals("lastupdated", saved.get<String>("sort"))
        assertEquals(365, saved.get<Int>("periodDays"))

        val restored = WorkshopViewModel(saved, FakeWorkshopRepository())
        restored.show("english")
        runCurrent()
        assertEquals(model.uiState.value.query, restored.uiState.value.query)

        val previousCalls = repository.browseCalls
        model.period(WorkshopPeriod.Week)
        runCurrent()
        assertEquals(WorkshopSort.Trending, repository.queries.last().sort)
        assertEquals(WorkshopPeriod.Week, repository.queries.last().period)
        assertEquals(1, repository.queries.last().page)
        assertEquals(previousCalls + 1, repository.browseCalls)
    }

    @Test fun relevanceIsAvailableOnlyForKeywordSearch() = runTest(dispatcher) {
        val repository = FakeWorkshopRepository()
        val model = WorkshopViewModel(SavedStateHandle(), repository)
        model.show("english")
        runCurrent()
        assertFalse(model.uiState.value.filters.showRelevance)
        model.sort(WorkshopSort.Relevance)
        runCurrent()
        assertEquals(WorkshopSort.Trending, model.uiState.value.query.sort)
        assertEquals(1, repository.browseCalls)
        model.search("chair")
        runCurrent()
        assertEquals(WorkshopSort.Relevance, model.uiState.value.query.sort)
        assertTrue(model.uiState.value.filters.showRelevance)
        model.search("")
        runCurrent()
        assertEquals(WorkshopSort.Trending, model.uiState.value.query.sort)
        assertFalse(model.uiState.value.filters.showRelevance)
    }

    private class FakeWorkshopRepository : WorkshopRepository {
        val queries = mutableListOf<WorkshopQuery>()
        val listings = mutableMapOf<String, CompletableDeferred<WorkshopListing>>()
        val metadata = mutableMapOf<String, CompletableDeferred<WorkshopItemDetails>>()
        var browseCalls = 0
        var detailCalls = 0
        var pageFailure: IOException? = null

        override suspend fun browse(query: WorkshopQuery): WorkshopListing {
            browseCalls++
            queries += query
            return listings.getOrPut(query.text) { CompletableDeferred() }.await()
        }

        override suspend fun details(id: String): WorkshopItemDetails {
            detailCalls++
            return metadata.getOrPut(id) { CompletableDeferred() }.await()
        }

        override suspend fun page(id: String): WorkshopPage {
            pageFailure?.let { throw it }
            return WorkshopPage(emptyList(), WorkshopRequirements(id))
        }
    }

    private fun listing(id: String) = WorkshopListing(listOf(WorkshopItem(id, "Item $id", "", null, 0)), 3)
    private fun details(title: String) = WorkshopItemDetails(title, "", "", 1, 0, 0, emptyList(), null, 0)
}
