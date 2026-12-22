package com.monkey453qw.duckmail

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OtpExtractorTest {

    @Test
    fun extractsSixDigitCodeFromTypicalVerificationMail() {
        val r = OtpExtractor.extractOtp(
            "Your verification code",
            "Hello,\n\nUse verification code 482913 to approve your pending transfer.\n" +
                "This OTP expires in 10 minutes. Do not share it with anyone.",
        )
        assertNotNull(r)
        assertEquals("482913", r!!.digits)
        assertEquals("482913", r.display)
        assertEquals(0, r.alternatives)
    }

    @Test
    fun decodesEntitiesAndRejoinsDigitsSplitByInlineTags() {
        val body = "<style>.hidden{display:none}</style>" +
            "<script>var ignore=123456;</script>" +
            "<div><p>Hello,</p><p>Your one-time OTP to confirm login is " +
            "<strong>881-426</strong>.</p><p>Expires in 5 minutes.</p></div>"
        val r = OtpExtractor.extractOtp("", body)
        assertNotNull(r)
        assertEquals("881426", r!!.digits)
        assertEquals("881-426", r.display)

        val split = OtpExtractor.extractOtp(
            "Security code",
            "<div>Your code is <span>48</span><span>2913</span></div>",
        )
        assertNotNull(split)
        assertEquals("482913", split!!.digits)

        assertEquals("482913", OtpExtractor.extractOtp("", "Your code is &#52;82913")!!.digits)
        assertEquals("482913", OtpExtractor.extractOtp("", "Your code is &#x34;82913")!!.digits)
    }

    @Test
    fun ignoresOrderNumbersPricesPhonesDatesAndUrls() {
        val r = OtpExtractor.extractOtp(
            "",
            "Thanks for your order #2026881 placed in 2026.\n" +
                "Total charged: $48.50\n" +
                "Support phone: +1-800-555-0199\n" +
                "Track URL: https://nordicroasters.example/track/994821\n\n" +
                "Your delivery confirmation OTP code is 614829 (expires in 20 min).",
        )
        assertNotNull(r)
        assertEquals("614829", r!!.digits)

        val dated = OtpExtractor.extractOtp("", "Date: 2026-12-22. Your code is 482913.")
        assertNotNull(dated)
        assertEquals("482913", dated!!.digits)

        assertNull(OtpExtractor.extractOtp("", "Total: $48.50. Order #12345678. Call +1-800-555-0199."))
    }

    @Test
    fun supportsFourToEightDigitCodes() {
        assertEquals("4829", OtpExtractor.extractOtp("", "Your login code is 4829.")!!.digits)
        assertEquals("1234", OtpExtractor.extractOtp("", "Your code is 1234")!!.digits)
        assertEquals("12345678", OtpExtractor.extractOtp("", "Your OTP is 12345678")!!.digits)
        assertNull(OtpExtractor.extractOtp("", "Use code 1234567890"))
        assertNull(OtpExtractor.extractOtp("", "Your code is 123"))
    }

    @Test
    fun prefersSubjectCodeAndLatestCodeAndReportsAlternatives() {
        val subject = OtpExtractor.extractOtp(
            "891204 is your security code",
            "Your verification code is 555444",
        )
        assertNotNull(subject)
        assertEquals("891204", subject!!.digits)
        assertTrue(subject.alternatives >= 1)

        val newer = OtpExtractor.extractOtp(
            "",
            "Your previous code was 111222. Your new verification code is 333444.",
        )
        assertNotNull(newer)
        assertEquals("333444", newer!!.digits)
        assertEquals(1, newer.alternatives)

        val topmost = OtpExtractor.extractOtp(
            "",
            "Your code is 123456\nOr your code is 654321",
        )
        assertNotNull(topmost)
        assertEquals("123456", topmost!!.digits)
        assertEquals(1, topmost.alternatives)

        val multiple = OtpExtractor.extractOtp(
            "",
            "Your verification code is 482913 or 771204 or 888777.",
        )
        assertNotNull(multiple)
        assertEquals("482913", multiple!!.digits)
        assertEquals(2, multiple.alternatives)
    }

    @Test
    fun stripsMarkupScriptsStylesAndUrlsForScanning() {
        val plain = OtpExtractor.stripHtml(
            "<script>var x=1</script><style>p{color:red}</style>" +
                "<p>Visit https://example.com/482913 for help &amp; support</p>" +
                "<noscript>no 123456</noscript>",
        )
        assertEquals("Visit for help & support", plain)
        assertEquals("A & B < C", OtpExtractor.decodeHtmlEntities("A &amp; B &lt; C"))
        assertEquals("A", OtpExtractor.decodeHtmlEntities("&#65;"))
        assertEquals("A", OtpExtractor.decodeHtmlEntities("&#x41;"))
        assertEquals("&bogus;", OtpExtractor.decodeHtmlEntities("&bogus;"))
    }
}
