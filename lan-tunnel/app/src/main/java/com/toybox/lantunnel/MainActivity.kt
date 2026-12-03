package com.toybox.lantunnel

import android.Manifest
import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.toybox.lantunnel.proxy.ConfigRepository
import com.toybox.lantunnel.proxy.NetworkInfoSnapshot
import com.toybox.lantunnel.proxy.ProxyConfig
import com.toybox.lantunnel.proxy.ProxyLogEntry
import com.toybox.lantunnel.proxy.ProxyStateHolder
import com.toybox.lantunnel.proxy.ProxyStatsSnapshot
import com.toybox.lantunnel.service.NetworkMonitor
import com.toybox.lantunnel.service.ProxyForegroundService
import com.toybox.lantunnel.ui.AccentCyan
import com.toybox.lantunnel.ui.BgDark
import com.toybox.lantunnel.ui.BorderSubtle
import com.toybox.lantunnel.ui.LanTunnelTheme
import com.toybox.lantunnel.ui.StatusAmber
import com.toybox.lantunnel.ui.StatusGreen
import com.toybox.lantunnel.ui.StatusRed
import com.toybox.lantunnel.ui.SurfaceCard
import com.toybox.lantunnel.ui.SurfaceElevated
import com.toybox.lantunnel.ui.TextPrimary
import com.toybox.lantunnel.ui.TextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {

    private lateinit var networkMonitor: NetworkMonitor

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        networkMonitor = NetworkMonitor(this)

        setContent {
            LanTunnelTheme {
                DisposableEffect(Unit) {
                    networkMonitor.start()
                    onDispose { networkMonitor.stop() }
                }

                LanTunnelScreen(
                    onRefreshNetwork = { networkMonitor.refresh() },
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        networkMonitor.refresh()
    }
}

@Composable
private fun LanTunnelScreen(onRefreshNetwork: () -> Unit) {
    val context = LocalContext.current
    val repo = remember { ConfigRepository(context) }
    val stats by ProxyStateHolder.stats.collectAsStateWithLifecycle()
    val netInfo by ProxyStateHolder.networkInfo.collectAsStateWithLifecycle()

    var portText by remember { mutableStateOf(repo.load().port.toString()) }
    var authEnabled by remember { mutableStateOf(repo.load().authEnabled) }
    var username by remember { mutableStateOf(repo.load().username) }
    var password by remember { mutableStateOf(repo.load().password) }
    var batteryIgnored by remember { mutableStateOf(isBatteryOptimizationIgnored(context)) }
    var testTarget by remember { mutableStateOf("example.com:80") }
    var testResult by remember { mutableStateOf<String?>(null) }
    var testing by remember { mutableStateOf(false) }

    val scope = rememberCoroutineScope()

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        ProxyForegroundService.start(context)
    }

    fun saveCurrentConfig(): ProxyConfig? {
        val port = portText.trim().toIntOrNull()
        if (port == null || port !in 1024..65535) {
            Toast.makeText(context, "端口范围需在 1024 ~ 65535 之间", Toast.LENGTH_SHORT).show()
            return null
        }
        if (authEnabled && username.isBlank()) {
            Toast.makeText(context, "启用鉴权时用户名不能为空", Toast.LENGTH_SHORT).show()
            return null
        }
        val cfg = ProxyConfig(
            port = port,
            authEnabled = authEnabled,
            username = username.trim(),
            password = password,
        )
        repo.save(cfg)
        return cfg
    }

    fun toggleProxy() {
        if (stats.running) {
            ProxyForegroundService.stop(context)
            return
        }
        saveCurrentConfig() ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            ProxyForegroundService.start(context)
        }
    }

    Scaffold(
        containerColor = BgDark,
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            HeaderBar(netInfo = netInfo, onRefresh = {
                onRefreshNetwork()
                batteryIgnored = isBatteryOptimizationIgnored(context)
            })

            HeroControlCard(
                stats = stats,
                netInfo = netInfo,
                configuredPort = portText.toIntOrNull() ?: 1080,
                onToggle = ::toggleProxy,
            )

            StatsRow(stats = stats)

            EndpointsCard(
                stats = stats,
                netInfo = netInfo,
                configuredPort = portText.toIntOrNull() ?: 1080,
                authEnabled = authEnabled,
                username = username,
                password = password,
            )

            DiagnosticsCard(
                running = stats.running,
                port = stats.port,
                authEnabled = stats.authEnabled,
                username = username,
                password = password,
                testTarget = testTarget,
                onTargetChange = { testTarget = it },
                testing = testing,
                testResult = testResult,
                onRunTest = {
                    if (!stats.running) {
                        testResult = "请先启动代理服务后再测试"
                        return@DiagnosticsCard
                    }
                    testing = true
                    testResult = null
                    scope.launch {
                        testResult = runSocks5Diagnostic(
                            proxyPort = stats.port,
                            authEnabled = stats.authEnabled,
                            username = username,
                            password = password,
                            targetHostPort = testTarget.trim(),
                        )
                        testing = false
                    }
                },
            )

            SettingsCard(
                running = stats.running,
                portText = portText,
                onPortChange = { portText = it.filter { ch -> ch.isDigit() }.take(5) },
                authEnabled = authEnabled,
                onAuthToggle = { authEnabled = it },
                username = username,
                onUsernameChange = { username = it },
                password = password,
                onPasswordChange = { password = it },
                batteryIgnored = batteryIgnored,
                onSaveClick = {
                    if (saveCurrentConfig() != null) {
                        Toast.makeText(context, "配置已保存", Toast.LENGTH_SHORT).show()
                    }
                },
                onRequestBatteryIgnore = {
                    requestBatteryOptimizationExemption(context)
                },
            )

            LogsCard(
                logs = stats.recentLogs,
                onClear = {
                    ProxyStateHolder.updateStats { it.copy(recentLogs = emptyList()) }
                },
            )

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun HeaderBar(netInfo: NetworkInfoSnapshot, onRefresh: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "LanTunnel",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = TextPrimary,
                maxLines = 1,
            )
            Text(
                text = "SOCKS5 / HTTP 代理隧道",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            VpnBadge(vpnActive = netInfo.vpnActive)
            IconButton(
                onClick = onRefresh,
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(SurfaceCard),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = "刷新网络状态",
                    tint = TextSecondary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun VpnBadge(vpnActive: Boolean) {
    val bg = if (vpnActive) StatusGreen.copy(alpha = 0.16f) else StatusAmber.copy(alpha = 0.15f)
    val fg = if (vpnActive) StatusGreen else StatusAmber
    Surface(
        color = bg,
        shape = RoundedCornerShape(999.dp),
        border = BorderStroke(1.dp, fg.copy(alpha = 0.4f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(
                imageVector = if (vpnActive) Icons.Rounded.VpnKey else Icons.Rounded.WarningAmber,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = if (vpnActive) "VPN 已激活" else "未检测到 VPN",
                color = fg,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

@Composable
private fun HeroControlCard(
    stats: ProxyStatsSnapshot,
    netInfo: NetworkInfoSnapshot,
    configuredPort: Int,
    onToggle: () -> Unit,
) {
    val buttonColor by animateColorAsState(
        targetValue = if (stats.running) StatusRed else AccentCyan,
        label = "toggleColor",
    )
    val displayPort = if (stats.running) stats.port else configuredPort
    val primaryIp = netInfo.addresses.firstOrNull()?.ip ?: "0.0.0.0"

    Card(
        colors = CardDefaults.cardColors(containerColor = SurfaceCard),
        border = BorderStroke(
            1.dp,
            if (stats.running) StatusGreen.copy(alpha = 0.45f) else BorderSubtle,
        ),
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(if (stats.running) StatusGreen else TextSecondary.copy(alpha = 0.5f)),
                    )
                    Column {
                        Text(
                            text = if (stats.running) "隧道运行中" else "隧道已停止",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary,
                        )
                        Text(
                            text = if (stats.running) {
                                "监听 0.0.0.0:$displayPort · 局域网入口 $primaryIp:$displayPort"
                            } else {
                                "将监听 0.0.0.0:$displayPort (同时支持 SOCKS5 / HTTP)"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                        )
                    }
                }
            }

            if (stats.lastError != null) {
                Surface(
                    color = StatusRed.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text(
                        text = "错误: ${stats.lastError}",
                        color = StatusRed,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            }

            Button(
                onClick = onToggle,
                colors = ButtonDefaults.buttonColors(
                    containerColor = buttonColor,
                    contentColor = if (stats.running) Color.White else Color(0xFF04131E),
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
            ) {
                Icon(
                    imageVector = if (stats.running) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                    contentDescription = null,
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (stats.running) "停止代理隧道" else "启动代理隧道",
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                )
            }
        }
    }
}

@Composable
private fun StatsRow(stats: ProxyStatsSnapshot) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        StatTile(
            label = "活跃连接",
            value = stats.activeConnections.toString(),
            modifier = Modifier.weight(1f),
        )
        StatTile(
            label = "总连接数",
            value = stats.totalConnections.toString(),
            modifier = Modifier.weight(1f),
        )
        StatTile(
            label = "上传 (TX)",
            value = formatBytes(stats.txBytes),
            modifier = Modifier.weight(1f),
        )
        StatTile(
            label = "下载 (RX)",
            value = formatBytes(stats.rxBytes),
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun StatTile(label: String, value: String, modifier: Modifier = Modifier) {
    Card(
        colors = CardDefaults.cardColors(containerColor = SurfaceCard),
        border = BorderStroke(1.dp, BorderSubtle),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(text = label, fontSize = 11.sp, color = TextSecondary, maxLines = 1)
            Text(
                text = value,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun EndpointsCard(
    stats: ProxyStatsSnapshot,
    netInfo: NetworkInfoSnapshot,
    configuredPort: Int,
    authEnabled: Boolean,
    username: String,
    password: String,
) {
    val context = LocalContext.current
    val port = if (stats.running) stats.port else configuredPort
    val authPrefix = if (authEnabled && username.isNotBlank()) {
        "${username.trim()}:$password@"
    } else {
        ""
    }
    val primaryIp = netInfo.addresses.firstOrNull()?.ip ?: "192.168.x.x"

    Card(
        colors = CardDefaults.cardColors(containerColor = SurfaceCard),
        border = BorderStroke(1.dp, BorderSubtle),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(Icons.Rounded.Router, contentDescription = null, tint = AccentCyan, modifier = Modifier.size(18.dp))
                Text("局域网代理配置 (点击可复制)", fontWeight = FontWeight.SemiBold, color = TextPrimary)
            }

            if (netInfo.addresses.isEmpty()) {
                Text(
                    text = "暂未检测到 Wi-Fi / 热点 IPv4 地址，请先连接局域网或开启热点",
                    style = MaterialTheme.typography.bodySmall,
                    color = StatusAmber,
                )
            } else {
                netInfo.addresses.forEach { addr ->
                    CopyableRow(
                        label = "${addr.label} · IP",
                        value = "${addr.ip}:$port",
                        onCopy = { copyText(context, "${addr.ip}:$port") },
                    )
                }
            }

            HorizontalDivider(color = BorderSubtle)

            val socksUrl = "socks5h://${authPrefix}$primaryIp:$port"
            val httpUrl = "http://${authPrefix}$primaryIp:$port"
            val exportCmd = "export all_proxy=$socksUrl http_proxy=$httpUrl https_proxy=$httpUrl"
            val exportDisplay = "export all_proxy=$socksUrl\nexport http_proxy=$httpUrl\nexport https_proxy=$httpUrl"

            CopyableRow(
                label = "SOCKS5 (推荐 socks5h 走手机侧 DNS 解析内网域名)",
                value = socksUrl,
                onCopy = { copyText(context, socksUrl) },
            )
            CopyableRow(
                label = "HTTP / HTTPS 代理",
                value = httpUrl,
                onCopy = { copyText(context, httpUrl) },
            )
            CopyableRow(
                label = "终端一键环境变量",
                value = exportDisplay,
                singleLineScroll = true,
                onCopy = { copyText(context, exportCmd) },
            )
        }
    }
}

@Composable
private fun CopyableRow(
    label: String,
    value: String,
    singleLineScroll: Boolean = false,
    onCopy: () -> Unit,
) {
    Surface(
        color = SurfaceElevated,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onCopy),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = label, fontSize = 11.sp, color = TextSecondary)
                Spacer(modifier = Modifier.height(3.dp))
                val valueModifier = if (singleLineScroll) {
                    Modifier.horizontalScroll(rememberScrollState())
                } else {
                    Modifier
                }
                Text(
                    text = value,
                    fontSize = if (singleLineScroll) 11.5.sp else 13.sp,
                    lineHeight = if (singleLineScroll) 17.sp else 18.sp,
                    fontFamily = FontFamily.Monospace,
                    color = TextPrimary,
                    softWrap = !singleLineScroll,
                    modifier = valueModifier,
                )
            }
            Icon(
                imageVector = Icons.Rounded.ContentCopy,
                contentDescription = "复制",
                tint = AccentCyan,
                modifier = Modifier
                    .padding(start = 8.dp)
                    .size(18.dp),
            )
        }
    }
}

@Composable
private fun DiagnosticsCard(
    running: Boolean,
    port: Int,
    authEnabled: Boolean,
    username: String,
    password: String,
    testTarget: String,
    onTargetChange: (String) -> Unit,
    testing: Boolean,
    testResult: String?,
    onRunTest: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = SurfaceCard),
        border = BorderStroke(1.dp, BorderSubtle),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(Icons.Rounded.Speed, contentDescription = null, tint = AccentCyan, modifier = Modifier.size(18.dp))
                Text("连通性诊断 (验证代理与 VPN 路由)", fontWeight = FontWeight.SemiBold, color = TextPrimary)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = testTarget,
                    onValueChange = onTargetChange,
                    label = { Text("测试目标 host:port") },
                    singleLine = true,
                    colors = textFieldColors(),
                    modifier = Modifier.weight(1f),
                )
                Button(
                    onClick = onRunTest,
                    enabled = !testing,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (running) AccentCyan else SurfaceElevated,
                        contentColor = if (running) Color(0xFF04131E) else TextSecondary,
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .padding(top = 6.dp)
                        .height(56.dp),
                ) {
                    Text(if (testing) "测试中" else "自检")
                }
            }

            if (testResult != null) {
                Surface(
                    color = SurfaceElevated,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = testResult,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        color = if (testResult.startsWith("PASS")) StatusGreen else StatusAmber,
                        modifier = Modifier.padding(10.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsCard(
    running: Boolean,
    portText: String,
    onPortChange: (String) -> Unit,
    authEnabled: Boolean,
    onAuthToggle: (Boolean) -> Unit,
    username: String,
    onUsernameChange: (String) -> Unit,
    password: String,
    onPasswordChange: (String) -> Unit,
    batteryIgnored: Boolean,
    onSaveClick: () -> Unit,
    onRequestBatteryIgnore: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = SurfaceCard),
        border = BorderStroke(1.dp, BorderSubtle),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(Icons.Rounded.Security, contentDescription = null, tint = AccentCyan, modifier = Modifier.size(18.dp))
                Text("代理参数与后台保活", fontWeight = FontWeight.SemiBold, color = TextPrimary)
            }

            if (running) {
                Text(
                    text = "服务运行中，修改端口或密码后需重启隧道生效",
                    fontSize = 12.sp,
                    color = StatusAmber,
                )
            }

            OutlinedTextField(
                value = portText,
                onValueChange = onPortChange,
                enabled = !running,
                label = { Text("监听端口 (1024 - 65535)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                colors = textFieldColors(),
                modifier = Modifier.fillMaxWidth(),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Rounded.Lock, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(18.dp))
                    Column {
                        Text("启用账号密码鉴权", color = TextPrimary, fontSize = 14.sp)
                        Text("防止同一局域网其他设备未授权蹭网", color = TextSecondary, fontSize = 11.sp)
                    }
                }
                Switch(
                    checked = authEnabled,
                    enabled = !running,
                    onCheckedChange = onAuthToggle,
                    colors = SwitchDefaults.colors(checkedThumbColor = BgDark, checkedTrackColor = AccentCyan),
                )
            }

            if (authEnabled) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedTextField(
                        value = username,
                        onValueChange = onUsernameChange,
                        enabled = !running,
                        label = { Text("用户名") },
                        singleLine = true,
                        colors = textFieldColors(),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = password,
                        onValueChange = onPasswordChange,
                        enabled = !running,
                        label = { Text("密码") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        colors = textFieldColors(),
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = onSaveClick,
                    enabled = !running,
                    border = BorderStroke(1.dp, BorderSubtle),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Text("保存配置", color = TextPrimary)
                }

                OutlinedButton(
                    onClick = onRequestBatteryIgnore,
                    border = BorderStroke(
                        1.dp,
                        if (batteryIgnored) StatusGreen.copy(alpha = 0.45f) else StatusAmber.copy(alpha = 0.6f),
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = if (batteryIgnored) Icons.Rounded.CheckCircle else Icons.Rounded.BatteryChargingFull,
                        contentDescription = null,
                        tint = if (batteryIgnored) StatusGreen else StatusAmber,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (batteryIgnored) "已免电池优化" else "关闭电池优化",
                        color = if (batteryIgnored) StatusGreen else StatusAmber,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun LogsCard(logs: List<ProxyLogEntry>, onClear: () -> Unit) {
    val timeFormatter = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }

    Card(
        colors = CardDefaults.cardColors(containerColor = SurfaceCard),
        border = BorderStroke(1.dp, BorderSubtle),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("最近连接日志 (${logs.size})", fontWeight = FontWeight.SemiBold, color = TextPrimary)
                IconButton(onClick = onClear, modifier = Modifier.size(28.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteSweep,
                        contentDescription = "清空日志",
                        tint = TextSecondary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            if (logs.isEmpty()) {
                Text(
                    text = "等待连接进入… 当电脑或局域网设备配置好代理后，这里会实时显示目标域名和状态。",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
            } else {
                logs.take(25).forEach { entry ->
                    val statusColor = when (entry.status) {
                        "OK" -> StatusGreen
                        "AUTH_ERR", "ERR", "REJECT" -> StatusRed
                        else -> StatusAmber
                    }
                    Surface(
                        color = SurfaceElevated,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = timeFormatter.format(Date(entry.timestampMs)),
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                color = TextSecondary,
                            )
                            Text(
                                text = entry.protocol,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = AccentCyan,
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = entry.target,
                                    fontSize = 12.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (entry.detail.isNotEmpty()) {
                                    Text(
                                        text = entry.detail,
                                        fontSize = 11.sp,
                                        color = statusColor,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            Text(
                                text = entry.status,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = statusColor,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun textFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = AccentCyan,
    unfocusedBorderColor = BorderSubtle,
    focusedTextColor = TextPrimary,
    unfocusedTextColor = TextPrimary,
    focusedLabelColor = AccentCyan,
    unfocusedLabelColor = TextSecondary,
)

private fun copyText(context: Context, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("LanTunnel", text))
    Toast.makeText(context, "已复制", Toast.LENGTH_SHORT).show()
}

private fun isBatteryOptimizationIgnored(context: Context): Boolean {
    val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    return pm.isIgnoringBatteryOptimizations(context.packageName)
}

@SuppressLint("BatteryLife")
private fun requestBatteryOptimizationExemption(context: Context) {
    try {
        val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
            data = Uri.parse("package:${context.packageName}")
        }
        context.startActivity(intent)
    } catch (_: Exception) {
        context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024) return String.format(Locale.US, "%.1f MB", mb)
    val gb = mb / 1024.0
    return String.format(Locale.US, "%.2f GB", gb)
}

private suspend fun runSocks5Diagnostic(
    proxyPort: Int,
    authEnabled: Boolean,
    username: String,
    password: String,
    targetHostPort: String,
): String = withContext(Dispatchers.IO) {
    val parts = targetHostPort.split(":")
    val host = parts.getOrNull(0)?.trim().orEmpty()
    val port = parts.getOrNull(1)?.trim()?.toIntOrNull() ?: 80
    if (host.isEmpty()) return@withContext "FAIL: 目标地址不能为空"

    val startMs = System.currentTimeMillis()
    try {
        Socket().use { s ->
            s.soTimeout = 10_000
            s.connect(InetSocketAddress("127.0.0.1", proxyPort), 5_000)
            val out = s.getOutputStream()
            val inp = s.getInputStream()

            if (authEnabled) {
                out.write(byteArrayOf(0x05, 0x01, 0x02))
            } else {
                out.write(byteArrayOf(0x05, 0x01, 0x00))
            }
            out.flush()

            val greeting = ByteArray(2)
            if (inp.read(greeting) != 2 || greeting[0] != 0x05.toByte()) {
                return@withContext "FAIL: 代理握手响应异常"
            }
            if (greeting[1] == 0xFF.toByte()) {
                return@withContext "FAIL: 代理鉴权方法不匹配"
            }
            if (greeting[1] == 0x02.toByte()) {
                val u = username.toByteArray(StandardCharsets.UTF_8)
                val p = password.toByteArray(StandardCharsets.UTF_8)
                val authPkt = ByteArrayOutputStream().apply {
                    write(0x01)
                    write(u.size)
                    write(u)
                    write(p.size)
                    write(p)
                }.toByteArray()
                out.write(authPkt)
                out.flush()
                val authResp = ByteArray(2)
                if (inp.read(authResp) != 2 || authResp[1] != 0x00.toByte()) {
                    return@withContext "FAIL: 用户名或密码校验失败"
                }
            }

            val hostBytes = host.toByteArray(StandardCharsets.UTF_8)
            val req = ByteArrayOutputStream().apply {
                write(byteArrayOf(0x05, 0x01, 0x00, 0x03, hostBytes.size.toByte()))
                write(hostBytes)
                write((port ushr 8) and 0xFF)
                write(port and 0xFF)
            }.toByteArray()
            out.write(req)
            out.flush()

            val hdr = ByteArray(4)
            if (inp.read(hdr) != 4) {
                return@withContext "FAIL: 未收到连接回复"
            }
            if (hdr[1] != 0x00.toByte()) {
                return@withContext "FAIL: 代理连接 $host:$port 失败 (SOCKS5 rep=0x${hdr[1].toUByte().toString(16)})"
            }
            val elapsed = System.currentTimeMillis() - startMs
            "PASS: 通过代理成功连通 $host:$port (${elapsed}ms)"
        }
    } catch (e: Exception) {
        "FAIL: ${e.message ?: e.javaClass.simpleName}"
    }
}
