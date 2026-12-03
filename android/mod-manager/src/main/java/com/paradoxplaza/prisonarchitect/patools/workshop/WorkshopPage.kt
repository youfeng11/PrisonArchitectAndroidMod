package com.paradoxplaza.prisonarchitect.patools.workshop

import com.paradoxplaza.prisonarchitect.patools.RequiredWorkshopMod
import com.paradoxplaza.prisonarchitect.patools.WorkshopRequirements
import java.io.IOException
import java.net.URI
import org.jsoup.Jsoup

internal data class WorkshopPage(val screenshots: List<String>, val requirements: WorkshopRequirements) {
    companion object {
        fun parse(id: String, html: String): WorkshopPage {
            val document = Jsoup.parse(html, "https://steamcommunity.com")
            if (document.selectFirst(".apphub_AppName")?.text() != "Prison Architect" ||
                document.selectFirst(".workshopItemTitle") == null) throw IOException("Invalid Workshop item page")
            val dlc = document.select(".requiredDLCContainer .requiredDLCName a[href]").mapNotNull {
                val uri = runCatching { URI(it.absUrl("href")) }.getOrNull()
                it.text().takeIf { name -> name.isNotBlank() && uri?.host == "store.steampowered.com" &&
                    uri.path.matches(Regex("/app/[0-9]+/?")) }
            }.distinct()
            val mods = document.select("#RequiredItems a[href]").mapNotNull {
                val uri = URI(it.absUrl("href"))
                val dependency = uri.rawQuery?.split('&')?.find { part -> part.startsWith("id=") }
                    ?.substring(3)?.let(SteamWorkshop::itemId)
                if (uri.host != "steamcommunity.com" || dependency == null || it.text().isBlank()) null
                else RequiredWorkshopMod(dependency, it.text())
            }.distinctBy { it.id }
            val data = Regex("""\bvar\s+rgFullScreenshotURLs\s*=\s*\[(.*?)];""", RegexOption.DOT_MATCHES_ALL)
                .find(html)?.groupValues?.get(1).orEmpty()
            val images = Regex("""['"]url['"]\s*:\s*['"]([^'"]+)['"]""").findAll(data)
                .mapNotNull { SteamWorkshop.steamFileUrl(it.groupValues[1])?.toString() }.distinct().toList()
            return WorkshopPage(images, WorkshopRequirements(id, dlc, mods))
        }
    }
}
