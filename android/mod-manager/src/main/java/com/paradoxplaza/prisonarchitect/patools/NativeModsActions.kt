package com.paradoxplaza.prisonarchitect.patools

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
    val sortWorkshop: (String) -> Unit,
    val pageWorkshop: (Int) -> Unit,
    val retryListing: () -> Unit,
    val showWorkshopDetails: (String, Boolean) -> Unit,
)
