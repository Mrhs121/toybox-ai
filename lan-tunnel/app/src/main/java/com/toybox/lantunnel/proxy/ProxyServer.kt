package com.toybox.lantunnel.proxy

import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.ConnectException
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.nio.charset.StandardCharsets
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Dual-protocol (SOCKS5 + HTTP/HTTPS CONNECT) TCP proxy server listening on 0.0.0.0.
 *
 * Outbound sockets are created with the platform default Socket() without binding to a
 * specific physical interface, so Android routes outbound traffic through the active
 * VpnService when a corporate VPN is connected.
 */
class ProxyServer(
    private val config: ProxyConfig,
    private val onStatsChanged: (ProxyStatsSnapshot) -> Unit = {},
) {
    private val running = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private var acceptThread: Thread? = null
    private val executor: ExecutorService = Executors.newCachedThreadPool()
    private val activeSockets = ConcurrentHashMap.newKeySet<Socket>()

    private val activeConnections = AtomicInteger(0)
    private val totalConnections = AtomicLong(0L)
    private val txBytes = AtomicLong(0L)
    private val rxBytes = AtomicLong(0L)
    private val logSeq = AtomicLong(0L)
    private val recentLogs = ArrayDeque<ProxyLogEntry>(MAX_LOG_ENTRIES)
    @Volatile
    private var lastError: String? = null

    val boundPort: Int
        get() = serverSocket?.localPort ?: config.port

    fun start() {
        if (!running.compareAndSet(false, true)) return
        try {
            val server = ServerSocket().apply {
                reuseAddress = true
                bind(InetSocketAddress(InetAddress.getByName("0.0.0.0"), config.port), 128)
            }
            serverSocket = server
            lastError = null
            emitStats()

            acceptThread = Thread({
                while (running.get()) {
                    val client = try {
                        server.accept()
                    } catch (_: SocketException) {
                        break
                    } catch (e: IOException) {
                        if (running.get()) {
                            lastError = e.message ?: "Accept error"
                            emitStats()
                        }
                        break
                    }
                    activeSockets.add(client)
                    executor.execute {
                        handleClient(client)
                    }
                }
            }, "LanTunnel-Accept").apply {
                isDaemon = true
                start()
            }
        } catch (e: Exception) {
            running.set(false)
            lastError = e.message ?: e.javaClass.simpleName
            closeQuietly(serverSocket)
            serverSocket = null
            emitStats()
            throw e
        }
    }

    fun stop() {
        if (!running.compareAndSet(true, false)) return
        closeQuietly(serverSocket)
        serverSocket = null
        activeSockets.forEach { closeQuietly(it) }
        activeSockets.clear()
        executor.shutdownNow()
        activeConnections.set(0)
        emitStats()
    }

    fun clearLogs() {
        synchronized(recentLogs) {
            recentLogs.clear()
        }
        emitStats()
    }

    private fun handleClient(client: Socket) {
        try {
            client.soTimeout = HANDSHAKE_TIMEOUT_MS
            client.tcpNoDelay = true
            val input = client.getInputStream()
            val output = client.getOutputStream()

            val firstByte = input.read()
            if (firstByte == -1) return

            when {
                firstByte == SOCKS_VERSION_5 -> handleSocks5(client, input, output)
                firstByte in 'A'.code..'Z'.code -> handleHttp(firstByte, client, input, output)
                else -> {
                    appendLog("RAW", client.inetAddress.hostAddress ?: "unknown", "REJECT", "Unsupported byte: 0x${firstByte.toString(16)}")
                }
            }
        } catch (_: SocketTimeoutException) {
            // Handshake timeout from idle/scanner client
        } catch (_: EOFException) {
            // Client closed early
        } catch (_: SocketException) {
            // Closed or reset
        } catch (e: Exception) {
            appendLog("PROXY", client.inetAddress?.hostAddress ?: "client", "ERR", e.message ?: e.javaClass.simpleName)
        } finally {
            activeSockets.remove(client)
            closeQuietly(client)
        }
    }

    // ==================== SOCKS5 (RFC 1928 / RFC 1929) ====================

    private fun handleSocks5(client: Socket, input: InputStream, output: OutputStream) {
        val nMethods = readUnsignedByte(input)
        val methods = readExact(input, nMethods)

        val requiredMethod = if (config.authEnabled) SOCKS_AUTH_USERPASS else SOCKS_AUTH_NONE
        if (!methods.contains(requiredMethod.toByte())) {
            output.write(byteArrayOf(SOCKS_VERSION_5.toByte(), SOCKS_AUTH_NO_ACCEPTABLE.toByte()))
            output.flush()
            appendLog("SOCKS5", client.inetAddress.hostAddress ?: "client", "AUTH_ERR", "No acceptable auth method")
            return
        }

        output.write(byteArrayOf(SOCKS_VERSION_5.toByte(), requiredMethod.toByte()))
        output.flush()

        if (config.authEnabled && !verifySocks5UserPass(input, output)) {
            appendLog("SOCKS5", client.inetAddress.hostAddress ?: "client", "AUTH_ERR", "Invalid credentials")
            return
        }

        val ver = readUnsignedByte(input)
        if (ver != SOCKS_VERSION_5) return
        val cmd = readUnsignedByte(input)
        readUnsignedByte(input) // RSV
        val atyp = readUnsignedByte(input)

        val targetHost = when (atyp) {
            SOCKS_ATYP_IPV4 -> InetAddress.getByAddress(readExact(input, 4)).hostAddress!!
            SOCKS_ATYP_DOMAIN -> {
                val len = readUnsignedByte(input)
                String(readExact(input, len), StandardCharsets.UTF_8)
            }
            SOCKS_ATYP_IPV6 -> InetAddress.getByAddress(readExact(input, 16)).hostAddress!!
            else -> {
                sendSocks5Reply(output, SOCKS_REP_ADDR_NOT_SUPPORTED, null, 0)
                return
            }
        }
        val targetPort = (readUnsignedByte(input) shl 8) or readUnsignedByte(input)

        if (cmd != SOCKS_CMD_CONNECT) {
            sendSocks5Reply(output, SOCKS_REP_CMD_NOT_SUPPORTED, null, 0)
            appendLog("SOCKS5", "$targetHost:$targetPort", "UNSUPPORTED", "CMD=$cmd")
            return
        }

        val upstream = try {
            connectUpstream(targetHost, targetPort)
        } catch (e: Exception) {
            val rep = mapConnectExceptionToSocksReply(e)
            sendSocks5Reply(output, rep, null, 0)
            appendLog("SOCKS5", "$targetHost:$targetPort", "ERR", e.message ?: e.javaClass.simpleName)
            return
        }

        sendSocks5Reply(output, SOCKS_REP_SUCCEEDED, upstream.localAddress, upstream.localPort)
        client.soTimeout = 0
        appendLog("SOCKS5", "$targetHost:$targetPort", "OK")
        relay(client, upstream)
    }

    private fun verifySocks5UserPass(input: InputStream, output: OutputStream): Boolean {
        val subVer = readUnsignedByte(input)
        if (subVer != 0x01) {
            output.write(byteArrayOf(0x01, 0x01))
            output.flush()
            return false
        }
        val uLen = readUnsignedByte(input)
        val user = String(readExact(input, uLen), StandardCharsets.UTF_8)
        val pLen = readUnsignedByte(input)
        val pass = String(readExact(input, pLen), StandardCharsets.UTF_8)

        val ok = user == config.username && pass == config.password
        output.write(byteArrayOf(0x01, if (ok) 0x00 else 0x01))
        output.flush()
        return ok
    }

    private fun sendSocks5Reply(output: OutputStream, rep: Int, bindAddr: InetAddress?, bindPort: Int) {
        val addrBytes: ByteArray
        val atyp: Byte
        when (bindAddr) {
            is Inet6Address -> {
                atyp = SOCKS_ATYP_IPV6.toByte()
                addrBytes = bindAddr.address
            }
            is Inet4Address -> {
                atyp = SOCKS_ATYP_IPV4.toByte()
                addrBytes = bindAddr.address
            }
            else -> {
                atyp = SOCKS_ATYP_IPV4.toByte()
                addrBytes = byteArrayOf(0, 0, 0, 0)
            }
        }
        val packet = ByteArray(4 + addrBytes.size + 2)
        packet[0] = SOCKS_VERSION_5.toByte()
        packet[1] = rep.toByte()
        packet[2] = 0x00
        packet[3] = atyp
        System.arraycopy(addrBytes, 0, packet, 4, addrBytes.size)
        packet[4 + addrBytes.size] = ((bindPort ushr 8) and 0xFF).toByte()
        packet[5 + addrBytes.size] = (bindPort and 0xFF).toByte()
        output.write(packet)
        output.flush()
    }

    private fun mapConnectExceptionToSocksReply(e: Exception): Int = when (e) {
        is ConnectException -> SOCKS_REP_CONN_REFUSED
        is UnknownHostException, is SocketTimeoutException -> SOCKS_REP_HOST_UNREACHABLE
        else -> SOCKS_REP_GENERAL_FAILURE
    }

    // ==================== HTTP / HTTPS CONNECT ====================

    private fun handleHttp(firstByte: Int, client: Socket, input: InputStream, output: OutputStream) {
        val headerText = readHttpHeaderBlock(firstByte, input) ?: return
        val lines = headerText.split("\r\n").filter { it.isNotEmpty() }
        if (lines.isEmpty()) return

        val requestLineParts = lines[0].split(" ", limit = 3)
        if (requestLineParts.size < 3) {
            writeHttpError(output, "400 Bad Request")
            return
        }
        val method = requestLineParts[0]
        val rawTarget = requestLineParts[1]
        val httpVersion = requestLineParts[2]

        val headers = ArrayList<Pair<String, String>>(lines.size)
        for (i in 1 until lines.size) {
            val idx = lines[i].indexOf(':')
            if (idx > 0) {
                val name = lines[i].substring(0, idx).trim()
                val value = lines[i].substring(idx + 1).trim()
                headers.add(name to value)
            }
        }

        if (config.authEnabled && !verifyHttpBasicAuth(headers)) {
            val resp = (
                "HTTP/1.1 407 Proxy Authentication Required\r\n" +
                    "Proxy-Authenticate: Basic realm=\"LanTunnel\"\r\n" +
                    "Connection: close\r\n" +
                    "Content-Length: 0\r\n\r\n"
                ).toByteArray(StandardCharsets.ISO_8859_1)
            output.write(resp)
            output.flush()
            appendLog("HTTP", rawTarget, "AUTH_ERR", "407 Auth Required")
            return
        }

        if (method.equals("CONNECT", ignoreCase = true)) {
            val (host, port) = parseHostPort(rawTarget, 443) ?: run {
                writeHttpError(output, "400 Bad Request")
                return
            }
            val upstream = try {
                connectUpstream(host, port)
            } catch (e: Exception) {
                writeHttpError(output, "502 Bad Gateway")
                appendLog("HTTP CONNECT", "$host:$port", "ERR", e.message ?: e.javaClass.simpleName)
                return
            }

            output.write("HTTP/1.1 200 Connection Established\r\n\r\n".toByteArray(StandardCharsets.ISO_8859_1))
            output.flush()
            client.soTimeout = 0
            appendLog("HTTP CONNECT", "$host:$port", "OK")
            relay(client, upstream)
        } else {
            val parsed = parsePlainHttpTarget(rawTarget, headers) ?: run {
                writeHttpError(output, "400 Bad Request")
                return
            }
            val upstream = try {
                connectUpstream(parsed.host, parsed.port)
            } catch (e: Exception) {
                writeHttpError(output, "502 Bad Gateway")
                appendLog("HTTP", "${parsed.host}:${parsed.port}", "ERR", e.message ?: e.javaClass.simpleName)
                return
            }

            val rebuilt = buildString {
                append(method).append(' ').append(parsed.path).append(' ').append(httpVersion).append("\r\n")
                var hasHost = false
                for ((name, value) in headers) {
                    if (name.equals("Proxy-Authorization", ignoreCase = true) ||
                        name.equals("Proxy-Connection", ignoreCase = true) ||
                        name.equals("Connection", ignoreCase = true)
                    ) {
                        continue
                    }
                    if (name.equals("Host", ignoreCase = true)) {
                        hasHost = true
                    }
                    append(name).append(": ").append(value).append("\r\n")
                }
                if (!hasHost) {
                    append("Host: ").append(parsed.hostHeader).append("\r\n")
                }
                append("Connection: close\r\n\r\n")
            }

            val upstreamOut = upstream.getOutputStream()
            upstreamOut.write(rebuilt.toByteArray(StandardCharsets.ISO_8859_1))
            upstreamOut.flush()

            client.soTimeout = 0
            appendLog("HTTP", "${parsed.host}:${parsed.port}", "OK")
            relay(client, upstream)
        }
    }

    private fun readHttpHeaderBlock(firstByte: Int, input: InputStream): String? {
        val buf = ByteArrayOutputStream(512)
        buf.write(firstByte)
        var prev3 = 0
        var prev2 = 0
        var prev1 = firstByte

        while (buf.size() < MAX_HTTP_HEADER_BYTES) {
            val b = input.read()
            if (b == -1) return null
            buf.write(b)
            if (prev3 == '\r'.code && prev2 == '\n'.code && prev1 == '\r'.code && b == '\n'.code) {
                return buf.toString(StandardCharsets.ISO_8859_1.name())
            }
            if (prev1 == '\n'.code && b == '\n'.code) {
                // Support LF-only line endings gracefully
                return buf.toString(StandardCharsets.ISO_8859_1.name()).replace("\n", "\r\n")
            }
            prev3 = prev2
            prev2 = prev1
            prev1 = b
        }
        return null
    }

    private fun verifyHttpBasicAuth(headers: List<Pair<String, String>>): Boolean {
        val authHeader = headers.firstOrNull { it.first.equals("Proxy-Authorization", ignoreCase = true) }?.second
            ?: return false
        if (!authHeader.startsWith("Basic ", ignoreCase = true)) return false
        val encoded = authHeader.substring(6).trim()
        val decoded = try {
            String(Base64.getDecoder().decode(encoded), StandardCharsets.UTF_8)
        } catch (_: IllegalArgumentException) {
            return false
        }
        val sep = decoded.indexOf(':')
        if (sep < 0) return false
        val user = decoded.substring(0, sep)
        val pass = decoded.substring(sep + 1)
        return user == config.username && pass == config.password
    }

    private fun writeHttpError(output: OutputStream, status: String) {
        try {
            val msg = "HTTP/1.1 $status\r\nConnection: close\r\nContent-Length: 0\r\n\r\n"
            output.write(msg.toByteArray(StandardCharsets.ISO_8859_1))
            output.flush()
        } catch (_: IOException) {
        }
    }

    // ==================== Upstream & Relay ====================

    private fun connectUpstream(host: String, port: Int): Socket {
        val socket = Socket()
        activeSockets.add(socket)
        try {
            socket.connect(InetSocketAddress(host, port), CONNECT_TIMEOUT_MS)
            socket.tcpNoDelay = true
            return socket
        } catch (e: Exception) {
            activeSockets.remove(socket)
            closeQuietly(socket)
            throw e
        }
    }

    private fun relay(client: Socket, upstream: Socket) {
        activeConnections.incrementAndGet()
        totalConnections.incrementAndGet()
        emitStats()

        val clientIn = client.getInputStream()
        val clientOut = client.getOutputStream()
        val upstreamIn = upstream.getInputStream()
        val upstreamOut = upstream.getOutputStream()

        val downFuture = executor.submit {
            copyStream(upstreamIn, clientOut, rxBytes) {
                shutdownOutputQuietly(client)
            }
        }

        try {
            copyStream(clientIn, upstreamOut, txBytes) {
                shutdownOutputQuietly(upstream)
            }
            try {
                downFuture.get()
            } catch (_: Exception) {
            }
        } finally {
            activeSockets.remove(upstream)
            closeQuietly(upstream)
            activeConnections.decrementAndGet()
            emitStats()
        }
    }

    private fun copyStream(
        input: InputStream,
        output: OutputStream,
        counter: AtomicLong,
        onEof: () -> Unit,
    ) {
        val buffer = ByteArray(RELAY_BUFFER_SIZE)
        try {
            while (running.get()) {
                val read = input.read(buffer)
                if (read == -1) {
                    onEof()
                    break
                }
                output.write(buffer, 0, read)
                counter.addAndGet(read.toLong())
            }
        } catch (_: IOException) {
            // Connection closed or reset
        }
    }

    private fun appendLog(protocol: String, target: String, status: String, detail: String = "") {
        val entry = ProxyLogEntry(
            id = logSeq.incrementAndGet(),
            timestampMs = System.currentTimeMillis(),
            protocol = protocol,
            target = target,
            status = status,
            detail = detail,
        )
        synchronized(recentLogs) {
            if (recentLogs.size >= MAX_LOG_ENTRIES) {
                recentLogs.removeFirst()
            }
            recentLogs.addLast(entry)
        }
        emitStats()
    }

    private fun emitStats() {
        val logsCopy = synchronized(recentLogs) {
            recentLogs.toList().asReversed()
        }
        onStatsChanged(
            ProxyStatsSnapshot(
                running = running.get(),
                port = boundPort,
                authEnabled = config.authEnabled,
                activeConnections = activeConnections.get(),
                totalConnections = totalConnections.get(),
                txBytes = txBytes.get(),
                rxBytes = rxBytes.get(),
                lastError = lastError,
                recentLogs = logsCopy,
            )
        )
    }

    companion object {
        private const val SOCKS_VERSION_5 = 0x05
        private const val SOCKS_AUTH_NONE = 0x00
        private const val SOCKS_AUTH_USERPASS = 0x02
        private const val SOCKS_AUTH_NO_ACCEPTABLE = 0xFF
        private const val SOCKS_CMD_CONNECT = 0x01
        private const val SOCKS_ATYP_IPV4 = 0x01
        private const val SOCKS_ATYP_DOMAIN = 0x03
        private const val SOCKS_ATYP_IPV6 = 0x04

        private const val SOCKS_REP_SUCCEEDED = 0x00
        private const val SOCKS_REP_GENERAL_FAILURE = 0x01
        private const val SOCKS_REP_HOST_UNREACHABLE = 0x04
        private const val SOCKS_REP_CONN_REFUSED = 0x05
        private const val SOCKS_REP_CMD_NOT_SUPPORTED = 0x07
        private const val SOCKS_REP_ADDR_NOT_SUPPORTED = 0x08

        private const val HANDSHAKE_TIMEOUT_MS = 15_000
        private const val CONNECT_TIMEOUT_MS = 15_000
        private const val MAX_HTTP_HEADER_BYTES = 32 * 1024
        private const val RELAY_BUFFER_SIZE = 64 * 1024
        private const val MAX_LOG_ENTRIES = 60

        internal data class ParsedHttpTarget(
            val host: String,
            val port: Int,
            val path: String,
            val hostHeader: String,
        )

        internal fun parseHostPort(authority: String, defaultPort: Int): Pair<String, Int>? {
            val trimmed = authority.trim()
            if (trimmed.isEmpty()) return null
            if (trimmed.startsWith("[")) {
                val closeIdx = trimmed.indexOf(']')
                if (closeIdx <= 1) return null
                val host = trimmed.substring(1, closeIdx)
                val rest = trimmed.substring(closeIdx + 1)
                val port = if (rest.startsWith(":")) {
                    rest.substring(1).toIntOrNull() ?: return null
                } else {
                    defaultPort
                }
                return if (port in 1..65535) host to port else null
            }
            val colonIdx = trimmed.lastIndexOf(':')
            if (colonIdx > 0) {
                val host = trimmed.substring(0, colonIdx)
                val port = trimmed.substring(colonIdx + 1).toIntOrNull() ?: return null
                return if (port in 1..65535) host to port else null
            }
            return trimmed to defaultPort
        }

        internal fun parsePlainHttpTarget(
            rawTarget: String,
            headers: List<Pair<String, String>>,
        ): ParsedHttpTarget? {
            if (rawTarget.startsWith("http://", ignoreCase = true)) {
                val withoutScheme = rawTarget.substring(7)
                val slashIdx = withoutScheme.indexOf('/')
                val authority = if (slashIdx >= 0) withoutScheme.substring(0, slashIdx) else withoutScheme
                val path = if (slashIdx >= 0) withoutScheme.substring(slashIdx) else "/"
                val (host, port) = parseHostPort(authority, 80) ?: return null
                return ParsedHttpTarget(host, port, path, authority)
            }
            val hostHeader = headers.firstOrNull { it.first.equals("Host", ignoreCase = true) }?.second
                ?: return null
            val (host, port) = parseHostPort(hostHeader, 80) ?: return null
            val path = if (rawTarget.startsWith("/")) rawTarget else "/$rawTarget"
            return ParsedHttpTarget(host, port, path, hostHeader)
        }

        private fun readUnsignedByte(input: InputStream): Int {
            val b = input.read()
            if (b == -1) throw EOFException("Unexpected EOF")
            return b
        }

        private fun readExact(input: InputStream, len: Int): ByteArray {
            val data = ByteArray(len)
            var offset = 0
            while (offset < len) {
                val n = input.read(data, offset, len - offset)
                if (n == -1) throw EOFException("Unexpected EOF")
                offset += n
            }
            return data
        }

        private fun shutdownOutputQuietly(socket: Socket) {
            try {
                if (!socket.isClosed && !socket.isOutputShutdown) {
                    socket.shutdownOutput()
                }
            } catch (_: IOException) {
            }
        }

        private fun closeQuietly(closeable: AutoCloseable?) {
            try {
                closeable?.close()
            } catch (_: Exception) {
            }
        }
    }
}
