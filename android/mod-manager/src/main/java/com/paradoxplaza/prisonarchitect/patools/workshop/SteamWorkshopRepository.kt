package com.paradoxplaza.prisonarchitect.patools.workshop

import com.paradoxplaza.prisonarchitect.patools.IoDispatcher
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

internal class SteamWorkshopRepository @Inject constructor(
    @param:IoDispatcher private val io: CoroutineDispatcher,
) : WorkshopRepository {
    override suspend fun details(id: String) = withContext(io) { SteamWorkshop.details(id) }
    override suspend fun page(id: String) = withContext(io) { SteamWorkshop.page(id) }
    override suspend fun browse(query: WorkshopQuery) = withContext(io) {
        SteamWorkshop.browse(query.text, query.page, query.language, query.sort)
    }
}
