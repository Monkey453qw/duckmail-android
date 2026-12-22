package com.monkey453qw.duckmail

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.net.ssl.SSLException
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

data class ImapConfig(
    val host: String,
    val port: Int,
    val security: String,
    val username: String,
    val password: String,
    val proxy: NetProxy? = null,
)

data class FolderInfo(
    val uidValidity: Long,
    val uidNext: Long,
    val exists: Int,
)

class ImapException(
    message: String,
    val kind: Kind,
    val serverText: String = "",
) : IOException(message) {
    enum class Kind { AUTH, NETWORK, TLS, PROTOCOL, SERVER }
}

object ImapProtocol {
    private const val MARK = "\u0001"
    private val uidLineRegex = Regex("\\bUID (\\d+)\\b")
    private val literalMarkerRegex = Regex("\u0001(\\d+)\u0001")

    fun quote(value: String): String {
        if (value.any { it == '\r' || it == '\n' || it == '\u0000' }) {
            throw ImapException("Invalid IMAP field", ImapException.Kind.PROTOCOL)
        }
        return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
    }

    fun dateForSearch(date: LocalDate): String =
        date.format(DateTimeFormatter.ofPattern("dd-MMM-yyyy", Locale.US))

    fun parseSearchUids(lines: List<String>): List<Long> {
        val out = ArrayList<Long>()
        for (line in lines) {
            val trimmed = line.trim()
            if (!trimmed.startsWith("* SEARCH", ignoreCase = true)) continue
            trimmed.substring(8).trim().split(Regex("\\s+")).forEach { tok ->
                tok.toLongOrNull()?.let { out.add(it) }
            }
        }
        return out.distinct()
    }

    fun parseFolderInfo(lines: List<String>): FolderInfo {
        val joined = lines.joinToString("\n")
        val validity = Regex("\\[UIDVALIDITY (\\d+)\\]").find(joined)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        val next = Regex("\\[UIDNEXT (\\d+)\\]").find(joined)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        val exists = Regex("\\* (\\d+) EXISTS").find(joined)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        return FolderInfo(validity, next, exists)
    }

    fun parseFetchLiterals(lines: List<String>, literals: List<ByteArray>): Map<Long, ByteArray> {
        val out = LinkedHashMap<Long, ByteArray>()
        for (line in lines) {
            if (!line.contains(" FETCH ", ignoreCase = true)) continue
            val lm = literalMarkerRegex.find(line) ?: continue
            val idx = lm.groupValues[1].toIntOrNull() ?: continue
            if (idx !in literals.indices) continue
            val uid = uidLineRegex.find(line)?.groupValues?.get(1)?.toLongOrNull() ?: continue
            out[uid] = literals[idx]
        }
        return out
    }

    fun marker(index: Int): String = "$MARK$index$MARK"
}

/**
 * Tiny read-only IMAP client. The only mailbox command it ever sends is EXAMINE
 * (open a folder read-only). It never issues SELECT, STORE, EXPUNGE, APPEND, MOVE or
 * DELETE; bodies are fetched with BODY.PEEK so even the \Seen flag is untouched.
 * Plain sockets are upgraded with STARTTLS before LOGIN.
 */
class ImapClient(
    private val config: ImapConfig,
    private val timeoutMs: Int = 30_000,
) {
    private var socket: Socket? = null
    private var input: InputStream? = null
    private var output: OutputStream? = null
    private var tagCounter = 0
    private var loggedIn = false

    fun connectAndLogin() {
        validateConfig()
        try {
            if (config.security == "TLS") {
                openTlsSocket()
                readGreeting()
            } else {
                openPlainSocket()
                readGreeting()
                runCommand("STARTTLS").requireOk("STARTTLS")
                upgradeToTls()
            }
            login()
        } catch (e: ImapException) {
            closeSocket()
            throw e
        } catch (e: SSLException) {
            closeSocket()
            throw ImapException("TLS handshake failed: ${e.message ?: "secure connection error"}", ImapException.Kind.TLS)
        } catch (e: SocketTimeoutException) {
            closeSocket()
            throw ImapException("Connection timed out", ImapException.Kind.NETWORK)
        } catch (e: IOException) {
            closeSocket()
            throw ImapException("Network error: ${e.message ?: "connection failed"}", ImapException.Kind.NETWORK)
        } catch (e: Exception) {
            closeSocket()
            throw ImapException("Unexpected connection error", ImapException.Kind.NETWORK)
        }
    }

    fun examine(folder: String): FolderInfo {
        val res = runCommand("EXAMINE ${ImapProtocol.quote(folder)}")
        if (res.status != "OK") {
            throw ImapException("Folder \"$folder\" unavailable: ${res.taggedLine}", ImapException.Kind.SERVER, res.taggedLine)
        }
        return ImapProtocol.parseFolderInfo(res.lines + res.taggedLine)
    }

    fun searchSince(date: LocalDate): List<Long> {
        val res = runCommand("UID SEARCH SINCE ${ImapProtocol.dateForSearch(date)}")
        res.requireOk("SEARCH")
        return ImapProtocol.parseSearchUids(res.lines)
    }

    fun fetchHeaders(uids: List<Long>): Map<Long, ByteArray> {
        if (uids.isEmpty()) return emptyMap()
        val fields = "FROM TO CC SUBJECT DATE MESSAGE-ID DELIVERED-TO X-ORIGINAL-TO X-FORWARDED-TO X-DUCKDUCKGO-ORIGINAL-TO"
        val out = LinkedHashMap<Long, ByteArray>()
        for (chunk in uids.chunked(40)) {
            val set = chunk.joinToString(",")
            val res = runCommand("UID FETCH $set (UID BODY.PEEK[HEADER.FIELDS ($fields)])")
            res.requireOk("FETCH headers")
            out.putAll(ImapProtocol.parseFetchLiterals(res.lines, res.literals))
        }
        return out
    }

    fun fetchFull(uid: Long): ByteArray = fetchBody(uid, "")

    fun fetchPart(uid: Long, partId: String): ByteArray = fetchBody(uid, partId)

    private fun fetchBody(uid: Long, partId: String): ByteArray {
        if (uid <= 0) throw ImapException("Invalid UID", ImapException.Kind.PROTOCOL)
        val spec = if (partId.isEmpty()) "" else {
            if (!partId.matches(Regex("\\d+(\\.\\d+)*"))) {
                throw ImapException("Invalid MIME part", ImapException.Kind.PROTOCOL)
            }
            partId
        }
        val res = runCommand("UID FETCH $uid (UID BODY.PEEK[$spec])")
        res.requireOk("FETCH body")
        val map = ImapProtocol.parseFetchLiterals(res.lines, res.literals)
        return map[uid] ?: res.literals.firstOrNull()
            ?: throw ImapException("Message body missing from server response", ImapException.Kind.PROTOCOL)
    }

    fun logout() {
        if (!loggedIn || socket == null) {
            closeSocket()
            return
        }
        runCatching {
            val res = runCommand("LOGOUT")
            res.requireOk("LOGOUT")
        }
        loggedIn = false
        closeSocket()
    }

    fun close() {
        loggedIn = false
        closeSocket()
    }

    // ------------------------------------------------------------ plumbing

    private fun validateConfig() {
        if (config.host.isBlank() || config.host.any { it.isWhitespace() || it == '\r' || it == '\n' }) {
            throw ImapException("Enter a valid IMAP host name", ImapException.Kind.SERVER)
        }
        if (config.port !in 1..65535) {
            throw ImapException("Enter a valid port (993 for TLS or 143 for STARTTLS)", ImapException.Kind.SERVER)
        }
        if (config.security != "TLS" && config.security != "STARTTLS") {
            throw ImapException("Unsupported security mode", ImapException.Kind.SERVER)
        }
        if (config.username.isBlank() || config.password.isEmpty()) {
            throw ImapException("Username and app password are required", ImapException.Kind.AUTH)
        }
        if (config.username.any { it == '\r' || it == '\n' || it == '\u0000' } ||
            config.password.any { it == '\r' || it == '\n' || it == '\u0000' }
        ) {
            throw ImapException("Credentials contain invalid characters", ImapException.Kind.AUTH)
        }
    }

    /** Connects straight to the server, or opens an HTTP CONNECT tunnel through the proxy. */
    private fun openTransportSocket(): Socket {
        val proxy = config.proxy
        if (proxy == null) {
            val s = Socket()
            socket = s
            s.connect(InetSocketAddress(config.host, config.port), timeoutMs)
            s.soTimeout = timeoutMs
            return s
        }
        val s = Socket()
        socket = s
        try {
            s.connect(InetSocketAddress(proxy.host, proxy.port), timeoutMs)
            s.soTimeout = timeoutMs
            HttpTunnel.handshake(s, config.host, config.port)
            return s
        } catch (e: SocketTimeoutException) {
            closeSocket()
            throw ImapException("Connection timed out through HTTP proxy ${proxy.label}", ImapException.Kind.NETWORK)
        } catch (e: IOException) {
            closeSocket()
            throw ImapException(
                "Couldn't use HTTP proxy ${proxy.label}: ${e.message ?: "connection failed"}",
                ImapException.Kind.NETWORK,
            )
        }
    }

    private fun openPlainSocket() {
        val s = openTransportSocket()
        input = BufferedInputStream(s.getInputStream())
        output = BufferedOutputStream(s.getOutputStream())
    }

    private fun openTlsSocket() {
        val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
        val proxy = config.proxy
        if (proxy != null) {
            // CONNECT tunnel first, then run TLS (with hostname check) over the tunnel.
            val plain = openTransportSocket()
            val ssl = factory.createSocket(plain, config.host, config.port, true) as SSLSocket
            ssl.soTimeout = timeoutMs
            enableHostnameVerification(ssl)
            socket = ssl
            ssl.startHandshake()
            input = BufferedInputStream(ssl.getInputStream())
            output = BufferedOutputStream(ssl.getOutputStream())
            return
        }
        val s = factory.createSocket() as SSLSocket
        socket = s
        s.connect(InetSocketAddress(config.host, config.port), timeoutMs)
        s.soTimeout = timeoutMs
        enableHostnameVerification(s)
        s.startHandshake()
        input = BufferedInputStream(s.getInputStream())
        output = BufferedOutputStream(s.getOutputStream())
    }

    private fun upgradeToTls() {
        val plain = socket ?: throw ImapException("No connection", ImapException.Kind.NETWORK)
        val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
        val ssl = factory.createSocket(plain, config.host, config.port, true) as SSLSocket
        ssl.soTimeout = timeoutMs
        enableHostnameVerification(ssl)
        ssl.startHandshake()
        socket = ssl
        input = BufferedInputStream(ssl.getInputStream())
        output = BufferedOutputStream(ssl.getOutputStream())
    }

    /** Raw SSLSocket does not verify that the certificate matches config.host by default. */
    private fun enableHostnameVerification(s: SSLSocket) {
        val params = s.sslParameters
        params.endpointIdentificationAlgorithm = "HTTPS"
        s.sslParameters = params
    }

    private fun readGreeting() {
        val line = readResponseLine() ?: throw ImapException("Server closed the connection", ImapException.Kind.NETWORK)
        val upper = line.uppercase(Locale.ROOT)
        if (!upper.startsWith("* OK") && !upper.startsWith("* PREAUTH")) {
            if (upper.startsWith("* BYE")) {
                throw ImapException("Server refused connection", ImapException.Kind.SERVER, line)
            }
            throw ImapException("Unexpected IMAP greeting", ImapException.Kind.PROTOCOL, line)
        }
    }

    private fun login() {
        val res = runCommand("LOGIN ${ImapProtocol.quote(config.username)} ${ImapProtocol.quote(config.password)}")
        if (res.status != "OK") {
            throw ImapException("IMAP sign-in failed", ImapException.Kind.AUTH, res.taggedLine)
        }
        loggedIn = true
    }

    private class CommandResponse(
        val lines: List<String>,
        val literals: List<ByteArray>,
        val taggedLine: String,
        val status: String,
    ) {
        fun requireOk(what: String) {
            if (status != "OK") {
                val kind = if (status == "NO" && Regex("(?i)(auth|login|credential|password)").containsMatchIn(taggedLine)) {
                    ImapException.Kind.AUTH
                } else {
                    ImapException.Kind.SERVER
                }
                throw ImapException("IMAP $what failed", kind, taggedLine)
            }
        }
    }

    private fun runCommand(command: String): CommandResponse {
        if (command.any { it == '\r' || it == '\n' }) {
            throw ImapException("Invalid command", ImapException.Kind.PROTOCOL)
        }
        val out = output ?: throw ImapException("Not connected", ImapException.Kind.NETWORK)
        val tag = "A${++tagCounter}"
        try {
            out.write("$tag $command\r\n".toByteArray(Charsets.ISO_8859_1))
            out.flush()
        } catch (e: IOException) {
            throw ImapException("Connection lost while sending command", ImapException.Kind.NETWORK)
        }
        val lines = ArrayList<String>()
        val literals = ArrayList<ByteArray>()
        while (true) {
            val line = readLogicalLine(literals)
                ?: throw ImapException("Server closed the connection", ImapException.Kind.NETWORK)
            if (line.startsWith("+")) {
                throw ImapException("Unexpected continuation from server", ImapException.Kind.PROTOCOL, line)
            }
            if (line.startsWith("$tag ")) {
                val rest = line.substring(tag.length + 1).trim()
                val status = rest.substringBefore(' ').uppercase(Locale.ROOT)
                if (status == "BYE") {
                    throw ImapException("Server ended the session", ImapException.Kind.NETWORK, line)
                }
                return CommandResponse(lines, literals, line, status)
            }
            if (line.startsWith("* BYE", ignoreCase = true)) {
                throw ImapException("Server ended the session", ImapException.Kind.NETWORK, line)
            }
            lines.add(line)
        }
    }

    /** Reads one logical response line, pulling `{N}` literals into [literals]. */
    private fun readLogicalLine(literals: MutableList<ByteArray>): String? {
        var current = readResponseLine() ?: return null
        while (true) {
            val m = literalSuffix.find(current) ?: break
            val size = m.groupValues[1].toIntOrNull()
                ?: throw ImapException("Malformed literal size", ImapException.Kind.PROTOCOL)
            if (size < 0 || size > 25 * 1024 * 1024) {
                throw ImapException("Mailbox message too large to fetch", ImapException.Kind.SERVER)
            }
            val bytes = readExactly(size)
            val idx = literals.size
            literals.add(bytes)
            current = current.substring(0, m.range.first) + ImapProtocol.marker(idx)
            val rest = readResponseLine() ?: ""
            current += rest
        }
        return current
    }

    private fun readResponseLine(): String? {
        val inp = input ?: throw ImapException("Not connected", ImapException.Kind.NETWORK)
        val buf = java.io.ByteArrayOutputStream(96)
        while (true) {
            val b = try {
                inp.read()
            } catch (e: SocketTimeoutException) {
                throw ImapException("Connection timed out", ImapException.Kind.NETWORK)
            } catch (e: IOException) {
                throw ImapException("Connection lost", ImapException.Kind.NETWORK)
            }
            if (b < 0) {
                return if (buf.size() == 0) null else String(buf.toByteArray(), Charsets.ISO_8859_1)
            }
            if (b == '\n'.code) break
            if (b != '\r'.code) buf.write(b)
            if (buf.size() > 1024 * 1024) throw ImapException("Server response line too long", ImapException.Kind.PROTOCOL)
        }
        return String(buf.toByteArray(), Charsets.ISO_8859_1)
    }

    private fun readExactly(size: Int): ByteArray {
        val inp = input ?: throw ImapException("Not connected", ImapException.Kind.NETWORK)
        val out = ByteArray(size)
        var off = 0
        while (off < size) {
            val n = try {
                inp.read(out, off, size - off)
            } catch (e: SocketTimeoutException) {
                throw ImapException("Connection timed out", ImapException.Kind.NETWORK)
            } catch (e: IOException) {
                throw ImapException("Connection lost", ImapException.Kind.NETWORK)
            }
            if (n < 0) throw ImapException("Connection closed during message download", ImapException.Kind.NETWORK)
            off += n
        }
        return out
    }

    private fun closeSocket() {
        runCatching { output?.close() }
        runCatching { input?.close() }
        runCatching { socket?.close() }
        output = null
        input = null
        socket = null
    }

    companion object {
        private val literalSuffix = Regex("\\{(\\d+)\\}$")
    }
}
