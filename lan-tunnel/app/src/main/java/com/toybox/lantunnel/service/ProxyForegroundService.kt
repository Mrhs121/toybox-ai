package com.toybox.lantunnel.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.service.quicksettings.TileService
import androidx.core.app.NotificationCompat
import com.toybox.lantunnel.MainActivity
import com.toybox.lantunnel.R
import com.toybox.lantunnel.proxy.ConfigRepository
import com.toybox.lantunnel.proxy.ProxyServer
import com.toybox.lantunnel.proxy.ProxyStateHolder

class ProxyForegroundService : Service() {

    private var proxyServer: ProxyServer? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private lateinit var networkMonitor: NetworkMonitor

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        networkMonitor = NetworkMonitor(this).apply { start() }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopProxy()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_TOGGLE -> {
                if (ProxyStateHolder.stats.value.running) {
                    stopProxy()
                    stopSelf()
                    return START_NOT_STICKY
                } else {
                    startProxy()
                }
            }
            else -> startProxy()
        }
        return START_STICKY
    }

    override fun onDestroy() {
        stopProxy()
        networkMonitor.stop()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startProxy() {
        if (proxyServer != null) {
            updateNotification()
            return
        }

        val config = ConfigRepository(this).load()
        acquireLocks()

        val initialNotification = buildNotification(
            port = config.port,
            activeConns = 0,
            error = null,
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                initialNotification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
        } else {
            startForeground(NOTIFICATION_ID, initialNotification)
        }

        val server = ProxyServer(config) { snapshot ->
            ProxyStateHolder.updateStats { snapshot }
            updateNotification()
            requestTileRefresh()
        }

        try {
            server.start()
            proxyServer = server
            networkMonitor.refresh()
            requestTileRefresh()
        } catch (e: Exception) {
            ProxyStateHolder.updateStats {
                it.copy(running = false, lastError = e.message ?: "启动失败")
            }
            releaseLocks()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun stopProxy() {
        proxyServer?.stop()
        proxyServer = null
        releaseLocks()
        ProxyStateHolder.updateStats { it.copy(running = false, activeConnections = 0) }
        stopForeground(STOP_FOREGROUND_REMOVE)
        requestTileRefresh()
    }

    @Suppress("DEPRECATION")
    private fun acquireLocks() {
        if (wakeLock == null) {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "LanTunnel::ProxyWakeLock").apply {
                setReferenceCounted(false)
                acquire()
            }
        }
        if (wifiLock == null) {
            val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                WifiManager.WIFI_MODE_FULL_LOW_LATENCY
            } else {
                WifiManager.WIFI_MODE_FULL
            }
            wifiLock = wm.createWifiLock(mode, "LanTunnel::WifiLock").apply {
                setReferenceCounted(false)
                acquire()
            }
        }
    }

    private fun releaseLocks() {
        try {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        } catch (_: Exception) {
        }
        wakeLock = null
        try {
            if (wifiLock?.isHeld == true) wifiLock?.release()
        } catch (_: Exception) {
        }
        wifiLock = null
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "局域网隧道服务",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "保持 SOCKS5 / HTTP 代理在后台持续运行"
                setShowBadge(false)
            }
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }
    }

    private fun updateNotification() {
        if (proxyServer == null) return
        val stats = ProxyStateHolder.stats.value
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(
            NOTIFICATION_ID,
            buildNotification(stats.port, stats.activeConnections, stats.lastError),
        )
    }

    private fun buildNotification(port: Int, activeConns: Int, error: String?): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, ProxyForegroundService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val net = ProxyStateHolder.networkInfo.value
        val primaryIp = net.addresses.firstOrNull()?.ip ?: "0.0.0.0"
        val vpnTag = if (net.vpnActive) "VPN 已连接" else "无 VPN"
        val contentText = if (error != null) {
            "错误: $error"
        } else {
            "$primaryIp:$port · $vpnTag · 活跃连接 $activeConns"
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_tunnel_tile)
            .setContentTitle("LanTunnel 代理运行中")
            .setContentText(contentText)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(openIntent)
            .addAction(0, "停止隧道", stopIntent)
            .build()
    }

    private fun requestTileRefresh() {
        try {
            TileService.requestListeningState(
                this,
                ComponentName(this, ProxyTileService::class.java),
            )
        } catch (_: Exception) {
        }
    }

    companion object {
        const val ACTION_START = "com.toybox.lantunnel.ACTION_START"
        const val ACTION_STOP = "com.toybox.lantunnel.ACTION_STOP"
        const val ACTION_TOGGLE = "com.toybox.lantunnel.ACTION_TOGGLE"
        private const val CHANNEL_ID = "lan_tunnel_service"
        private const val NOTIFICATION_ID = 1080

        fun start(context: Context) {
            val intent = Intent(context, ProxyForegroundService::class.java).apply {
                action = ACTION_START
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, ProxyForegroundService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
}
