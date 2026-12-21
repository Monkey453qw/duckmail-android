package com.monkey453qw.duckmail

import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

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

/**
 * Direct calls to the same internal endpoint DuckDuckGo's own clients use:
 * POST https://quack.duckduckgo.com/api/email/addresses  (Authorization: Bearer <token>)
 * The caller's own token is the only credential; nothing is proxied or shared.
 */
object DuckApi {
    private const val BASE = "https://quack.duckduckgo.com/api/email/addresses"
    private const val USER_AGENT = "DuckMail/1.0 (Android)"
    private const val TIMEOUT_MS = 15_000

    fun normalizeToken(raw: String): String {
        val trimmed = raw.trim()
        return if (trimmed.startsWith("bearer ", ignoreCase = true)) {
            trimmed.substring(7).trim()
        } else {
            trimmed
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
            when {
                code in 200..299 -> {
                    val prefix = runCatching { JSONObject(body).optString("address", "") }.getOrDefault("")
                    if (prefix.isBlank()) {
                        CreateResult.Unexpected
                    } else {
                        CreateResult.Success("$prefix@duck.com")
                    }
                }
                code == 401 || code == 403 -> CreateResult.TokenRejected
                code == 429 -> CreateResult.LimitReached
                body.contains("max_number_of_addresses_reached", ignoreCase = true) ||
                    body.contains("maximum of 30", ignoreCase = true) -> CreateResult.LimitReached
                else -> CreateResult.HttpError(code)
            }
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
