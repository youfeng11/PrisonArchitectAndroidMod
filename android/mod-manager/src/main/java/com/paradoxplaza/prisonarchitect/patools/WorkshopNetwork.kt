package com.paradoxplaza.prisonarchitect.patools

import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.dnsoverhttps.DnsOverHttps
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit.SECONDS

internal object WorkshopNetwork {
    val direct = OkHttpClient.Builder().connectTimeout(8, SECONDS).readTimeout(30, SECONDS)
        .followRedirects(false).build()

    // DNSPod and AliDNS are the first two DoH presets in SteamTools' IDnsAnalysisService.Constants.
    private val resolvers by lazy {
        val bootstrap = direct.newBuilder().callTimeout(4, SECONDS).build()
        listOf("https://doh.pub/dns-query" to "1.12.12.12", "https://dns.alidns.com/dns-query" to "223.5.5.5").map { (url, ip) ->
            DnsOverHttps.Builder().client(bootstrap).url(url.toHttpUrl())
                .bootstrapDnsHosts(InetAddress.getByName(ip)).build()
        }
    }

    val preferred by lazy {
        direct.newBuilder().connectionPool(okhttp3.ConnectionPool()).dns(object : Dns {
            override fun lookup(hostname: String): List<InetAddress> {
                val candidates = linkedSetOf<InetAddress>()
                for (resolver in resolvers) {
                    try { candidates.addAll(resolver.lookup(hostname)) } catch (_: UnknownHostException) { }
                }
                if (candidates.isEmpty()) return Dns.SYSTEM.lookup(hostname)
                return candidates.toList()
            }
        }).fastFallback(true).build()
    }
}
