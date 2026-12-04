package com.paradoxplaza.prisonarchitect.patools.workshop

import com.paradoxplaza.prisonarchitect.patools.WorkshopRequirements

internal data class WorkshopUiState(
    val query: WorkshopQuery = WorkshopQuery(),
    val result: WorkshopListing? = null,
    val failure: String? = null,
) {
    val loading get() = result == null && failure == null
    val filters get() = WorkshopFiltersUiState(
        selectedSort = query.sort,
        selectedPeriod = query.period,
        availableSorts = WorkshopSort.entries.filter { it != WorkshopSort.Relevance || query.text.isNotEmpty() },
    )
}

internal data class WorkshopFiltersUiState(
    val selectedSort: WorkshopSort,
    val selectedPeriod: WorkshopPeriod,
    val availableSorts: List<WorkshopSort>,
) {
    val showRelevance get() = WorkshopSort.Relevance in availableSorts
    val browseSorts get() = availableSorts.filter { it != WorkshopSort.Relevance }
}

internal data class WorkshopDetailsUiState(
    val detailId: String? = null,
    val details: WorkshopItemDetails? = null,
    val detailFailure: String? = null,
    val screenshots: List<String> = emptyList(),
    val galleryLoading: Boolean = false,
    val galleryFailure: String? = null,
    val requirements: WorkshopRequirements? = null,
) {
    val visibleRequirements get() = requirements?.takeIf {
        !it.checked || it.dlc.isNotEmpty() || it.mods.isNotEmpty()
    }
}
