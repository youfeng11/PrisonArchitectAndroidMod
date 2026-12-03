package com.paradoxplaza.prisonarchitect.patools.workshop

import com.paradoxplaza.prisonarchitect.patools.WorkshopRequirements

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

internal data class WorkshopDetailsUiState(
    val detailId: String? = null,
    val details: SteamWorkshop.Details? = null,
    val detailFailure: String? = null,
    val screenshots: List<String> = emptyList(),
    val galleryLoading: Boolean = false,
    val galleryFailure: String? = null,
    val requirements: WorkshopRequirements? = null,
)
