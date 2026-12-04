package com.paradoxplaza.prisonarchitect.patools

import com.paradoxplaza.prisonarchitect.patools.workshop.WorkshopSort
import com.paradoxplaza.prisonarchitect.patools.workshop.WorkshopPeriod

internal class NativeModsActions(
    val pickMod: () -> Unit,
    val refresh: () -> Unit,
    val enable: (InstalledMod, Boolean) -> Unit,
    val move: (InstalledMod, Int) -> Unit,
    val remove: (InstalledMod) -> Unit,
    val play: () -> Unit,
    val openRepository: () -> Unit,
    val downloadWorkshop: (String) -> Unit,
    val showWorkshop: (String) -> Unit,
    val searchWorkshop: (String) -> Unit,
    val sortWorkshop: (WorkshopSort) -> Unit,
    val periodWorkshop: (WorkshopPeriod) -> Unit,
    val pageWorkshop: (Int) -> Unit,
    val retryListing: () -> Unit,
    val showWorkshopDetails: (String, Boolean) -> Unit,
)
