package com.toybox.lantunnel.proxy

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class ProxyLogEntry(
    val id: Long,
    val timestampMs: Long,
    val protocol: String,
    val target: String,
    val status: String,
    val detail: String = "",
)

data class ProxyStatsSnapshot(
    val running: Boolean = false,
    val port: Int = 1080,
    val authEnabled: Boolean = false,
    val activeConnections: Int = 0,
    val totalConnections: Long = 0L,
    val txBytes: Long = 0L,
    val rxBytes: Long = 0L,
    val lastError: String? = null,
    val recentLogs: List<ProxyLogEntry> = emptyList(),
)

data class NetworkInterfaceAddress(
    val label: String,
    val ip: String,
)

data class NetworkInfoSnapshot(
    val vpnActive: Boolean = false,
    val vpnTransportsSummary: String = "",
    val addresses: List<NetworkInterfaceAddress> = emptyList(),
)

object ProxyStateHolder {
    private val _stats = MutableStateFlow(ProxyStatsSnapshot())
    val stats: StateFlow<ProxyStatsSnapshot> = _stats.asStateFlow()

    private val _networkInfo = MutableStateFlow(NetworkInfoSnapshot())
    val networkInfo: StateFlow<NetworkInfoSnapshot> = _networkInfo.asStateFlow()

    fun updateStats(transform: (ProxyStatsSnapshot) -> ProxyStatsSnapshot) {
        _stats.update(transform)
    }

    fun updateNetworkInfo(info: NetworkInfoSnapshot) {
        _networkInfo.value = info
    }
}
