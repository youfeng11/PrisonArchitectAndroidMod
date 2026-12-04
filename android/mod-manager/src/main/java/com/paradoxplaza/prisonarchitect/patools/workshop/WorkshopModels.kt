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
    val sort: WorkshopSort = WorkshopSort.Trending,
    val language: String = "",
    val period: WorkshopPeriod = WorkshopPeriod.Week,
)

internal enum class WorkshopSort(val value: String) {
    Trending("trend"), Newest("mostrecent"), MostSubscribed("totaluniquesubscribers"),
    TopRated("toprated"), Updated("lastupdated"), Relevance("textsearch");

    companion object {
        fun fromValue(value: String?) = entries.firstOrNull { it.value == value } ?: Trending
    }
}

internal enum class WorkshopPeriod(val days: Int) {
    Day(1), Week(7), Month(30), ThreeMonths(90), SixMonths(180), Year(365), AllTime(0);

    companion object {
        fun fromDays(days: Int?) = entries.firstOrNull { it.days == days } ?: Week
    }
}
