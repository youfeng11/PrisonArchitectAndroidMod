package com.paradoxplaza.prisonarchitect.patools.workshop

import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal class WorkshopRepository @Inject constructor() {
    suspend fun details(id: String) = withContext(Dispatchers.IO) { SteamWorkshop.details(id) }
    suspend fun page(id: String) = withContext(Dispatchers.IO) { SteamWorkshop.page(id) }

    suspend fun browse(query: WorkshopQuery) = withContext(Dispatchers.IO) {
        SteamWorkshop.browse(query.text, query.page, query.language, query.sort)
    }
}
