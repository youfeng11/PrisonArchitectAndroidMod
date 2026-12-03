package com.paradoxplaza.prisonarchitect.patools

import java.io.IOException
import java.io.InputStream
import java.io.EOFException
import java.io.FilterInputStream
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.URI
import java.net.URL
import java.net.UnknownHostException
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit.MILLISECONDS
import org.json.JSONObject

internal object SteamWorkshop {
    private const val DETAILS = "https://api.steampowered.com/ISteamRemoteStorage/GetPublishedFileDetails/v1/"
    private val digits = Regex("[1-9][0-9]{0,19}")

    fun itemId(input: String): String? {
        val value = input.trim()
        if (digits.matches(value)) return value.takeIf { it.toULongOrNull() != null }
        val uri = runCatching { URI(value) }.getOrNull() ?: return null
        if (!uri.host.equals("steamcommunity.com", true) || uri.scheme !in setOf("https", "http") ||
            uri.path.trimEnd('/') !in setOf("/sharedfiles/filedetails", "/workshop/filedetails")) return null
        val id = uri.rawQuery?.split('&')?.singleOrNull { it.startsWith("id=") }?.substring(3) ?: return null
        return id.takeIf { digits.matches(it) && it.toULongOrNull() != null }
    }

    class Unavailable : IOException("Steam did not provide a public download for this Prison Architect item")
    enum class Stage { DETAILS, FILE }
    class ConnectionFailure(val stage: Stage, cause: IOException) : IOException("Steam ${stage.name}: ${cause.message}", cause)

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
