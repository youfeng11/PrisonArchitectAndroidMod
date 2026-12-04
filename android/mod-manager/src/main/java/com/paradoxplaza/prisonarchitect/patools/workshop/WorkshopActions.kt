package com.paradoxplaza.prisonarchitect.patools.workshop

/** UI events bound to their state owners at the route boundary. */
internal class WorkshopActions(
    val show: (String) -> Unit,
    val search: (String) -> Unit,
    val sort: (WorkshopSort) -> Unit,
    val period: (WorkshopPeriod) -> Unit,
    val goToPage: (Int) -> Unit,
    val retry: () -> Unit,
    val showDetails: (String, Boolean) -> Unit,
    val download: (String) -> Unit,
)
