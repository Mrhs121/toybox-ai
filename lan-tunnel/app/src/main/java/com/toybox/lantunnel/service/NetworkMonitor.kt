package com.toybox.lantunnel.service

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import com.toybox.lantunnel.proxy.NetworkInfoSnapshot
import com.toybox.lantunnel.proxy.NetworkInterfaceAddress
import com.toybox.lantunnel.proxy.ProxyStateHolder
import java.net.Inet4Address
import java.net.NetworkInterface

class NetworkMonitor(context: Context) {
    private val connectivityManager =
        context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = refresh()
        override fun onLost(network: Network) = refresh()
        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) = refresh()
        override fun onLinkPropertiesChanged(network: Network, linkProperties: android.net.LinkProperties) = refresh()
    }

    private var registered = false

    fun start() {
        refresh()
        if (registered) return
        try {
            val request = NetworkRequest.Builder()
                .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                .build()
            connectivityManager.registerNetworkCallback(request, callback)
            registered = true
        } catch (_: Exception) {
        }
    }

    fun stop() {
        if (!registered) return
        try {
            connectivityManager.unregisterNetworkCallback(callback)
        } catch (_: Exception) {
        }
        registered = false
    }

    fun refresh() {
        ProxyStateHolder.updateNetworkInfo(collectSnapshot())
    }

    @Suppress("DEPRECATION")
    private fun collectSnapshot(): NetworkInfoSnapshot {
        var vpnActive = false
        val transports = mutableSetOf<String>()

        try {
            val networks = connectivityManager.allNetworks
            for (net in networks) {
                val caps = connectivityManager.getNetworkCapabilities(net) ?: continue
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) {
                    vpnActive = true
                    transports.add("VPN")
                }
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                    transports.add("Wi-Fi")
                }
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) {
                    transports.add("蜂窝网络")
                }
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) {
                    transports.add("以太网")
                }
            }
        } catch (_: Exception) {
        }

        val addresses = mutableListOf<NetworkInterfaceAddress>()
        try {
            val ifaces = NetworkInterface.getNetworkInterfaces()
            while (ifaces != null && ifaces.hasMoreElements()) {
                val iface = ifaces.nextElement()
                if (!iface.isUp || iface.isLoopback) continue
                val name = iface.name.lowercase()
                if (name.startsWith("tun") ||
                    name.startsWith("ppp") ||
                    name.startsWith("utun") ||
                    name.startsWith("dummy") ||
                    name.startsWith("rmnet") ||
                    name.startsWith("ccmni") ||
                    name.startsWith("pdp") ||
                    name.startsWith("wwan") ||
                    name.startsWith("clat")
                ) {
                    continue
                }
                val enumAddrs = iface.inetAddresses
                while (enumAddrs.hasMoreElements()) {
                    val addr = enumAddrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val ip = addr.hostAddress ?: continue
                        addresses.add(
                            NetworkInterfaceAddress(
                                label = friendlyInterfaceLabel(name),
                                ip = ip,
                            )
                        )
                    }
                }
            }
        } catch (_: Exception) {
        }

        // Prioritize Wi-Fi / Hotspot / LAN private IPs first
        val sorted = addresses.sortedWith(
            compareBy<NetworkInterfaceAddress> {
                when {
                    it.label.startsWith("Wi-Fi") -> 0
                    it.label.startsWith("热点") -> 1
                    it.label.startsWith("USB") -> 2
                    else -> 3
                }
            }.thenBy { it.ip }
        )

        return NetworkInfoSnapshot(
            vpnActive = vpnActive,
            vpnTransportsSummary = transports.joinToString(" + "),
            addresses = sorted,
        )
    }

    private fun friendlyInterfaceLabel(name: String): String = when {
        name.startsWith("wlan") || name.startsWith("wifi") -> "Wi-Fi ($name)"
        name.startsWith("ap") || name.startsWith("softap") || name.startsWith("swlan") -> "热点 ($name)"
        name.startsWith("rndis") || name.startsWith("usb") -> "USB 共享 ($name)"
        name.startsWith("eth") -> "以太网 ($name)"
        else -> name
    }
}
