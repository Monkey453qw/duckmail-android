package com.monkey453qw.duckmail

import java.io.ByteArrayOutputStream
import java.nio.charset.Charset
import java.text.SimpleDateFormat
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Base64
import java.util.Locale

data class RawHeaders(
    val subject: String,
    val from: String,
    val to: String,
    val cc: String,
    val deliveredTo: String,
    val xOriginalTo: String,
    val date: String,
    val messageId: String,
)

data class ParsedAttachment(
    val partId: String,
    val name: String,
    val mime: String,
    val sizeBytes: Int,
)

data class ParsedMail(
    val subject: String,
    val fromName: String,
    val fromEmail: String,
    val toEmails: List<String>,
    val ccEmails: List<String>,
    val deliveredToEmails: List<String>,
    val receivedAt: Long,
    val messageId: String,
    val textPlain: String?,
    val textHtml: String?,
    val attachments: List<ParsedAttachment>,
)

/**
 * Minimal on-device MIME parser for messages fetched with BODY.PEEK[]. Pure Kotlin;
 * supports multipart messages (including nested), base64/quoted-printable transfer encodings,
 * common charsets, RFC 2047 encoded-word headers and attachment metadata.
 */
object MimeParser {
    private val emailRegex = Regex("[A-Za-z0-9._%+'-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}")
    private val encodedWordRegex = Regex("=\\?([^?]+)\\?([bBqQ])\\?([^?]*)\\?=")
    private val adjacentWordsRegex = Regex("(\\?=)\\s+(=\\?)")

    fun parseHeadersOnly(bytes: ByteArray): RawHeaders = headersFrom(parseHeaderMap(bytes))

    fun parseMessage(bytes: ByteArray): ParsedMail {
        val split = findHeaderEnd(bytes)
        val headerBytes: ByteArray
        val bodyBytes: ByteArray
        if (split == null) {
            headerBytes = bytes
            bodyBytes = ByteArray(0)
        } else {
            headerBytes = bytes.copyOfRange(0, split.first)
            bodyBytes = bytes.copyOfRange(split.second, bytes.size)
        }
        val map = parseHeaderMap(headerBytes)
        val state = ParseState()
        parseEntity(map, bodyBytes, partId = "1", isMultipartRoot = true, out = state)

        val fromRaw = map.firstValue("from")
        val fromDecoded = decodeEncodedWords(fromRaw)
        val (fromName, fromEmail) = splitSingleAddress(fromDecoded)
        val subject = decodeEncodedWords(map.firstValue("subject"))
        val toEmails = extractEmails(map.allValues("to").joinToString(","))
        val ccEmails = extractEmails(map.allValues("cc").joinToString(","))
        val delivered = extractEmails(
            (map.allValues("delivered-to") + map.allValues("x-original-to") +
                map.allValues("x-forwarded-to") + map.allValues("x-duckduckgo-original-to")).joinToString(","),
        )
        val receivedAt = parseDate(map.firstValue("date"))
        val messageId = map.firstValue("message-id").trim().trim('<', '>')
        return ParsedMail(
            subject = subject.ifBlank { "(No subject)" },
            fromName = fromName.ifBlank { fromEmail.substringBefore('@').ifBlank { "Unknown sender" } },
            fromEmail = fromEmail,
            toEmails = toEmails,
            ccEmails = ccEmails,
            deliveredToEmails = delivered,
            receivedAt = receivedAt,
            messageId = messageId,
            textPlain = state.plain?.trim()?.takeIf { it.isNotEmpty() },
            textHtml = state.html?.trim()?.takeIf { it.isNotEmpty() },
            attachments = state.attachments.toList(),
        )
    }

    /** All recipient-ish email addresses from a header block, lowercased. */
    fun allRecipientEmails(headers: RawHeaders): Set<String> {
        val out = LinkedHashSet<String>()
        out += extractEmails(headers.to)
        out += extractEmails(headers.cc)
        out += extractEmails(headers.deliveredTo)
        out += extractEmails(headers.xOriginalTo)
        return out
    }

    /** Returns the first selected alias found in To/Cc/Delivered-To/X-Original-To, or null. */
    fun matchAlias(headers: RawHeaders, aliases: List<String>): String? {
        val recipients = allRecipientEmails(headers)
        for (alias in aliases) {
            if (recipients.contains(alias.trim().lowercase(Locale.ROOT))) return alias.trim()
        }
        return null
    }

    fun decodeEncodedWords(raw: String): String {
        if (!raw.contains("=?")) return raw
        val joined = adjacentWordsRegex.replace(raw, "$1$2")
        return encodedWordRegex.replace(joined) { m ->
            val charset = m.groupValues[1].substringBefore('*').ifBlank { "UTF-8" }
            val enc = m.groupValues[2].uppercase(Locale.ROOT)
            val data = m.groupValues[3]
            try {
                val bytes = if (enc == "B") {
                    Base64.getMimeDecoder().decode(padBase64(data.replace(" ", "")))
                } else {
                    decodeQuotedPrintableBytes(data.replace('_', ' '))
                }
                String(bytes, charsetOrUtf8(charset))
            } catch (e: Exception) {
                m.value
            }
        }
    }

    fun parseDate(raw: String): Long {
        val s = raw.trim()
        if (s.isEmpty()) return 0L
        runCatching {
            return ZonedDateTime.parse(s, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli()
        }
        val patterns = listOf(
            "EEE, d MMM yyyy HH:mm:ss Z",
            "d MMM yyyy HH:mm:ss Z",
            "EEE, d MMM yyyy HH:mm:ss z",
            "d MMM yyyy HH:mm:ss z",
            "EEE, d MMM yyyy HH:mm Z",
            "d MMM yyyy HH:mm Z",
        )
        for (p in patterns) {
            runCatching {
                val f = SimpleDateFormat(p, Locale.US)
                f.isLenient = true
                val d = f.parse(s)
                if (d != null) return d.time
            }
        }
        runCatching {
            return java.time.Instant.parse(s).toEpochMilli()
        }
        return 0L
    }

    // ------------------------------------------------------------ internals

    private class ParseState {
        var plain: String? = null
        var html: String? = null
        val attachments = ArrayList<ParsedAttachment>()
    }

    private fun parseEntity(
        headers: Map<String, List<String>>,
        body: ByteArray,
        partId: String,
        isMultipartRoot: Boolean,
        out: ParseState,
    ) {
        val ct = parseParams(headers.firstValue("content-type").ifBlank { "text/plain; charset=utf-8" })
        val mime = ct.first.ifBlank { "text/plain" }.lowercase(Locale.ROOT)
        val params = ct.second
        val disp = parseParams(headers.firstValue("content-disposition"))
        val dispType = disp.first.lowercase(Locale.ROOT)
        val filenameRaw = disp.second["filename"] ?: params["name"]
        val filename = filenameRaw?.let { decodeEncodedWords(it) }?.trim().orEmpty()

        if (mime.startsWith("multipart/")) {
            val boundary = params["boundary"]
            if (boundary.isNullOrEmpty()) return
            val parts = splitMultipart(body, boundary)
            parts.forEachIndexed { index, partBytes ->
                val split = findHeaderEnd(partBytes)
                val hBytes: ByteArray
                val bBytes: ByteArray
                if (split == null) {
                    hBytes = ByteArray(0)
                    bBytes = partBytes
                } else {
                    hBytes = partBytes.copyOfRange(0, split.first)
                    bBytes = partBytes.copyOfRange(split.second, partBytes.size)
                }
                val childId = if (isMultipartRoot) "${index + 1}" else "$partId.${index + 1}"
                parseEntity(parseHeaderMap(hBytes), bBytes, childId, false, out)
            }
            return
        }

        val encoding = headers.firstValue("content-transfer-encoding").trim().lowercase(Locale.ROOT)
        val decoded = decodeTransfer(body, encoding)
        val isText = mime == "text/plain" || mime == "text/html"
        val isAttachment = filename.isNotEmpty() || dispType == "attachment"

        if (isAttachment) {
            out.attachments.add(
                ParsedAttachment(
                    partId = partId,
                    name = filename.ifEmpty { "attachment-${partId}" },
                    mime = mime.ifBlank { "application/octet-stream" },
                    sizeBytes = decoded.size,
                ),
            )
            return
        }
        if (!isText) return
        if ((mime == "text/plain" && out.plain != null) || (mime == "text/html" && out.html != null)) return
        val charset = charsetOrUtf8(params["charset"] ?: "UTF-8")
        val text = String(decoded, charset)
        if (mime == "text/plain") out.plain = text else out.html = text
    }

    private fun splitMultipart(body: ByteArray, boundary: String): List<ByteArray> {
        val text = String(body, Charsets.ISO_8859_1)
        val marker = "--$boundary"
        val lines = text.split("\n")
        val parts = ArrayList<ByteArray>()
        var current: StringBuilder? = null
        for (rawLine in lines) {
            val line = rawLine.trimEnd('\r')
            if (line.trimEnd().startsWith(marker)) {
                val existing = current
                if (existing != null) parts.add(existing.toString().toByteArray(Charsets.ISO_8859_1))
                current = null
                if (line.trimEnd().startsWith("$marker--")) break
                current = StringBuilder()
            } else {
                val buf = current ?: continue
                if (buf.isNotEmpty()) buf.append('\n')
                buf.append(rawLine)
            }
        }
        val existing = current
        if (existing != null && existing.isNotEmpty()) {
            parts.add(existing.toString().toByteArray(Charsets.ISO_8859_1))
        }
        return parts
    }

    private fun decodeTransfer(data: ByteArray, encoding: String): ByteArray {
        return when (encoding) {
            "base64" -> runCatching {
                Base64.getMimeDecoder().decode(String(data, Charsets.ISO_8859_1))
            }.getOrDefault(ByteArray(0))
            "quoted-printable" -> decodeQuotedPrintableBytes(String(data, Charsets.ISO_8859_1))
            else -> data
        }
    }

    private fun decodeQuotedPrintableBytes(input: String): ByteArray {
        val out = ByteArrayOutputStream(input.length)
        var i = 0
        while (i < input.length) {
            val ch = input[i]
            if (ch == '=') {
                if (i + 1 < input.length && input[i + 1] == '\n') {
                    i += 2
                    continue
                }
                if (i + 2 < input.length && input[i + 1] == '\r' && input[i + 2] == '\n') {
                    i += 3
                    continue
                }
                if (i + 2 < input.length) {
                    val hex = input.substring(i + 1, i + 3)
                    val v = hex.toIntOrNull(16)
                    if (v != null) {
                        out.write(v)
                        i += 3
                        continue
                    }
                }
            }
            out.write(ch.code and 0xFF)
            i++
        }
        return out.toByteArray()
    }

    private fun parseHeaderMap(bytes: ByteArray): Map<String, List<String>> {
        val text = String(bytes, Charsets.ISO_8859_1)
        val out = LinkedHashMap<String, MutableList<String>>()
        val unfolded = ArrayList<String>()
        for (line in text.split("\r\n", "\n", "\r")) {
            if (line.isEmpty()) {
                if (unfolded.isNotEmpty()) break else continue
            }
            if ((line.startsWith(" ") || line.startsWith("\t")) && unfolded.isNotEmpty()) {
                unfolded[unfolded.size - 1] = unfolded[unfolded.size - 1] + " " + line.trim()
            } else {
                unfolded.add(line)
            }
        }
        for (line in unfolded) {
            val idx = line.indexOf(':')
            if (idx <= 0) continue
            val key = line.substring(0, idx).trim().lowercase(Locale.ROOT)
            val value = line.substring(idx + 1).trim()
            out.getOrPut(key) { ArrayList() }.add(value)
        }
        return out
    }

    private fun headersFrom(map: Map<String, List<String>>): RawHeaders = RawHeaders(
        subject = map.firstValue("subject"),
        from = map.firstValue("from"),
        to = map.allValues("to").joinToString(", "),
        cc = map.allValues("cc").joinToString(", "),
        deliveredTo = map.allValues("delivered-to").joinToString(", "),
        xOriginalTo = (map.allValues("x-original-to") + map.allValues("x-forwarded-to") +
            map.allValues("x-duckduckgo-original-to")).joinToString(", "),
        date = map.firstValue("date"),
        messageId = map.firstValue("message-id"),
    )

    private fun Map<String, List<String>>.firstValue(key: String): String = this[key]?.firstOrNull() ?: ""
    private fun Map<String, List<String>>.allValues(key: String): List<String> = this[key] ?: emptyList()

    /** Splits "value; a=b; c=\"d\"" into (value, params) with lowercase keys and unquoted values. */
    private fun parseParams(raw: String): Pair<String, Map<String, String>> {
        if (raw.isBlank()) return "" to emptyMap()
        val segments = ArrayList<String>()
        val cur = StringBuilder()
        var inQuotes = false
        var escaped = false
        for (ch in raw) {
            if (escaped) {
                cur.append(ch)
                escaped = false
                continue
            }
            when {
                ch == '\\' && inQuotes -> escaped = true
                ch == '"' -> {
                    inQuotes = !inQuotes
                    cur.append(ch)
                }
                ch == ';' && !inQuotes -> {
                    segments.add(cur.toString())
                    cur.setLength(0)
                }
                else -> cur.append(ch)
            }
        }
        if (cur.isNotEmpty()) segments.add(cur.toString())
        val type = segments.firstOrNull()?.trim()?.lowercase(Locale.ROOT) ?: ""
        val params = LinkedHashMap<String, String>()
        for (i in 1 until segments.size) {
            val seg = segments[i]
            val eq = seg.indexOf('=')
            if (eq <= 0) continue
            val key = seg.substring(0, eq).trim().lowercase(Locale.ROOT)
            var value = seg.substring(eq + 1).trim()
            if (value.length >= 2 && value.startsWith("\"") && value.endsWith("\"")) {
                value = value.substring(1, value.length - 1).replace("\\\"", "\"").replace("\\\\", "\\")
            }
            params[key] = value
        }
        return type to params
    }

    private fun findHeaderEnd(bytes: ByteArray): Pair<Int, Int>? {
        var i = 0
        while (i + 1 < bytes.size) {
            if (i + 3 < bytes.size && bytes[i] == 13.toByte() && bytes[i + 1] == 10.toByte() &&
                bytes[i + 2] == 13.toByte() && bytes[i + 3] == 10.toByte()
            ) {
                return i to (i + 4)
            }
            if (bytes[i] == 10.toByte() && bytes[i + 1] == 10.toByte()) {
                return i to (i + 2)
            }
            i++
        }
        return null
    }

    private fun splitSingleAddress(raw: String): Pair<String, String> {
        val lt = raw.lastIndexOf('<')
        val gt = raw.lastIndexOf('>')
        if (lt >= 0 && gt > lt) {
            val name = raw.substring(0, lt).trim().trim('"', '\'')
            val email = raw.substring(lt + 1, gt).trim()
            return name to email
        }
        val email = extractEmails(raw).firstOrNull() ?: raw.trim()
        return "" to email
    }

    fun extractEmails(raw: String): List<String> {
        val out = ArrayList<String>()
        for (m in emailRegex.findAll(raw)) {
            out.add(m.value.trim().trim('.', ',').lowercase(Locale.ROOT))
        }
        return out
    }

    private fun charsetOrUtf8(name: String): Charset {
        val cleaned = name.trim().trim('"', '\'').substringBefore(';').ifBlank { "UTF-8" }
        return runCatching { Charset.forName(cleaned) }.getOrDefault(Charsets.UTF_8)
    }

    private fun padBase64(s: String): String {
        val rem = s.length % 4
        return if (rem == 0) s else s + "=".repeat(4 - rem)
    }
}
