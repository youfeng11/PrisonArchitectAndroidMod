package com.paradoxplaza.prisonarchitect.patools.workshop

import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.dnsoverhttps.DnsOverHttps
import java.io.IOException
import java.net.InetAddress
import java.util.concurrent.TimeUnit.SECONDS

internal object WorkshopNetwork {
    val direct = OkHttpClient.Builder().connectTimeout(8, SECONDS).readTimeout(30, SECONDS)
        .followRedirects(false).build()

    // DNSPod and AliDNS are the first two DoH presets in SteamTools' IDnsAnalysisService.Constants.
    private val bootstrap by lazy { direct.newBuilder().callTimeout(4, SECONDS).build() }
    private fun resolver(host: String, ip: String) = DnsOverHttps.Builder().client(bootstrap)
        .url("https://$host/dns-query".toHttpUrl()).bootstrapDnsHosts(InetAddress.getByName(ip)).build()

    private val resolvers by lazy { listOf(resolver("doh.pub", "1.12.12.12"), resolver("dns.alidns.com", "223.5.5.5")) }
    private val communityResolvers by lazy {
        listOf(resolver("dns.google", "8.8.8.8"), resolver("cloudflare-dns.com", "1.1.1.1"))
    }

    val preferred by lazy {
        direct.newBuilder().connectionPool(okhttp3.ConnectionPool()).dns(object : Dns {
            override fun lookup(hostname: String): List<InetAddress> {
                val candidates = linkedSetOf<InetAddress>()
                if (hostname == "steamcommunity.com") {
                    for (resolver in communityResolvers) {
                        try {
                            candidates.addAll(resolver.lookup(hostname))
                            if (candidates.isNotEmpty()) break
                        } catch (_: IOException) { }
                    }
                }
                for (resolver in resolvers) {
                    try { candidates.addAll(resolver.lookup(hostname)) } catch (_: IOException) { }
                }
                if (candidates.isEmpty()) return Dns.SYSTEM.lookup(hostname)
                return candidates.toList()
            }
        }).fastFallback(true).build()
    }
}
