package com.monkey453qw.duckmail

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URL
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class NetProxyTest {

    @Test
    fun parsesProxyValues() {
        assertEquals(NetProxy("192.168.49.1", 8282), NetProxyConfig.parse("192.168.49.1:8282"))
        assertEquals(NetProxy("192.168.49.1", 8282), NetProxyConfig.parse("  http://192.168.49.1:8282/  "))
        assertEquals(NetProxy("proxy.local", 8080), NetProxyConfig.parse("proxy.local:8080"))
        assertEquals(NetProxy("::1", 3128), NetProxyConfig.parse("[::1]:3128"))
        assertNull(NetProxyConfig.parse(""))
        assertNull(NetProxyConfig.parse(null))
        assertNull(NetProxyConfig.parse("192.168.49.1"))
        assertNull(NetProxyConfig.parse("192.168.49.1:99999"))
        assertNull(NetProxyConfig.parse("192.168.49.1:0"))
        assertNull(NetProxyConfig.parse("bad host:8282"))
        assertNull(NetProxyConfig.parse("http://192.168.49.1:abc"))
    }

    @Test
    fun buildsConnectRequest() {
        assertEquals(
            "CONNECT imap.gmail.com:993 HTTP/1.1\r\n" +
                "Host: imap.gmail.com:993\r\n" +
                "Proxy-Connection: keep-alive\r\n\r\n",
            NetProxyConfig.connectRequest("imap.gmail.com", 993),
        )
    }

    @Test
    fun acceptsOnly2xxConnectReplies() {
        assertTrue(NetProxyConfig.isConnectAccepted("HTTP/1.1 200 Connection established"))
        assertTrue(NetProxyConfig.isConnectAccepted("HTTP/1.0 200 OK"))
        assertFalse(NetProxyConfig.isConnectAccepted("HTTP/1.1 407 Proxy Authentication Required"))
        assertFalse(NetProxyConfig.isConnectAccepted("HTTP/1.1 403 Forbidden"))
        assertFalse(NetProxyConfig.isConnectAccepted("IMAP4rev1 ready"))
        assertFalse(NetProxyConfig.isConnectAccepted(""))
    }

    @Test
    fun tunnelsThroughAConnectProxy() {
        val server = ServerSocket(0, 1, java.net.InetAddress.getByName("127.0.0.1"))
        val request = StringBuilder()
        val ready = CountDownLatch(1)
        val thread = Thread {
            server.accept().use { client ->
                val input = client.getInputStream()
                val out = client.getOutputStream()
                // Read CONNECT headers until blank line.
                while (true) {
                    val b = input.read()
                    if (b < 0) break
                    request.append(b.toChar())
                    if (request.endsWith("\r\n\r\n")) break
                }
                out.write("HTTP/1.1 200 Connection established\r\nProxy-Agent: test\r\n\r\n".toByteArray())
                out.flush()
                ready.countDown()
                // Echo 4 bytes back through the tunnel.
                val buf = ByteArray(4)
                var got = 0
                while (got < 4) {
                    val n = input.read(buf, got, 4 - got)
                    if (n < 0) break
                    got += n
                }
                out.write(buf, 0, got)
                out.flush()
            }
        }.apply { isDaemon = true; start() }

        Socket().use { socket ->
            socket.connect(InetSocketAddress("127.0.0.1", server.localPort), 5_000)
            socket.soTimeout = 5_000
            HttpTunnel.handshake(socket, "imap.gmail.com", 993)
            assertTrue(ready.await(5, TimeUnit.SECONDS))
            socket.getOutputStream().write("PING".toByteArray())
            socket.getOutputStream().flush()
            val reply = ByteArray(4)
            var got = 0
            while (got < 4) {
                val n = socket.getInputStream().read(reply, got, 4 - got)
                if (n < 0) break
                got += n
            }
            assertEquals("PING", String(reply))
        }
        thread.join(5_000)
        server.close()
        assertEquals(
            "CONNECT imap.gmail.com:993 HTTP/1.1\r\nHost: imap.gmail.com:993\r\nProxy-Connection: keep-alive\r\n\r\n",
            request.toString(),
        )
    }

    @Test
    fun rejectsRefusedConnectTunnel() {
        val server = ServerSocket(0, 1, java.net.InetAddress.getByName("127.0.0.1"))
        val thread = Thread {
            server.accept().use { client ->
                val input = client.getInputStream()
                val out = client.getOutputStream()
                var seen = ""
                while (!seen.endsWith("\r\n\r\n")) {
                    val b = input.read()
                    if (b < 0) break
                    seen += b.toChar()
                }
                out.write("HTTP/1.1 407 Proxy Authentication Required\r\n\r\n".toByteArray())
                out.flush()
            }
        }.apply { isDaemon = true; start() }

        Socket().use { socket ->
            socket.connect(InetSocketAddress("127.0.0.1", server.localPort), 5_000)
            socket.soTimeout = 5_000
            val err = runCatching { HttpTunnel.handshake(socket, "imap.gmail.com", 993) }.exceptionOrNull()
            assertTrue(err is IOException)
            assertTrue(err!!.message.orEmpty().contains("407"))
        }
        thread.join(5_000)
        server.close()
    }

    @Test
    fun routesHttpUrlConnectionThroughProxy() {
        val server = ServerSocket(0, 1, java.net.InetAddress.getByName("127.0.0.1"))
        val seen = StringBuilder()
        val thread = Thread {
            server.accept().use { client ->
                val input = client.getInputStream()
                val buf = ByteArray(4096)
                val n = input.read(buf)
                if (n > 0) seen.append(String(buf, 0, n))
                val body = "proxied"
                client.getOutputStream().write(
                    ("HTTP/1.1 200 OK\r\nContent-Length: ${body.length}\r\nConnection: close\r\n\r\n$body")
                        .toByteArray(),
                )
                client.getOutputStream().flush()
            }
        }.apply { isDaemon = true; start() }

        val conn: HttpURLConnection =
            NetProxyConfig.connect(URL("http://example.test/check"), NetProxy("127.0.0.1", server.localPort))
        conn.connectTimeout = 5_000
        conn.readTimeout = 5_000
        val text = conn.inputStream.bufferedReader().use { it.readText() }
        conn.disconnect()
        thread.join(5_000)
        server.close()
        assertEquals("proxied", text)
        assertTrue(seen.toString().startsWith("GET http://example.test/check"))
    }
}
