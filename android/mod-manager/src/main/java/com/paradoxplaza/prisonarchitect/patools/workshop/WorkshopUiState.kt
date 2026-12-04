package com.paradoxplaza.prisonarchitect.patools.workshop

import com.paradoxplaza.prisonarchitect.patools.WorkshopRequirements

internal data class WorkshopUiState(
    val query: WorkshopQuery = WorkshopQuery(),
    val result: WorkshopListing? = null,
    val failure: String? = null,

) {
    val loading get() = result == null && failure == null
}

internal data class WorkshopDetailsUiState(
    val detailId: String? = null,
    val details: WorkshopItemDetails? = null,
    val detailFailure: String? = null,
    val screenshots: List<String> = emptyList(),
    val galleryLoading: Boolean = false,
    val galleryFailure: String? = null,
    val requirements: WorkshopRequirements? = null,
)
