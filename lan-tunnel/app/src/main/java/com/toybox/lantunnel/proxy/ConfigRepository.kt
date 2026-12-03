package com.toybox.lantunnel.proxy

import android.content.Context

class ConfigRepository(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): ProxyConfig = ProxyConfig(
        port = prefs.getInt(KEY_PORT, 1080).coerceIn(1024, 65535),
        authEnabled = prefs.getBoolean(KEY_AUTH_ENABLED, false),
        username = prefs.getString(KEY_USERNAME, "") ?: "",
        password = prefs.getString(KEY_PASSWORD, "") ?: "",
    )

    fun save(config: ProxyConfig) {
        prefs.edit()
            .putInt(KEY_PORT, config.port.coerceIn(1024, 65535))
            .putBoolean(KEY_AUTH_ENABLED, config.authEnabled)
            .putString(KEY_USERNAME, config.username)
            .putString(KEY_PASSWORD, config.password)
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "lan_tunnel_prefs"
        private const val KEY_PORT = "port"
        private const val KEY_AUTH_ENABLED = "auth_enabled"
        private const val KEY_USERNAME = "username"
        private const val KEY_PASSWORD = "password"
    }
}
