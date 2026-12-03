package com.toybox.lantunnel.service

import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.toybox.lantunnel.proxy.ConfigRepository
import com.toybox.lantunnel.proxy.ProxyStateHolder

class ProxyTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        updateTileState()
    }

    override fun onClick() {
        super.onClick()
        val running = ProxyStateHolder.stats.value.running
        if (running) {
            ProxyForegroundService.stop(this)
        } else {
            ProxyForegroundService.start(this)
        }
        updateTileState()
    }

    private fun updateTileState() {
        val tile = qsTile ?: return
        val stats = ProxyStateHolder.stats.value
        val port = if (stats.running) stats.port else ConfigRepository(this).load().port
        tile.state = if (stats.running) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = "LanTunnel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = if (stats.running) "运行中 :$port" else "已停止"
        }
        tile.updateTile()
    }
}
