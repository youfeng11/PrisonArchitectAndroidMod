package com.paradoxplaza.prisonarchitect.patools

import java.io.IOException
import java.io.InputStream
import java.net.URI
import java.net.URL
import javax.net.ssl.HttpsURLConnection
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
    class ConnectionFailure(cause: IOException) : IOException(cause)

    fun <T> download(id: String, consume: (InputStream) -> T): T {
        require(itemId(id) == id)
        val api = connect(URL(DETAILS))
        val item = try {
            api.requestMethod = "POST"
            api.doOutput = true
            api.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            api.outputStream.use { it.write("itemcount=1&publishedfileids%5B0%5D=$id".toByteArray(Charsets.US_ASCII)) }
            val json = api.inputStream.bufferedReader().use { JSONObject(it.readText()) }
            json.getJSONObject("response").optJSONArray("publishedfiledetails")?.optJSONObject(0)
        } catch (failure: IOException) {
            throw ConnectionFailure(failure)
        } finally {
            api.disconnect()
        }
        if (item == null || item.optInt("result") != 1 || item.optInt("consumer_app_id") != 233450 ||
            item.optString("publishedfileid") != id) throw Unavailable()
        val url = runCatching { URL(item.optString("file_url")) }.getOrNull() ?: throw Unavailable()
        if (url.protocol != "https" || url.userInfo != null || url.port !in setOf(-1, 443) ||
            !url.host.endsWith(".steamusercontent.com", true) && !url.host.endsWith(".steamstatic.com", true)) throw Unavailable()
        val cdn = connect(url)
        try {
            val stream = try {
                if (cdn.responseCode != 200) throw IOException("Steam CDN HTTP ${cdn.responseCode}")
                cdn.inputStream
            } catch (failure: IOException) {
                throw ConnectionFailure(failure)
            }
            return stream.use(consume)
        } finally {
            cdn.disconnect()
        }
    }

    private fun connect(url: URL) = (url.openConnection() as HttpsURLConnection).apply {
        connectTimeout = 15_000
        readTimeout = 30_000
        instanceFollowRedirects = false
    }
}
