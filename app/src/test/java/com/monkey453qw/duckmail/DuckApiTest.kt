package com.monkey453qw.duckmail

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// Robolectric provides the real org.json implementation (the plain Android unit-test stub
// returns defaults for JSONObject methods).
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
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

    @Test
    fun mapsCreateResponsesIncludingMalformedAndRateLimits() {
        assertEquals(CreateResult.Success("abc123@duck.com"), DuckApi.mapCreateResponse(200, "{\"address\":\"abc123\"}"))
        assertEquals(CreateResult.Unexpected, DuckApi.mapCreateResponse(200, "{}"))
        assertEquals(CreateResult.Unexpected, DuckApi.mapCreateResponse(200, "not json"))
        assertEquals(CreateResult.Unexpected, DuckApi.mapCreateResponse(200, "{\"address\":\"\"}"))
        assertEquals(CreateResult.Unexpected, DuckApi.mapCreateResponse(200, "{\"address\":\"bad prefix\"}"))
        assertEquals(CreateResult.Unexpected, DuckApi.mapCreateResponse(200, "{\"address\":\"a@duck.com\"}"))
        assertEquals(CreateResult.TokenRejected, DuckApi.mapCreateResponse(401, ""))
        assertEquals(CreateResult.TokenRejected, DuckApi.mapCreateResponse(403, "{\"error\":\"forbidden\"}"))
        assertEquals(CreateResult.LimitReached, DuckApi.mapCreateResponse(429, ""))
        assertEquals(CreateResult.LimitReached, DuckApi.mapCreateResponse(400, "{\"error\":\"max_number_of_addresses_reached\"}"))
        assertEquals(CreateResult.LimitReached, DuckApi.mapCreateResponse(200, "maximum of 30 addresses"))
        assertEquals(CreateResult.HttpError(500), DuckApi.mapCreateResponse(500, "oops"))
        assertEquals(CreateResult.HttpError(503), DuckApi.mapCreateResponse(503, "{}"))
    }

    @Test
    fun parsesAuthResponsesAndAnomalyChallenges() {
        assertEquals("login-token", DuckApi.parseLoginToken("{\"token\":\"login-token\"}"))
        assertNull(DuckApi.parseLoginToken("{}"))
        assertNull(DuckApi.parseLoginToken("garbage"))
        assertEquals("access-token", DuckApi.parseDashboardAccessToken("{\"user\":{\"access_token\":\"access-token\"}}"))
        assertNull(DuckApi.parseDashboardAccessToken("{\"user\":{}}"))
        assertNull(DuckApi.parseDashboardAccessToken("[]"))
        assertEquals(AuthResult.EmailSent, DuckApi.mapLoginLinkResponse(200, "{}"))
        assertEquals(AuthResult.InvalidUsername, DuckApi.mapLoginLinkResponse(400, ""))
        assertEquals(AuthResult.InvalidUsername, DuckApi.mapLoginLinkResponse(200, "{\"error\":\"unrecognized_username\"}"))
        assertEquals(AuthResult.RateLimited, DuckApi.mapLoginLinkResponse(429, ""))
        assertEquals(AuthResult.ExtraVerification, DuckApi.mapLoginLinkResponse(401, "{\"error\":\"anomaly_detected\"}"))
        assertEquals(AuthResult.InvalidUsername, DuckApi.mapLoginLinkResponse(401, "{\"error\":\"invalid_username\"}"))
        assertTrue(DuckApi.looksLikeAnomaly("captcha required"))
    }
}
