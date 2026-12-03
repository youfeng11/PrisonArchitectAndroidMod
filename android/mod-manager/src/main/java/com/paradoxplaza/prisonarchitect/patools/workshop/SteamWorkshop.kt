package com.paradoxplaza.prisonarchitect.patools.workshop

import java.io.IOException
import java.io.InputStream
import java.io.EOFException
import java.io.FilterInputStream
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit.MILLISECONDS
import org.json.JSONObject

internal object SteamWorkshop {
    private const val DETAILS = "https://api.steampowered.com/ISteamRemoteStorage/GetPublishedFileDetails/v1/"
    private val digits = Regex("[1-9][0-9]{0,19}")

    fun itemId(input: String): String? = input.trim().takeIf {
        digits.matches(it) && it.toULongOrNull() != null
    }

    class Unavailable : IOException("Steam did not provide a public download for this Prison Architect item")
    enum class Stage { DETAILS, FILE }
    class ConnectionFailure(val stage: Stage, cause: IOException) : IOException("Steam ${stage.name}: ${cause.message}", cause)

    @kotlinx.serialization.Serializable
    @kotlinx.serialization.SerialName("com.paradoxplaza.prisonarchitect.patools.SteamWorkshop.Item")
    data class Item(val id: String, val title: String, val description: String, val cover: String?, val subscriptions: Long)
    data class Page(val items: List<Item>, val lastPage: Int)
    data class Details(val title: String, val description: String, val creator: String,
                       val size: Long, val created: Long, val updated: Long, val tags: List<String>,
                       val cover: String?, val subscriptions: Long)

    fun screenshots(id: String): List<String> {
        require(itemId(id) == id)
        return connectWithRetry(Stage.DETAILS) { client ->
            val url = "https://steamcommunity.com/sharedfiles/filedetails/?id=$id"
            WattWorkshop.execute(client, Request.Builder().url(url).build()).use { response ->
                if (!response.isSuccessful) throw IOException("Workshop screenshots HTTP ${response.code}")
                val html = response.body.string()
                val data = Regex("""\bvar\s+rgFullScreenshotURLs\s*=\s*\[(.*?)];""", RegexOption.DOT_MATCHES_ALL)
                    .find(html)?.groupValues?.get(1) ?: throw IOException("Missing Workshop screenshot data")
                Regex("""['"]url['"]\s*:\s*['"]([^'"]+)['"]""").findAll(data)
                    .mapNotNull { steamFileUrl(it.groupValues[1])?.toString() }.distinct().toList()
            }
        }
    }

    fun details(id: String): Details {
        val item = connectWithRetry(Stage.DETAILS) { fetchDetails(id, it) }
        if (item == null || item.optInt("result") != 1 || item.optInt("consumer_app_id") != 233450 ||
            item.optString("publishedfileid") != id) throw Unavailable()
        val tags = item.optJSONArray("tags")
        return Details(item.optString("title"), item.optString("description"), item.optString("creator"),
            item.optLong("file_size"), item.optLong("time_created"), item.optLong("time_updated"),
            buildList { if (tags != null) for (i in 0 until tags.length()) add(tags.getJSONObject(i).getString("tag")) },
            steamFileUrl(item.optString("preview_url"))?.toString(), item.optLong("subscriptions"))
    }

    fun browse(search: String, page: Int, language: String, sort: String = "trend"): Page {
        val id = itemId(search)
        if (id != null) {
            val details = details(id)
            return Page(listOf(Item(id, details.title, details.description.take(320), details.cover, details.subscriptions)), 1)
        }
        val url = "https://steamcommunity.com/workshop/browse/".toHttpUrl().newBuilder()
            .addQueryParameter("appid", "233450").addQueryParameter("requiredtags[]", "mod")
            .addQueryParameter("browsesort", if (search.isBlank()) sort else "textsearch")
            .addQueryParameter("searchtext", search).addQueryParameter("p", page.toString())
            .addQueryParameter("l", language).build()
        return connectWithRetry(Stage.DETAILS) { client ->
            WattWorkshop.execute(client, Request.Builder().url(url).build()).use { response ->
                if (!response.isSuccessful) throw IOException("Workshop HTTP ${response.code}")
                parseBrowsePage(response.body.string())
            }
        }
    }

    private val browseData = Regex("""<script\b[^>]*\bid="valve-ssr-data"[^>]*>(.*?)</script>""", RegexOption.DOT_MATCHES_ALL)

    private fun parseBrowsePage(html: String): Page {
        val payload = browseData.find(html)?.groupValues?.get(1) ?: throw IOException("Missing Workshop page data")
        val data = JSONObject(payload).getJSONObject("renderContext").getString("queryData")
        val queries = JSONObject(data).getJSONArray("queries")
        for (i in 0 until queries.length()) {
            val result = queries.getJSONObject(i).getJSONObject("state").optJSONObject("data") ?: continue
            val rows = result.optJSONArray("results") ?: continue
            if (!result.has("total_pages")) continue
            val items = buildList {
                for (j in 0 until rows.length()) {
                    val row = rows.getJSONObject(j)
                    val id = itemId(row.optString("publishedfileid")) ?: continue
                    if (row.optInt("consumer_appid") == 233450) add(Item(id, row.getString("title"),
                        row.optString("short_description"), steamFileUrl(row.optString("preview_url"))?.toString(),
                        row.optLong("subscriptions")))
                }
            }
            return Page(items, result.getInt("total_pages"))
        }
        throw IOException("Missing Workshop results")
    }

    private fun <T> connectWithRetry(stage: Stage, action: (OkHttpClient) -> T): T {
        var retried = false
        while (true) {
            try {
                return action(if (retried) WorkshopNetwork.preferred else WorkshopNetwork.direct)
            } catch (failure: IOException) {
                val transient = failure is SocketTimeoutException || failure is SocketException ||
                    failure is UnknownHostException || failure is EOFException
                if (!transient || retried) throw ConnectionFailure(stage, failure)
                retried = true
            }
        }
    }

    fun <T> download(id: String, consume: (InputStream, (() -> InputStream)?) -> T): T {
        require(itemId(id) == id)
        val item = connectWithRetry(Stage.DETAILS) { fetchDetails(id, it) }
        if (item == null || item.optInt("result") != 1 || item.optInt("consumer_app_id") != 233450 ||
            item.optString("publishedfileid") != id) throw Unavailable()
        val url = steamFileUrl(item.optString("file_url")) ?: throw Unavailable()
        val cover = steamFileUrl(item.optString("preview_url"))
        val fetchCover = cover?.let { preview -> { openCover(preview) } }
        val stream = connectWithRetry(Stage.FILE) { openFile(url, item.optLong("file_size", -1), it) }
        return stream.use { consume(it, fetchCover) }
    }

    private fun openCover(url: URL) = connectWithRetry(Stage.FILE) { client ->
        openFile(url, -1, client.newBuilder().callTimeout(5_000, MILLISECONDS).build())
    }

    private fun steamFileUrl(value: String): URL? = runCatching { URL(value) }.getOrNull()?.takeIf {
        it.protocol == "https" && it.userInfo == null && it.port in setOf(-1, 443) &&
            (it.host.endsWith(".steamusercontent.com", true) || it.host.endsWith(".steamstatic.com", true))
    }

    private fun fetchDetails(id: String, client: OkHttpClient): JSONObject? {
        val form = FormBody.Builder().add("itemcount", "1").add("publishedfileids[0]", id).build()
        return WattWorkshop.execute(client, Request.Builder().url(DETAILS).post(form).build()).use { response ->
            if (!response.isSuccessful) throw IOException("Steam API HTTP ${response.code}")
            val json = JSONObject(response.body.string())
            json.getJSONObject("response").optJSONArray("publishedfiledetails")?.optJSONObject(0)
        }
    }

    private fun openFile(url: URL, size: Long, client: OkHttpClient): InputStream {
        val response = client.newCall(Request.Builder().url(url).build()).execute()
        if (response.code != 200) {
            response.close()
            throw IOException("Steam CDN HTTP ${response.code}")
        }
        return object : FilterInputStream(response.body.byteStream()) {
                private var received = 0L
                private fun count(n: Int) {
                    if (n >= 0) received += n
                    else if (size > 0 && received < size) throw EOFException("Steam CDN: received $received of $size bytes")
                }
                override fun read(): Int = readNetwork {
                    super.read().also { count(if (it < 0) -1 else 1) }
                }
                override fun read(b: ByteArray, off: Int, len: Int): Int = readNetwork {
                    super.read(b, off, len).also(::count)
                }
        }
    }

    private inline fun readNetwork(read: () -> Int): Int = try {
        read()
    } catch (failure: IOException) {
        throw ConnectionFailure(Stage.FILE, failure)
    }

}
