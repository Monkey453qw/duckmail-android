package com.monkey453qw.duckmail

import android.content.Context
import android.net.ConnectivityManager
import java.io.IOException
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.util.Locale

/** One HTTP proxy endpoint, for example NetShare at 192.168.49.1:8282. */
data class NetProxy(val host: String, val port: Int) {
    val label: String get() = "$host:$port"
}

/**
 * Finds the HTTP proxy the phone should use: the optional manual setting first, then the
 * proxy configured on the active Wi-Fi / hotspot network (NetShare and similar tethering
 * apps set one in Android Wi-Fi settings).
 */
object NetProxyConfig {
    @Volatile private var appContext: Context? = null

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    /** Accepts "host:port", "http://host:port" and "[ipv6]:port". Returns null when invalid. */
    fun parse(raw: String?): NetProxy? {
        var s = raw?.trim().orEmpty()
        if (s.isEmpty()) return null
        if (s.startsWith("http://", ignoreCase = true)) s = s.substring(7)
        if (s.startsWith("https://", ignoreCase = true)) s = s.substring(8)
        s = s.trimEnd('/')
        val idx = s.lastIndexOf(':')
        if (idx <= 0 || idx == s.length - 1) return null
        val host = s.substring(0, idx).trim().removeSurrounding("[", "]")
        val port = s.substring(idx + 1).trim().toIntOrNull() ?: return null
        if (host.isEmpty()) return null
        if (host.any { it.isWhitespace() || it == '/' || it == '@' || it == '\\' }) return null
        if (port !in 1..65535) return null
        return NetProxy(host, port)
    }

    /** Proxy set on the active Wi-Fi / hotspot network in Android settings, if any. */
    fun system(): NetProxy? {
        val ctx = appContext ?: return null
        return runCatching {
            val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return null
            val net = cm.activeNetwork ?: return null
            val info = cm.getLinkProperties(net)?.httpProxy ?: return null
            val host = info.host
            if (!host.isNullOrBlank() && info.port in 1..65535) NetProxy(host.trim(), info.port) else null
        }.getOrNull()
    }

    /** Manual proxy saved in the app settings, if any. */
    fun manual(): NetProxy? {
        val ctx = appContext ?: return null
        return parse(Prefs(ctx).httpProxy)
    }

    /** Manual setting wins, then the Android network proxy. */
    fun active(): NetProxy? = manual() ?: system()

    /** Same as [active], but allows an unsaved value being typed in the setup screen. */
    fun resolve(manualRaw: String?): NetProxy? = parse(manualRaw) ?: manual() ?: system()

    /** Opens a Java HttpURLConnection, routed through [proxy] when one is set. */
    fun connect(url: java.net.URL, proxy: NetProxy?): HttpURLConnection {
        val opened = if (proxy == null) {
            url.openConnection()
        } else {
            val p = Proxy(Proxy.Type.HTTP, InetSocketAddress(proxy.host, proxy.port))
            url.openConnection(p)
        }
        return opened as HttpURLConnection
    }

    /** Builds the HTTP CONNECT request that opens a raw TCP tunnel through [proxy]. */
    fun connectRequest(targetHost: String, targetPort: Int): String =
        "CONNECT $targetHost:$targetPort HTTP/1.1\r\n" +
            "Host: $targetHost:$targetPort\r\n" +
            "Proxy-Connection: keep-alive\r\n\r\n"

    /** True only when the proxy answered the CONNECT request with a 2xx status. */
    fun isConnectAccepted(statusLine: String): Boolean {
        val parts = statusLine.trim().split(Regex("\\s+"))
        if (parts.size < 2) return false
        if (!parts[0].uppercase(Locale.ROOT).startsWith("HTTP/")) return false
        val code = parts[1].toIntOrNull() ?: return false
        return code in 200..299
    }
}

/**
 * Opens a tunnel through an HTTP proxy with CONNECT. Works for any TCP protocol, including
 * IMAP on port 993, so DuckMail can sync over a phone hotspot with an HTTP proxy such as
 * NetShare (192.168.49.1:8282).
 */
internal object HttpTunnel {
    private const val MAX_HEADER_BYTES = 16 * 1024

    /**
     * Sends CONNECT to [targetHost]:[targetPort] on an already-connected socket and reads the
     * proxy reply. Throws IOException when the proxy refuses or sends no valid HTTP reply.
     */
    @Throws(IOException::class)
    fun handshake(socket: Socket, targetHost: String, targetPort: Int) {
        val out = socket.getOutputStream()
        out.write(NetProxyConfig.connectRequest(targetHost, targetPort).toByteArray(Charsets.ISO_8859_1))
        out.flush()
        val input = socket.getInputStream()
        var statusLine: String? = null
        var total = 0
        while (true) {
            val line = readLine(input) ?: break
            total += line.length + 2
            if (total > MAX_HEADER_BYTES) throw IOException("Proxy reply too long")
            if (statusLine == null) statusLine = line
            if (line.isEmpty()) break
        }
        val status = statusLine ?: throw IOException("Proxy closed the connection")
        if (!NetProxyConfig.isConnectAccepted(status)) {
            throw IOException("Proxy refused the tunnel: $status")
        }
    }

    private fun readLine(input: java.io.InputStream): String? {
        val buf = StringBuilder()
        while (true) {
            val b = input.read()
            if (b < 0) return if (buf.isEmpty()) null else buf.toString()
            if (b == '\n'.code) return buf.toString()
            if (b != '\r'.code) buf.append(b.toChar())
            if (buf.length > MAX_HEADER_BYTES) throw IOException("Proxy reply too long")
        }
    }
}
