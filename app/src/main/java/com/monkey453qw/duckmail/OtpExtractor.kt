package com.monkey453qw.duckmail

import java.util.Locale

data class OtpResult(
    val display: String,
    val digits: String,
    val score: Double,
    val alternatives: Int,
)

/**
 * On-device OTP extraction from subject + body. Pure Kotlin, no network or Android APIs.
 * Mirrors the fixed prototype extractor: decodes HTML entities, rejoins digits split across
 * inline tags, supports 4-8 digit codes, prefers subject/newer codes, and rejects dates,
 * prices, order/reference IDs and phone numbers.
 */
object OtpExtractor {
    private val namedEntities = mapOf(
        "amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "nbsp" to " ",
        "ndash" to "–", "mdash" to "—", "hellip" to "…", "copy" to "©", "reg" to "®",
        "trade" to "™", "lsquo" to "‘", "rsquo" to "’", "ldquo" to "“", "rdquo" to "”",
        "middot" to "·", "bull" to "•",
    )

    private val entityRegex = Regex("&(#x[0-9a-fA-F]+|#\\d+|[a-zA-Z][a-zA-Z0-9]+);", RegexOption.IGNORE_CASE)
    private val blockTagRegex = Regex(
        "</?(?:address|article|aside|blockquote|br|div|dl|dt|dd|fieldset|figcaption|figure|footer|form|" +
            "h[1-6]|header|hr|li|main|nav|ol|p|pre|section|table|tbody|td|tfoot|th|thead|tr|ul)\\b[^>]*>",
        RegexOption.IGNORE_CASE,
    )
    private val scriptRegex = Regex("(?is)<script[\\s\\S]*?</script>")
    private val styleRegex = Regex("(?is)<style[\\s\\S]*?</style>")
    private val noscriptRegex = Regex("(?is)<noscript[\\s\\S]*?</noscript>")
    private val commentRegex = Regex("(?s)<!--[\\s\\S]*?-->")
    private val anyTagRegex = Regex("<[^>]*>")
    private val urlRegex = Regex("https?://[^\\s<>\"']+|www\\.[^\\s<>\"']+", RegexOption.IGNORE_CASE)
    private val unicodeSpaceRegex = Regex("[\\u00a0\\u1680\\u2000-\\u200b\\u202f\\u205f\\u3000\\ufeff]")
    private val whitespaceRegex = Regex("\\s+")

    private val otpKwRegex = Regex(
        "\\b(code|otp|verification|verify|passcode|pass[\\s-]?code|pin|confirm|confirmation|" +
            "sign[\\s-]?in|login|log[\\s-]?in|expires|expiring|one[\\s-]?time|security|temporary|" +
            "auth(?:entication)?)\\b",
        RegexOption.IGNORE_CASE,
    )
    private val badBeforeRegex = Regex(
        "(?:[#\$\u20AC\u00A3\u20B9]|\\b(?:order|invoice|inv|ref|reference|tracking|track|issue|ticket|" +
            "tel|phone|call|total|paid|amount|price|zip|postal|account|acct|card|iban|routing|member|" +
            "customer|fax|ext)\\b\\.?)\\s*#?\\s*$",
        RegexOption.IGNORE_CASE,
    )
    private val badContextRegex = Regex(
        "\\b(?:call|phone|tel|mobile|whatsapp|fax|order|invoice|inv|track|tracking|nr|id|ref|issue|" +
            "no\\.?|zip|postal|price|total|amount|paid|account|acct|iban|routing|member|customer)\\b",
        RegexOption.IGNORE_CASE,
    )
    private val tokenRegex = Regex(
        "(^|[^\\dA-Za-z#\$\u20AC\u00A3\u20B9+_~-])(\\d{4,8}|\\d{2,4}(?:[ -]\\d{2,4}){1,2})(?=$|[^\\dA-Za-z~-])",
    )
    private val oldWordRegex = Regex("\\b(?:old|older|previous|previously|earlier|expired|invalid|revoked|was)\\b", RegexOption.IGNORE_CASE)
    private val newWordRegex = Regex("\\b(?:new|latest|current|fresh|updated)\\b", RegexOption.IGNORE_CASE)
    private val priceBeforeRegex = Regex("[\\$#\u20AC\u00A3\u20B9]\\s*$")
    private val phonePrefixRegex = Regex("\\+?\\d{1,3}-$")
    private val isoDateRegex = Regex("^(?:19|20)\\d{2}[- ]\\d{1,2}[- ]\\d{1,2}$")
    private val compactDateRegex = Regex("^\\d{4}[- ]\\d{2}[- ]\\d{2}$")
    private val yearRegex = Regex("^(19|20)\\d{2}$")

    fun decodeHtmlEntities(raw: String?): String {
        if (raw.isNullOrEmpty()) return ""
        return entityRegex.replace(raw) { m ->
            val ent = m.groupValues[1]
            try {
                if (ent.startsWith("#")) {
                    val code = if (ent.startsWith("#x") || ent.startsWith("#X")) {
                        ent.substring(2).toInt(16)
                    } else {
                        ent.substring(1).toInt(10)
                    }
                    if (code in 1..0x10FFFF && code !in 0xD800..0xDFFF) String(Character.toChars(code)) else m.value
                } else {
                    namedEntities[ent.lowercase(Locale.ROOT)] ?: m.value
                }
            } catch (e: Exception) {
                m.value
            }
        }
    }

    /** Converts an HTML email body to readable plain text suitable for OTP scanning. */
    fun stripHtml(raw: String?): String {
        var s = raw ?: ""
        s = commentRegex.replace(s, " ")
        s = scriptRegex.replace(s, " ")
        s = styleRegex.replace(s, " ")
        s = noscriptRegex.replace(s, " ")
        s = blockTagRegex.replace(s, " ")
        s = anyTagRegex.replace(s, "")
        s = decodeHtmlEntities(s)
        s = urlRegex.replace(s, " ")
        s = unicodeSpaceRegex.replace(s, " ")
        return s.replace(whitespaceRegex, " ").trim()
    }

    private data class Candidate(
        val display: String,
        val digits: String,
        val score: Double,
        val isSubject: Boolean,
        val pos: Int,
    )

    fun extractOtp(subject: String?, body: String?): OtpResult? {
        val cleanSubject = stripHtml(subject)
        val cleanBody = stripHtml(body)
        val found = ArrayList<Candidate>()
        scan(cleanSubject, true, found)
        scan(cleanBody, false, found)
        if (found.isEmpty()) return null
        found.sortWith(
            compareByDescending<Candidate> { it.score }
                .thenByDescending { it.isSubject }
                .thenBy { it.pos },
        )
        val best = found.first()
        val others = found.asSequence().map { it.digits }.filter { it != best.digits }.toSet().size
        return OtpResult(best.display, best.digits, best.score, others)
    }

    private fun scan(text: String, isSubject: Boolean, found: MutableList<Candidate>) {
        if (text.isEmpty()) return
        for (m in tokenRegex.findAll(text)) {
            val rawToken = m.groupValues[2].trim()
            val digits = rawToken.replace(Regex("[\\s-]"), "")
            val len = digits.length
            if (len < 4 || len > 8) continue
            val idx = m.range.first + m.groupValues[1].length
            val before = text.substring(maxOf(0, idx - 36), idx)
            val tokenEnd = (idx + rawToken.length).coerceAtMost(text.length)
            val after = text.substring(tokenEnd, minOf(text.length, tokenEnd + 30))
            val ctx = "$before $after"

            if (priceBeforeRegex.containsMatchIn(before)) continue
            if (badBeforeRegex.containsMatchIn(before)) continue
            if (phonePrefixRegex.containsMatchIn(before)) continue
            if (isoDateRegex.matches(rawToken)) continue
            if (compactDateRegex.matches(rawToken)) continue

            val hasKw = otpKwRegex.containsMatchIn(ctx)
            val isYear = len == 4 && yearRegex.matches(digits)
            if (isYear && !hasKw) continue
            if (!hasKw && len != 6) continue
            if (!hasKw && badContextRegex.containsMatchIn(before)) continue

            var score = if (len == 6) 50.0 else 30.0 - Math.abs(6 - len) * 3.0
            if (hasKw) score += 45.0
            if (isSubject) score += 70.0
            if (rawToken.any { it == ' ' || it == '-' }) score += 6.0
            if (!hasKw) score -= 12.0
            if (oldWordRegex.containsMatchIn(before)) score -= 22.0
            if (newWordRegex.containsMatchIn(before)) score += 12.0
            score -= minOf(idx, 400) * 0.02
            found.add(Candidate(rawToken, digits, score, isSubject, idx))
        }
    }
}
