package com.paradoxplaza.prisonarchitect.patools.workshop

internal interface WorkshopRepository {
    suspend fun details(id: String): WorkshopItemDetails
    suspend fun page(id: String): WorkshopPage
    suspend fun browse(query: WorkshopQuery): WorkshopListing
}
