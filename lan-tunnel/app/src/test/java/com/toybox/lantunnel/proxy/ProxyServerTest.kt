package com.toybox.lantunnel.proxy

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.util.Base64
import java.util.concurrent.Executors

class ProxyServerTest {

    @Test
    fun socks5NoAuthRelayWorksForIpv4AndDomain() {
        val echoServer = startEchoServer()
        val proxy = ProxyServer(ProxyConfig(port = 0))
        proxy.start()
        try {
            // Test IPv4 ATYP=0x01
            Socket("127.0.0.1", proxy.boundPort).use { s ->
                val out = s.getOutputStream()
                val inp = s.getInputStream()

                out.write(byteArrayOf(0x05, 0x01, 0x00))
                out.flush()
                val authReply = readExact(inp, 2)
                assertArrayEquals(byteArrayOf(0x05, 0x00), authReply)

                val pHi = ((echoServer.localPort ushr 8) and 0xFF).toByte()
                val pLo = (echoServer.localPort and 0xFF).toByte()
                out.write(byteArrayOf(0x05, 0x01, 0x00, 0x01, 127, 0, 0, 1, pHi, pLo))
                out.flush()
                val connReply = readExact(inp, 10)
                assertEquals(0x05.toByte(), connReply[0])
                assertEquals(0x00.toByte(), connReply[1])

                val payload = "hello-socks5-ipv4".toByteArray(StandardCharsets.UTF_8)
                out.write(payload)
                out.flush()
                s.shutdownOutput()

                val echoed = inp.readBytes()
                assertArrayEquals(payload, echoed)
            }

            // Test Domain ATYP=0x03
            Socket("127.0.0.1", proxy.boundPort).use { s ->
                val out = s.getOutputStream()
                val inp = s.getInputStream()

                out.write(byteArrayOf(0x05, 0x01, 0x00))
                out.flush()
                assertArrayEquals(byteArrayOf(0x05, 0x00), readExact(inp, 2))

                val domain = "localhost".toByteArray(StandardCharsets.UTF_8)
                val req = ByteArrayOutputStream().apply {
                    write(byteArrayOf(0x05, 0x01, 0x00, 0x03, domain.size.toByte()))
                    write(domain)
                    write((echoServer.localPort ushr 8) and 0xFF)
                    write(echoServer.localPort and 0xFF)
                }.toByteArray()
                out.write(req)
                out.flush()

                val replyHeader = readExact(inp, 4)
                assertEquals(0x00.toByte(), replyHeader[1])
                val addrLen = when (replyHeader[3].toInt()) {
                    0x01 -> 4
                    0x04 -> 16
                    else -> error("Unexpected ATYP ${replyHeader[3]}")
                }
                readExact(inp, addrLen + 2)

                val payload = "hello-socks5-domain".toByteArray(StandardCharsets.UTF_8)
                out.write(payload)
                out.flush()
                s.shutdownOutput()

                assertArrayEquals(payload, inp.readBytes())
            }
        } finally {
            proxy.stop()
            echoServer.close()
        }
    }

    @Test
    fun socks5AuthRejectsWrongPasswordAndAcceptsRightPassword() {
        val echoServer = startEchoServer()
        val proxy = ProxyServer(
            ProxyConfig(
                port = 0,
                authEnabled = true,
                username = "alice",
                password = "secret",
            )
        )
        proxy.start()
        try {
            // Wrong password
            Socket("127.0.0.1", proxy.boundPort).use { s ->
                val out = s.getOutputStream()
                val inp = s.getInputStream()
                out.write(byteArrayOf(0x05, 0x02, 0x00, 0x02))
                out.flush()
                assertArrayEquals(byteArrayOf(0x05, 0x02), readExact(inp, 2))

                out.write(byteArrayOf(0x01, 5) + "alice".toByteArray() + byteArrayOf(5) + "wrong".toByteArray())
                out.flush()
                assertArrayEquals(byteArrayOf(0x01, 0x01), readExact(inp, 2))
            }

            // Correct password
            Socket("127.0.0.1", proxy.boundPort).use { s ->
                val out = s.getOutputStream()
                val inp = s.getInputStream()
                out.write(byteArrayOf(0x05, 0x01, 0x02))
                out.flush()
                assertArrayEquals(byteArrayOf(0x05, 0x02), readExact(inp, 2))

                out.write(byteArrayOf(0x01, 5) + "alice".toByteArray() + byteArrayOf(6) + "secret".toByteArray())
                out.flush()
                assertArrayEquals(byteArrayOf(0x01, 0x00), readExact(inp, 2))

                val pHi = ((echoServer.localPort ushr 8) and 0xFF).toByte()
                val pLo = (echoServer.localPort and 0xFF).toByte()
                out.write(byteArrayOf(0x05, 0x01, 0x00, 0x01, 127, 0, 0, 1, pHi, pLo))
                out.flush()
                val reply = readExact(inp, 10)
                assertEquals(0x00.toByte(), reply[1])

                val payload = "authed-ok".toByteArray()
                out.write(payload)
                out.flush()
                s.shutdownOutput()
                assertArrayEquals(payload, inp.readBytes())
            }
        } finally {
            proxy.stop()
            echoServer.close()
        }
    }

    @Test
    fun httpConnectAndBasicAuthWork() {
        val echoServer = startEchoServer()
        val proxy = ProxyServer(
            ProxyConfig(
                port = 0,
                authEnabled = true,
                username = "u1",
                password = "p1",
            )
        )
        proxy.start()
        try {
            // Missing auth -> 407
            Socket("127.0.0.1", proxy.boundPort).use { s ->
                val out = s.getOutputStream()
                out.write("CONNECT 127.0.0.1:${echoServer.localPort} HTTP/1.1\r\nHost: 127.0.0.1:${echoServer.localPort}\r\n\r\n".toByteArray())
                out.flush()
                val resp = String(s.getInputStream().readBytes(), StandardCharsets.ISO_8859_1)
                assertTrue(resp.startsWith("HTTP/1.1 407"))
            }

            // With Basic auth -> 200 + tunnel
            Socket("127.0.0.1", proxy.boundPort).use { s ->
                val token = Base64.getEncoder().encodeToString("u1:p1".toByteArray())
                val out = s.getOutputStream()
                val inp = s.getInputStream()
                out.write(
                    (
                        "CONNECT 127.0.0.1:${echoServer.localPort} HTTP/1.1\r\n" +
                            "Host: 127.0.0.1:${echoServer.localPort}\r\n" +
                            "Proxy-Authorization: Basic $token\r\n\r\n"
                        ).toByteArray()
                )
                out.flush()

                val statusBlock = readUntilDoubleCrlf(inp)
                assertTrue(statusBlock.startsWith("HTTP/1.1 200"))

                val payload = "https-tunnel-bytes".toByteArray()
                out.write(payload)
                out.flush()
                s.shutdownOutput()
                assertArrayEquals(payload, inp.readBytes())
            }
        } finally {
            proxy.stop()
            echoServer.close()
        }
    }

    @Test
    fun plainHttpProxyStripsProxyHeadersAndForwards() {
        val capturedRequest = StringBuilder()
        val httpServer = ServerSocket(0, 10, InetAddress.getByName("127.0.0.1"))
        val exec = Executors.newSingleThreadExecutor()
        exec.submit {
            try {
                httpServer.accept().use { s ->
                    val raw = readUntilDoubleCrlf(s.getInputStream())
                    capturedRequest.append(raw)
                    s.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Length: 2\r\n\r\nOK".toByteArray())
                    s.getOutputStream().flush()
                }
            } catch (_: Exception) {
            }
        }

        val proxy = ProxyServer(ProxyConfig(port = 0))
        proxy.start()
        try {
            Socket("127.0.0.1", proxy.boundPort).use { s ->
                val out = s.getOutputStream()
                out.write(
                    (
                        "GET http://127.0.0.1:${httpServer.localPort}/ping?a=1 HTTP/1.1\r\n" +
                            "Host: 127.0.0.1:${httpServer.localPort}\r\n" +
                            "Proxy-Connection: keep-alive\r\n" +
                            "X-Test: yes\r\n\r\n"
                        ).toByteArray()
                )
                out.flush()
                val resp = String(s.getInputStream().readBytes(), StandardCharsets.ISO_8859_1)
                assertTrue(resp.contains("200 OK"))
                assertTrue(resp.endsWith("OK"))
            }

            val forwarded = capturedRequest.toString()
            assertTrue(forwarded.startsWith("GET /ping?a=1 HTTP/1.1\r\n"))
            assertTrue(forwarded.contains("X-Test: yes"))
            assertFalse(forwarded.contains("Proxy-Connection", ignoreCase = true))
        } finally {
            proxy.stop()
            httpServer.close()
            exec.shutdownNow()
        }
    }

    private fun startEchoServer(): ServerSocket {
        val server = ServerSocket()
        server.reuseAddress = true
        server.bind(InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0))
        val pool = Executors.newCachedThreadPool()
        Thread {
            while (!server.isClosed) {
                try {
                    val client = server.accept()
                    pool.execute {
                        client.use {
                            val data = it.getInputStream().readBytes()
                            it.getOutputStream().write(data)
                            it.getOutputStream().flush()
                        }
                    }
                } catch (_: Exception) {
                    break
                }
            }
            pool.shutdownNow()
        }.apply {
            isDaemon = true
            start()
        }
        return server
    }

    private fun readExact(inp: java.io.InputStream, len: Int): ByteArray {
        val buf = ByteArray(len)
        var off = 0
        while (off < len) {
            val n = inp.read(buf, off, len - off)
            if (n < 0) error("Unexpected EOF")
            off += n
        }
        return buf
    }

    private fun readUntilDoubleCrlf(inp: java.io.InputStream): String {
        val baos = ByteArrayOutputStream()
        var p3 = 0
        var p2 = 0
        var p1 = 0
        while (true) {
            val b = inp.read()
            if (b < 0) break
            baos.write(b)
            if (p3 == '\r'.code && p2 == '\n'.code && p1 == '\r'.code && b == '\n'.code) break
            p3 = p2
            p2 = p1
            p1 = b
        }
        return baos.toString(StandardCharsets.ISO_8859_1.name())
    }
}
