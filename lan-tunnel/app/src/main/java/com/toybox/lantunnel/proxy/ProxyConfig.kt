package com.toybox.lantunnel.proxy

data class ProxyConfig(
    val port: Int = 1080,
    val authEnabled: Boolean = false,
    val username: String = "",
    val password: String = "",
)
