package com.monkey453qw.duckmail

import java.util.Locale

/**
 * Strict whitelist sanitizer for HTML email bodies before handing them to Android's
 * Html.fromHtml. Scripts, styles, forms, frames, media and event handlers are dropped;
 * only http, https and mailto links keep their href, all other links become plain
 * underlined text, images become text placeholders, and remote images are never fetched.
 */
object ReaderSanitizer {
    private val tokenRegex = Regex(
        "(?s)<!--[\\s\\S]*?-->|<![^>]*>|<\\?[^>]*>|</?\\s*([a-zA-Z][a-zA-Z0-9:-]*)[^>]*>|<",
    )
    private val altRegex = Regex(
        "\\balt\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s>]+))",
        RegexOption.IGNORE_CASE,
    )
    private val hrefRegex = Regex(
        """\bhref\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s>]+))""",
        RegexOption.IGNORE_CASE,
    )
    private val schemeRegex = Regex("^([a-z][a-z0-9+.-]*):", RegexOption.IGNORE_CASE)
    private val controlChars = Regex("[\\u0000-\\u001F\\u007F-\\u009F]")
    private val htmlHintRegex = Regex("<[a-zA-Z!/]")
    private val remoteImgRegex = Regex("<img\\b", RegexOption.IGNORE_CASE)

    private val dropTags = setOf(
        "script", "style", "iframe", "frame", "frameset", "object", "embed", "applet", "svg",
        "math", "form", "input", "button", "textarea", "select", "option", "link", "meta",
        "base", "title", "head", "template", "noscript", "audio", "video", "source", "canvas",
        "map", "area",
    )
    private val voidTags = setOf("area", "base", "br", "col", "embed", "hr", "img", "input", "link", "meta", "param", "source", "track", "wbr")
    private val allowedTags = setOf(
        "p", "br", "strong", "b", "em", "i", "u", "s", "del", "ins", "sub", "sup", "ul", "ol",
        "li", "blockquote", "h1", "h2", "h3", "h4", "h5", "h6", "span", "div", "code", "pre",
        "hr", "small", "mark", "abbr", "cite", "q", "time",
    )
    private const val MAX_OUTPUT = 200_000

    fun looksLikeHtml(raw: String?): Boolean = raw != null && htmlHintRegex.containsMatchIn(raw)

    fun hasRemoteImages(raw: String?): Boolean = raw != null && remoteImgRegex.containsMatchIn(raw)

    fun sanitizeHtml(raw: String?): String {
        val src = raw ?: return ""
        val out = StringBuilder(minOf(src.length + 32, MAX_OUTPUT))
        val dropStack = ArrayList<String>()
        val anchorStack = ArrayList<Boolean>()
        var last = 0
        for (m in tokenRegex.findAll(src)) {
            if (m.range.first > last) {
                val text = src.substring(last, m.range.first)
                if (dropStack.isEmpty()) appendText(out, text)
            }
            last = m.range.last + 1
            val token = m.value
            val tagName = m.groupValues[1].lowercase(Locale.ROOT)
            if (out.length >= MAX_OUTPUT) break
            if (tagName.isEmpty()) {
                // Comment, doctype, processing instruction, or a bare '<'.
                if (token == "<" && dropStack.isEmpty()) appendText(out, "<")
                continue
            }
            val closing = token.startsWith("</")
            val selfClosing = token.endsWith("/>") || tagName in voidTags

            if (dropStack.isNotEmpty()) {
                if (tagName == dropStack.last()) {
                    if (closing) {
                        dropStack.removeAt(dropStack.size - 1)
                    } else if (!selfClosing && tagName in dropTags) {
                        dropStack.add(tagName)
                    }
                } else if (!closing && !selfClosing && tagName in dropTags) {
                    dropStack.add(tagName)
                }
                continue
            }

            if (tagName in dropTags) {
                if (!closing && !selfClosing) dropStack.add(tagName)
                continue
            }
            if (tagName == "img") {
                val alt = extractAlt(token)
                appendEscaped(out, if (alt.isNotBlank()) "[Image: $alt]" else "[Remote image blocked]")
                continue
            }
            if (tagName == "a") {
                if (closing) {
                    val safe = if (anchorStack.isNotEmpty()) anchorStack.removeAt(anchorStack.size - 1) else false
                    out.append(if (safe) "</a>" else "</u>")
                } else {
                    val url = extractSafeHref(token)
                    val safe = url != null
                    anchorStack.add(safe)
                    if (safe) {
                        out.append("<a href=\"")
                        appendAttributeEscaped(out, url!!)
                        out.append("\">")
                    } else {
                        out.append("<u>")
                    }
                    if (selfClosing) {
                        out.append(if (safe) "</a>" else "</u>")
                        anchorStack.removeAt(anchorStack.size - 1)
                    }
                }
                continue
            }
            if (tagName in allowedTags) {
                when {
                    tagName == "br" || tagName == "hr" -> if (!closing) out.append("<$tagName>")
                    closing -> out.append("</$tagName>")
                    selfClosing -> out.append("<$tagName></$tagName>")
                    else -> out.append("<$tagName>")
                }
            }
            // Unknown safe-ish tags are unwrapped; their inner text is still visited.
        }
        if (last < src.length && dropStack.isEmpty()) appendText(out, src.substring(last))
        return out.toString()
    }

    private fun extractSafeHref(token: String): String? {
        val m = hrefRegex.find(token) ?: return null
        val raw = m.groupValues[1].ifEmpty { m.groupValues[2].ifEmpty { m.groupValues[3] } }
        val decoded = OtpExtractor.decodeHtmlEntities(raw)
        val url = controlChars.replace(decoded, "").trim()
        if (url.isEmpty()) return null
        val scheme = schemeRegex.find(url)?.groupValues?.get(1)?.lowercase(Locale.ROOT) ?: return null
        return if (scheme == "http" || scheme == "https" || scheme == "mailto") url else null
    }

    private fun extractAlt(token: String): String {
        val m = altRegex.find(token) ?: return ""
        val raw = m.groupValues[1].ifEmpty { m.groupValues[2].ifEmpty { m.groupValues[3] } }
        return OtpExtractor.decodeHtmlEntities(raw).trim()
    }

    private fun appendText(out: StringBuilder, text: String) {
        if (text.isEmpty()) return
        appendEscaped(out, OtpExtractor.decodeHtmlEntities(text))
    }

    private fun appendEscaped(out: StringBuilder, text: String) {
        val room = MAX_OUTPUT - out.length
        if (room <= 0) return
        var added = 0
        for (ch in text) {
            if (added >= room) break
            val s = when (ch) {
                '&' -> "&amp;"
                '<' -> "&lt;"
                '>' -> "&gt;"
                '"' -> "&quot;"
                '\'' -> "&#39;"
                else -> null
            }
            if (s != null) {
                if (out.length + s.length > MAX_OUTPUT) break
                out.append(s)
                added += s.length
            } else {
                out.append(ch)
                added++
            }
        }
    }

    private fun appendAttributeEscaped(out: StringBuilder, text: String) {
        for (ch in text) {
            val s = when (ch) {
                '&' -> "&amp;"
                '<' -> "&lt;"
                '>' -> "&gt;"
                '"' -> "&quot;"
                '\'' -> "&#39;"
                else -> null
            }
            out.append(s ?: ch.toString())
        }
    }
}
