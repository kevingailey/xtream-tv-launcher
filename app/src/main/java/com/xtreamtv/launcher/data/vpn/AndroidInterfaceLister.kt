package com.xtreamtv.launcher.data.vpn

import android.content.Context
import android.net.ConnectivityManager
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.NetworkInterface
import tsbridge.InterfaceLister

class AndroidInterfaceLister(
    private val context: Context
) : InterfaceLister {

    override fun listInterfaces(): String {
        return buildString {
            val ifaces = runCatching { NetworkInterface.getNetworkInterfaces()?.toList().orEmpty() }
                .getOrDefault(emptyList())

            for (iface in ifaces) {
                val up = runCatching { iface.isUp }.getOrDefault(false)
                val loopback = runCatching { iface.isLoopback }.getOrDefault(false)
                val multicast = runCatching { iface.supportsMulticast() }.getOrDefault(false)
                val mtu = runCatching { iface.mtu }.getOrDefault(1500).takeIf { it > 0 } ?: 1500
                val idx = runCatching { iface.index }.getOrDefault(0)

                val cidrs = runCatching {
                    iface.interfaceAddresses.mapNotNull { ifaceAddr ->
                        val addr = ifaceAddr.address ?: return@mapNotNull null
                        val prefix = ifaceAddr.networkPrefixLength.toInt().coerceAtLeast(0)
                        when (addr) {
                            is Inet4Address -> "${addr.hostAddress}/$prefix"
                            is Inet6Address -> {
                                val raw = addr.hostAddress?.substringBefore('%') ?: return@mapNotNull null
                                "$raw/$prefix"
                            }
                            else -> null
                        }
                    }
                }.getOrDefault(emptyList())

                append(iface.name)
                append('|').append(idx)
                append('|').append(mtu)
                append('|').append(if (up) '1' else '0')
                append('|').append(if (loopback) '1' else '0')
                append('|').append(if (multicast) '1' else '0')
                append('|').append(cidrs.joinToString(","))
                append('\n')
            }
        }
    }

    fun resolveActiveDnsServersCsv(): String {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return DEFAULT_DNS_CSV

        val servers = linkedSetOf<String>()
        runCatching {
            val activeNetwork = cm.activeNetwork
            val props = if (activeNetwork != null) cm.getLinkProperties(activeNetwork) else null
            props?.dnsServers.orEmpty().forEach { addr ->
                val host = addr.hostAddress?.substringBefore('%')?.takeIf { it.isNotBlank() } ?: return@forEach
                if (addr is Inet6Address) {
                    servers.add("[$host]:53")
                } else {
                    servers.add("$host:53")
                }
            }
        }

        if (servers.isEmpty()) {
            return DEFAULT_DNS_CSV
        }
        return servers.joinToString(",")
    }

    companion object {
        private const val DEFAULT_DNS_CSV = "1.1.1.1:53,8.8.8.8:53"
    }
}
