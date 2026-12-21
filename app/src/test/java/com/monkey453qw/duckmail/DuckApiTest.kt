package com.monkey453qw.duckmail

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DuckApiTest {

    @Test
    fun normalizesDuckAddressToUsername() {
        assertEquals("janedoe", DuckApi.normalizeDuckUsername("  JaneDoe@Duck.com "))
        assertEquals("janedoe", DuckApi.normalizeDuckUsername("janedoe"))
        assertTrue(DuckApi.isValidDuckUsername("janedoe"))
        assertTrue(DuckApi.isValidDuckUsername("jane123"))
        assertFalse(DuckApi.isValidDuckUsername("ab"))
        assertFalse(DuckApi.isValidDuckUsername("jane doe"))
        assertFalse(DuckApi.isValidDuckUsername("jane.doe"))
        assertFalse(DuckApi.isValidDuckUsername("jane_doe"))
    }

    @Test
    fun parsesPassphraseWithHyphensSpacesAndQuotes() {
        val hyphen = DuckApi.parseLoginInput("apple-river-cloud-stone", "janedoe")
        assertEquals(LoginInput("janedoe", "apple-river-cloud-stone"), hyphen)

        val spaces = DuckApi.parseLoginInput("  Apple  River Cloud Stone ", "janedoe")
        assertEquals(LoginInput("janedoe", "apple-river-cloud-stone"), spaces)

        val quoted = DuckApi.parseLoginInput("\"apple river cloud stone\"", "janedoe")
        assertEquals(LoginInput("janedoe", "apple-river-cloud-stone"), quoted)
    }

    @Test
    fun parsesPastedSignInLink() {
        val link = "https://duckduckgo.com/email/login?otp=apple-river-cloud-stone&user=janedoe"
        assertEquals(
            LoginInput("janedoe", "apple-river-cloud-stone"),
            DuckApi.parseLoginInput(link, "fallback"),
        )

        val other = "https://duckduckgo.com/email/login?otp=alpha-beta-gamma-delta&user=otheruser"
        assertEquals(
            LoginInput("otheruser", "alpha-beta-gamma-delta"),
            DuckApi.parseLoginInput(other, "janedoe"),
        )

        val encoded = "https://duckduckgo.com/email/login?otp=alpha%2Dbeta%2Dgamma%2Ddelta&user=janedoe"
        assertEquals(
            LoginInput("janedoe", "alpha-beta-gamma-delta"),
            DuckApi.parseLoginInput(encoded, "fallback"),
        )
    }

    @Test
    fun rejectsEmptyOrBrokenInput() {
        assertNull(DuckApi.parseLoginInput("", "janedoe"))
        assertNull(DuckApi.parseLoginInput("   ", "janedoe"))
        assertNull(DuckApi.parseLoginInput("https://duckduckgo.com/email/login?user=janedoe", "janedoe"))
        assertNull(DuckApi.parseLoginInput("https://example.com/not-a-login-link", "janedoe"))
        assertNull(DuckApi.parseLoginInput("apple-river-cloud-stone", "ab"))
    }
}
