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
