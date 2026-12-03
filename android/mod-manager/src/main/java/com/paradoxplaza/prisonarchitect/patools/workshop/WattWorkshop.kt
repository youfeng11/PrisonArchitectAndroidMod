package com.paradoxplaza.prisonarchitect.patools.workshop

import java.io.IOException
import java.net.Proxy
import java.util.concurrent.TimeUnit
import okhttp3.ConnectionPool
import okhttp3.Dns
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONObject

/** In-process forwarding for the public, unsigned-in Workshop pages and item metadata. */
internal object WattWorkshop {
    private const val endpoint = "https://api.steampp.net/accelerator/projectgroups"
    // Snapshot of the two exact domain matches returned by the official projectgroups endpoint.
    private const val serverName = "steamstore-a.akamaihd.net"
    private val snapshot = mapOf(
        "steamcommunity.com" to "steamcommunity.rmbgame.net",
        "api.steampowered.com" to "steamstore.rmbgame.net",
    )
    private val metadata = WorkshopNetwork.direct.newBuilder().callTimeout(3, TimeUnit.SECONDS).build()
    private var refreshAfter = 0L
    private var targets = snapshot

    @Synchronized
    private fun target(host: String): String? {
        val now = System.nanoTime()
        if (refreshAfter == 0L || now - refreshAfter >= 0) {
            refreshAfter = now + TimeUnit.MINUTES.toNanos(10)
            try {
                val request = Request.Builder().url(endpoint).header("Accept", "application/json")
                    .post("{}".toRequestBody("application/json".toMediaType())).build()
                metadata.newCall(request).execute().use { response ->
                    if (response.isSuccessful) {
                        val envelope = JSONObject(response.body.string())
                        if (envelope.optInt("🦄") == 200) {
                            targets = readTargets(envelope)
                            refreshAfter = now + TimeUnit.HOURS.toNanos(12)
                        }
                    }
                }
            } catch (_: IOException) {
                // Retain the last known rules if the rules service itself is unreachable.
            } catch (_: org.json.JSONException) {
                // A changed envelope must not replace the known rules.
            }
        }
        return targets[host]
    }

    private fun readTargets(envelope: JSONObject): Map<String, String> = buildMap {
        val groups = envelope.getJSONArray("🦓")
        for (i in 0 until groups.length()) {
            val items = groups.getJSONObject(i).optJSONArray("Items") ?: continue
            for (j in 0 until items.length()) {
                val item = items.getJSONObject(j)
                if (item.optInt("ProxyType", -1) != 0 || item.optInt("Port") != 443 ||
                    item.optBoolean("IgnoreSSLCertVerification") || item.optString("FakeServerName") != serverName) continue
                val forward = item.optString("ForwardDomainNames")
                if (!forward.matches(Regex("[A-Za-z0-9.-]+"))) continue
                for (name in item.optString("MatchDomainNames").split(';')) {
                    if (name in snapshot) put(name, forward)
                }
            }
        }
    }

    fun execute(client: OkHttpClient, request: Request): Response {
        val origin = request.url.host
        if (client === WorkshopNetwork.direct && origin in snapshot) {
            val forward = target(origin)
            if (forward != null) {
                val routed = client.newBuilder().proxy(Proxy.NO_PROXY).connectionPool(ConnectionPool())
                    .protocols(listOf(Protocol.HTTP_1_1))
                    .dns(object : Dns {
                        override fun lookup(hostname: String) = Dns.SYSTEM.lookup(forward)
                    }).build()
                // TLS authenticates the rule's upstream name; HTTP Host selects the Steam virtual host.
                val upstream = request.newBuilder().url(request.url.newBuilder().host(serverName).build())
                    .header("Host", origin).build()
                try {
                    val response = routed.newCall(upstream).execute()
                    if (response.isSuccessful) {
                        android.util.Log.i("PAToolsMods", "Watt route $origin via $forward: HTTP ${response.code}")
                        return response
                    }
                    response.close()
                } catch (failure: IOException) {
                    android.util.Log.w("PAToolsMods", "Watt route $origin via $forward: ${failure.javaClass.simpleName}")
                }
            }
        }
        return client.newCall(request).execute()
    }
}
