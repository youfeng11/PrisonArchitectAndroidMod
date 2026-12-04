package com.paradoxplaza.prisonarchitect.patools.workshop

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
@SerialName("com.paradoxplaza.prisonarchitect.patools.SteamWorkshop.Item")
internal data class WorkshopItem(
    val id: String,
    val title: String,
    val description: String,
    val cover: String?,
    val subscriptions: Long,
)

internal data class WorkshopListing(val items: List<WorkshopItem>, val lastPage: Int)

internal data class WorkshopItemDetails(
    val title: String,
    val description: String,
    val creator: String,
    val size: Long,
    val created: Long,
    val updated: Long,
    val tags: List<String>,
    val cover: String?,
    val subscriptions: Long,
)

internal data class WorkshopQuery(
    val text: String = "",
    val page: Int = 1,
    val sort: String = "trend",
    val language: String = "",
)
