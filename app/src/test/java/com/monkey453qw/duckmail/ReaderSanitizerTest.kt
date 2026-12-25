package com.monkey453qw.duckmail

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderSanitizerTest {

    @Test
    fun keepsSafeFormattingAndDropsScriptsStylesAndAttributes() {
        val html = "<div onclick=\"steal()\"><p class=\"x\">Hello &amp; <b>world</b></p>" +
            "<script>alert(1)</script><style>p{color:red}</style>" +
            "<a href=\"javascript:alert(1)\" target=\"_blank\">click</a>" +
            "<img src=\"https://tracker.example/pixel\" alt=\"Logo\" onerror=\"steal()\"></div>"
        val safe = ReaderSanitizer.sanitizeHtml(html)
        assertEquals(
            "<div><p>Hello &amp; <b>world</b></p><u>click</u>[Image: Logo]</div>",
            safe,
        )
        assertFalse(safe.contains("javascript", ignoreCase = true))
        assertFalse(safe.contains("onerror", ignoreCase = true))
        assertFalse(safe.contains("alert", ignoreCase = true))
        assertFalse(safe.contains("https://tracker.example", ignoreCase = true))
    }

    @Test
    fun preservesSafeHttpHttpsAndMailtoLinks() {
        val html = "<a href=\"http://example.com\">HTTP</a>" +
            "<a href='https://example.com/path'>HTTPS</a>" +
            "<a href=\"mailto:user@example.com\">Email</a>"
        assertEquals(
            "<a href=\"http://example.com\">HTTP</a>" +
                "<a href=\"https://example.com/path\">HTTPS</a>" +
                "<a href=\"mailto:user@example.com\">Email</a>",
            ReaderSanitizer.sanitizeHtml(html),
        )
    }

    @Test
    fun acceptsCaseInsensitiveSchemesAndDecodesEntities() {
        assertEquals(
            "<a href=\"HTTPS://example.com/?a=1&amp;b=2\">link</a>",
            ReaderSanitizer.sanitizeHtml("<a href=\" HTTPS://example.com/?a=1&amp;b=2 \">link</a>"),
        )
        assertEquals(
            "<a href=\"MAILTO:user@example.com\">email</a>",
            ReaderSanitizer.sanitizeHtml("<a href=\"MAILTO:user@example.com\">email</a>"),
        )
    }

    @Test
    fun escapesQuotesInSafeHref() {
        assertEquals(
            "<a href=\"https://example.com/?q=&quot;hi&quot;&amp;x=1\">link</a>",
            ReaderSanitizer.sanitizeHtml("<a href=\"https://example.com/?q=&quot;hi&quot;&amp;x=1\">link</a>"),
        )
    }

    @Test
    fun rejectsUnsafeAndUnsupportedSchemes() {
        listOf(
            "javascript:alert(1)", "data:text/html,hello", "vbscript:msgbox(1)",
            "file:///etc/passwd", "intent://example.com", "content://example.com",
            "tel:+123456789", "ftp://example.com", "relative/path",
        ).forEach { url ->
            assertEquals("<u>unsafe</u>", ReaderSanitizer.sanitizeHtml("<a href=\"$url\">unsafe</a>"))
        }
        assertEquals("<u>missing</u>", ReaderSanitizer.sanitizeHtml("<a>missing</a>"))
        assertEquals("<u>empty</u>", ReaderSanitizer.sanitizeHtml("<a href=\"\">empty</a>"))
    }

    @Test
    fun stripsControlCharactersAroundScheme() {
        assertEquals(
            "<a href=\"https://example.com\">link</a>",
            ReaderSanitizer.sanitizeHtml("<a href=\"\u0009https://example.com\u000A\">link</a>"),
        )
    }

    @Test
    fun escapesPlainTextAndUnwrapsUnknownTags() {
        assertEquals("2 &lt; 3 &amp; 4 &gt; 1", ReaderSanitizer.sanitizeHtml("2 < 3 & 4 > 1"))
        assertEquals("custom text", ReaderSanitizer.sanitizeHtml("<custom>custom text</custom>"))
        assertEquals("<p></p>", ReaderSanitizer.sanitizeHtml("<p/>"))
        assertEquals("<br>", ReaderSanitizer.sanitizeHtml("<br/>"))
        assertEquals("&lt;b&gt;", ReaderSanitizer.sanitizeHtml("&lt;b&gt;"))
    }

    @Test
    fun blocksDangerousContainersAndReportsRemoteImages() {
        val safe = ReaderSanitizer.sanitizeHtml(
            "<svg><script>alert(1)</script><text>graphic</text></svg>" +
                "<iframe src=\"https://evil\">fallback</iframe>" +
                "<form><input value=\"secret\">form text</form>" +
                "<p>visible</p>",
        )
        assertEquals("<p>visible</p>", safe)
        assertTrue(ReaderSanitizer.hasRemoteImages("<p><img src=x></p>"))
        assertFalse(ReaderSanitizer.hasRemoteImages("<p>no image</p>"))
        assertTrue(ReaderSanitizer.looksLikeHtml("<div>hi</div>"))
        assertFalse(ReaderSanitizer.looksLikeHtml("plain 2 < 3"))
    }

    @Test
    fun emptyAndOversizedInputStayBounded() {
        assertEquals("", ReaderSanitizer.sanitizeHtml(null))
        assertEquals("", ReaderSanitizer.sanitizeHtml(""))
        val huge = "a".repeat(250_000)
        val safe = ReaderSanitizer.sanitizeHtml("<p>$huge</p>")
        assertTrue(safe.length <= 200_000 + 16)
        assertTrue(safe.startsWith("<p>"))
    }
}
