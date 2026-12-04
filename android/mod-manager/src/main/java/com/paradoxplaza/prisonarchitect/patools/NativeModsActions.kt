package com.paradoxplaza.prisonarchitect.patools

import com.paradoxplaza.prisonarchitect.patools.workshop.WorkshopActions

internal class NativeModsActions(
    val pickMod: () -> Unit,
    val refresh: () -> Unit,
    val enable: (InstalledMod, Boolean) -> Unit,
    val move: (InstalledMod, Int) -> Unit,
    val remove: (InstalledMod) -> Unit,
    val play: () -> Unit,
    val openRepository: () -> Unit,
    val workshop: WorkshopActions,
)
