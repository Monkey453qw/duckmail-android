package com.monkey453qw.duckmail

import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.Locale

sealed class CreateResult {
    data class Success(val address: String) : CreateResult()
    data object TokenRejected : CreateResult()
    data object LimitReached : CreateResult()
    data class HttpError(val code: Int) : CreateResult()
    data object NetworkError : CreateResult()
    data object Unexpected : CreateResult()
}

sealed class CheckResult {
    data object Valid : CheckResult()
    data object Rejected : CheckResult()
    data object RateLimited : CheckResult()
    data class HttpError(val code: Int) : CheckResult()
    data object NetworkError : CheckResult()
}

/** Result of the phone-only DuckDuckGo sign-in flow (email passphrase -> access token). */
sealed class AuthResult {
    data object EmailSent : AuthResult()
    data class Success(val token: String) : AuthResult()
    data object InvalidUsername : AuthResult()
    data object InvalidPassphrase : AuthResult()
    data object ExtraVerification : AuthResult()
    data object RateLimited : AuthResult()
    data class HttpError(val code: Int) : AuthResult()
    data object NetworkError : AuthResult()
    data object Unexpected : AuthResult()
}

data class LoginInput(val username: String, val passphrase: String)

/**
 * Direct calls to the same internal endpoint DuckDuckGo's own clients use:
 * POST https://quack.duckduckgo.com/api/email/addresses  (Authorization: Bearer <token>)
 * The caller's own token is the only credential; nothing is proxied or shared.
 */
object DuckApi {
    private const val AUTH_BASE = "https://quack.duckduckgo.com/api/auth"
    private const val EMAIL_BASE = "https://quack.duckduckgo.com/api/email"
    private const val BASE = "$EMAIL_BASE/addresses"
    private const val DASHBOARD = "$EMAIL_BASE/dashboard"
    private const val USER_AGENT = "DuckMail/1.2 (Android)"
    // DuckDuckGo's sign-in endpoints are the ones its web app calls from a browser;
    // a plain browser UA keeps their anomaly check from treating sign-in as a bot.
    private const val AUTH_USER_AGENT =
        "Mozilla/5.0 (X11; Linux x86_64; rv:128.0) Gecko/20100101 Firefox/128.0"
    private const val TIMEOUT_MS = 15_000
    private val ANOMALY_RE = Regex("challenge|captcha|anomaly", RegexOption.IGNORE_CASE)
    private val LIMIT_MARKERS = listOf("max_number_of_addresses_reached", "maximum of 30")
    private val PREFIX_RE = Regex("^[a-z0-9][a-z0-9-]{0,63}$")

    // --------------------------------------------------- response parsing (pure)

    /** Extracts the random address prefix from a creation response, or null if malformed. */
    fun parseCreatedAddress(body: String): String? = runCatching {
        val prefix = JSONObject(body).optString("address", "").trim()
        if (prefix.matches(PREFIX_RE)) prefix else null
    }.getOrNull()

    fun isLimitBody(body: String): Boolean =
        LIMIT_MARKERS.any { body.contains(it, ignoreCase = true) }

    fun looksLikeAnomaly(body: String): Boolean = ANOMALY_RE.containsMatchIn(body)

    fun parseLoginToken(body: String): String? = runCatching {
        JSONObject(body).optString("token", "").takeIf { it.isNotBlank() }
    }.getOrNull()

    fun parseDashboardAccessToken(body: String): String? = runCatching {
        JSONObject(body).optJSONObject("user")?.optString("access_token", "")?.takeIf { it.isNotBlank() }
    }.getOrNull()

    /** Maps the POST /addresses response (status + body) to a typed result. Pure and testable. */
    fun mapCreateResponse(code: Int, body: String): CreateResult = when {
        code in 200..299 -> {
            val prefix = parseCreatedAddress(body)
            if (prefix == null) CreateResult.Unexpected else CreateResult.Success("$prefix@duck.com")
        }
        code == 401 || code == 403 -> CreateResult.TokenRejected
        code == 429 -> CreateResult.LimitReached
        isLimitBody(body) -> CreateResult.LimitReached
        else -> CreateResult.HttpError(code)
    }

    fun normalizeToken(raw: String): String {
        val trimmed = raw.trim()
        return if (trimmed.startsWith("bearer ", ignoreCase = true)) {
            trimmed.substring(7).trim()
        } else {
            trimmed
        }
    }

    // ------------------------------------------------------------ phone sign-in

    /** "Name@duck.com " -> "name" (the personal Duck Address username). */
    fun normalizeDuckUsername(raw: String): String {
        var s = raw.trim().lowercase(Locale.ROOT)
        if (s.startsWith("mailto:")) s = s.removePrefix("mailto:").substringBefore('?')
        if (s.endsWith("@duck.com")) s = s.dropLast("@duck.com".length)
        return s.trim()
    }

    fun isValidDuckUsername(u: String): Boolean = u.matches(Regex("^[a-z0-9]{3,30}$"))

    /** Accepts "word-word-word-word", "word word word word", or a pasted sign-in link. */
    fun parseLoginInput(raw: String, fallbackUser: String): LoginInput? {
        val s = raw.trim()
        if (s.isEmpty()) return null
        var user = fallbackUser
        var otpPart = s
        val otpMatch = Regex("[?&]otp=([^&#\\s]+)").find(s)
        if (otpMatch != null) {
            val userMatch = Regex("[?&]user=([^&#\\s]+)").find(s)
            if (userMatch != null) {
                val fromLink = normalizeDuckUsername(decode(userMatch.groupValues[1]))
                if (isValidDuckUsername(fromLink)) user = fromLink
            }
            otpPart = decode(otpMatch.groupValues[1])
        } else if (s.startsWith("http://", true) || s.startsWith("https://", true) ||
            s.contains("duckduckgo.com/")
        ) {
            return null
        }
        val passphrase = normalizePassphrase(otpPart) ?: return null
        if (!isValidDuckUsername(user)) return null
        return LoginInput(user, passphrase)
    }

    private fun normalizePassphrase(raw: String): String? {
        var s = raw.trim().lowercase(Locale.ROOT)
        s = s.trim { it == '"' || it == '\'' || it == '“' || it == '”' }
        s = s.replace(Regex("[\\s\\u00A0]+"), "-")
        s = s.replace(Regex("-+"), "-").trim('-')
        if (s.isEmpty() || s.length > 128) return null
        if (!s.matches(Regex("^[a-z0-9'-]+$"))) return null
        return s
    }

    private fun encode(v: String): String = URLEncoder.encode(v, "UTF-8").replace("+", "%20")

    private fun decode(v: String): String = runCatching { URLDecoder.decode(v, "UTF-8") }.getOrDefault(v)

    /**
     * Asks DuckDuckGo to email a one-time passphrase to the inbox behind [username]@duck.com.
     * Same call the official web app makes from duckduckgo.com/email/login.
     */
    fun requestLoginEmail(username: String): AuthResult {
        val u = normalizeDuckUsername(username)
        if (!isValidDuckUsername(u)) return AuthResult.InvalidUsername
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL("$AUTH_BASE/loginlink?user=${encode(u)}").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                instanceFollowRedirects = false
                useCaches = false
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", AUTH_USER_AGENT)
            }
            val code = conn.responseCode
            val body = readBody(conn, code)
            mapLoginLinkResponse(code, body)
        } catch (e: IOException) {
            AuthResult.NetworkError
        } catch (e: Exception) {
            AuthResult.Unexpected
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    fun mapLoginLinkResponse(code: Int, body: String): AuthResult = when {
        code in 200..299 -> AuthResult.EmailSent
        code == 400 || code == 404 -> AuthResult.InvalidUsername
        code == 401 -> if (looksLikeAnomaly(body)) AuthResult.ExtraVerification else AuthResult.InvalidUsername
        code == 429 -> AuthResult.RateLimited
        body.contains("unrecognized_username", ignoreCase = true) ||
            body.contains("invalid_username", ignoreCase = true) -> AuthResult.InvalidUsername
        else -> AuthResult.HttpError(code)
    }

    /**
     * Exchanges the emailed one-time passphrase for a login token, then reads the Email
     * Protection access token from the dashboard. Nothing is created or changed remotely.
     */
    fun loginWithPassphrase(username: String, passphrase: String): AuthResult {
        val u = normalizeDuckUsername(username)
        if (!isValidDuckUsername(u)) return AuthResult.InvalidUsername
        val otp = normalizePassphrase(passphrase) ?: return AuthResult.InvalidPassphrase
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL("$AUTH_BASE/login?otp=${encode(otp)}&user=${encode(u)}").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                instanceFollowRedirects = false
                useCaches = false
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", AUTH_USER_AGENT)
            }
            val code = conn.responseCode
            val body = readBody(conn, code)
            when {
                code in 200..299 -> {
                    val otToken = parseLoginToken(body)
                    if (otToken == null) AuthResult.Unexpected else fetchAccessToken(otToken)
                }
                code == 400 -> AuthResult.InvalidPassphrase
                // Invalid/expired passphrases come back as 401 {"error":"invalid_login_credentials"}.
                // A 401 carrying a captcha/anomaly challenge is DuckDuckGo's extra-verification flow.
                code == 401 -> if (looksLikeAnomaly(body)) AuthResult.ExtraVerification else AuthResult.InvalidPassphrase
                code == 429 -> AuthResult.RateLimited
                else -> AuthResult.HttpError(code)
            }
        } catch (e: IOException) {
            AuthResult.NetworkError
        } catch (e: Exception) {
            AuthResult.Unexpected
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    private fun fetchAccessToken(loginToken: String): AuthResult {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(DASHBOARD).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                instanceFollowRedirects = false
                useCaches = false
                setRequestProperty("Authorization", "Bearer $loginToken")
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", AUTH_USER_AGENT)
            }
            val code = conn.responseCode
            val body = readBody(conn, code)
            when {
                code in 200..299 -> {
                    val token = parseDashboardAccessToken(body)
                    if (token == null) AuthResult.Unexpected else AuthResult.Success(token)
                }
                code == 401 && looksLikeAnomaly(body) -> AuthResult.ExtraVerification
                code == 403 -> AuthResult.ExtraVerification
                code == 429 -> AuthResult.RateLimited
                else -> AuthResult.HttpError(code)
            }
        } catch (e: IOException) {
            AuthResult.NetworkError
        } catch (e: Exception) {
            AuthResult.Unexpected
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    fun createAlias(token: String): CreateResult {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(BASE).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                instanceFollowRedirects = false
                useCaches = false
                setRequestProperty("Authorization", "Bearer $token")
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", USER_AGENT)
                doOutput = true
                setFixedLengthStreamingMode(0)
            }
            conn.outputStream.use { /* empty body */ }
            val code = conn.responseCode
            val body = readBody(conn, code)
            mapCreateResponse(code, body)
        } catch (e: IOException) {
            CreateResult.NetworkError
        } catch (e: Exception) {
            CreateResult.Unexpected
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    /**
     * Non-destructive token check: reads the activation status for a dummy address.
     * 401/403 means the token is rejected; any other HTTP response means authentication passed.
     */
    fun checkToken(token: String): CheckResult {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL("$BASE?address=duckmail-connection-check").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                instanceFollowRedirects = false
                useCaches = false
                setRequestProperty("Authorization", "Bearer $token")
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", USER_AGENT)
            }
            val code = conn.responseCode
            when {
                code == 401 || code == 403 -> CheckResult.Rejected
                code == 429 -> CheckResult.RateLimited
                code in 200..299 || code == 400 || code == 404 -> CheckResult.Valid
                else -> CheckResult.HttpError(code)
            }
        } catch (e: IOException) {
            CheckResult.NetworkError
        } catch (e: Exception) {
            CheckResult.HttpError(-1)
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    private fun readBody(conn: HttpURLConnection, code: Int): String {
        return runCatching {
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
        }.getOrDefault("")
    }
}
