package com.monkey453qw.duckmail

import android.app.Application
import android.content.Context
import android.os.Handler
import android.os.Looper
import java.util.UUID
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Application-scoped singletons. Network operations and durable state live here, not in an
 * Activity, so rotation or Activity recreation never cancels a request or loses its outcome.
 */
class DuckMailApp : Application() {
    lateinit var graph: AppGraph
        private set

    override fun onCreate() {
        super.onCreate()
        NetProxyConfig.init(this)
        graph = AppGraph(this)
    }
}

class AppGraph(context: Context) {
    val appContext: Context = context.applicationContext
    val prefs = Prefs(appContext)
    val store = AddressStore(appContext)
    val tokenStore = TokenStore(appContext)
    val mailStore = MailStore(appContext)
    val mailCredentials = MailCredentialStore(appContext)
    val main = Handler(Looper.getMainLooper())
    val io: ExecutorService = Executors.newSingleThreadExecutor()
    val authIo: ExecutorService = Executors.newSingleThreadExecutor()
    val updateIo: ExecutorService = Executors.newSingleThreadExecutor()
    val mailIo: ExecutorService = Executors.newSingleThreadExecutor()
    val creation = CreationManager(this)
    val auth = AuthManager(this)
    val updater = Updater(this)
    val mailbox = MailboxManager(this)
    @Volatile var splashShown: Boolean = false
}

data class CreationOutcome(
    val tokenUsed: String,
    val poolId: String,
    val result: CreateResult,
    val entry: AliasEntry? = null,
    val persisted: Boolean = true,
)

/**
 * Owns the one in-flight address creation. The POST is never retried automatically and the
 * successful result (address + usage) is persisted here before any Activity sees it. If the
 * Activity that started the request is gone, the outcome is kept until the next Activity attaches.
 */
class CreationManager(private val graph: AppGraph) {
    private val lock = Any()

    @Volatile
    private var inFlight = false
    private var listener: ((CreationOutcome) -> Unit)? = null
    private var undelivered: CreationOutcome? = null

    val isInFlight: Boolean get() = inFlight

    fun attach(l: (CreationOutcome) -> Unit) {
        val pending: CreationOutcome?
        synchronized(lock) {
            listener = l
            pending = undelivered
            undelivered = null
        }
        if (pending != null) graph.main.post { l(pending) }
    }

    fun detach(l: (CreationOutcome) -> Unit) {
        synchronized(lock) { if (listener === l) listener = null }
    }

    /** Called by a dying Activity's listener: keep the outcome for the next Activity. */
    fun requeue(outcome: CreationOutcome) {
        synchronized(lock) { undelivered = outcome }
    }

    private fun dispatch(outcome: CreationOutcome) {
        graph.main.post {
            val l = synchronized(lock) { listener }
            if (l != null) {
                l(outcome)
            } else {
                synchronized(lock) { undelivered = outcome }
            }
        }
    }

    fun submit(token: String, poolId: String): Boolean {
        synchronized(lock) {
            if (inFlight) return false
            inFlight = true
        }
        graph.io.execute {
            val res = try {
                DuckApi.createAlias(token)
            } catch (e: Exception) {
                CreateResult.Unexpected
            }
            var entry: AliasEntry? = null
            var persisted = true
            if (res is CreateResult.Success) {
                entry = AliasEntry(
                    UUID.randomUUID().toString(), res.address, "", System.currentTimeMillis(), 0, false,
                )
                val list = graph.store.loadEntries(poolId)
                list.add(0, entry)
                val entriesSaved = graph.store.saveEntries(poolId, list)
                val usageSaved = graph.store.addUsage(poolId)
                if (usageSaved) graph.store.clearServerLimit(poolId)
                persisted = entriesSaved && usageSaved
            } else if (res is CreateResult.LimitReached) {
                graph.store.setServerLimitDay(poolId, graph.store.dayKey())
            }
            val outcome = CreationOutcome(token, poolId, res, entry, persisted)
            inFlight = false
            val hasListener = synchronized(lock) {
                if (listener == null) undelivered = outcome
                listener != null
            }
            if (hasListener) dispatch(outcome)
        }
        return true
    }
}

sealed class TokenSaveResult {
    abstract val token: String
    data class Saved(override val token: String) : TokenSaveResult()
    data class Rejected(override val token: String) : TokenSaveResult()
    data class Unverified(override val token: String, val reason: String) : TokenSaveResult()
    data class StoreFailed(override val token: String) : TokenSaveResult()
    data class Busy(override val token: String) : TokenSaveResult()
}

/**
 * Verifies a candidate token (non-destructive GET) BEFORE persisting it. A rejected token is
 * never written, so an existing working token keeps working. Only a verified token replaces
 * the stored one, and only after the encrypted commit succeeds. Results are delivered through
 * an attach/detach listener so a recreated Activity still receives them.
 */
class AuthManager(private val graph: AppGraph) {
    private val lock = Any()

    @Volatile
    private var busy = false
    private var listener: ((TokenSaveResult) -> Unit)? = null
    private var undelivered: TokenSaveResult? = null

    val isBusy: Boolean get() = busy

    fun attach(l: (TokenSaveResult) -> Unit) {
        val pending: TokenSaveResult?
        synchronized(lock) {
            listener = l
            pending = undelivered
            undelivered = null
        }
        if (pending != null) graph.main.post { l(pending) }
    }

    fun detach(l: (TokenSaveResult) -> Unit) {
        synchronized(lock) { if (listener === l) listener = null }
    }

    fun requeue(result: TokenSaveResult) {
        synchronized(lock) { undelivered = result }
    }

    private fun postResult(result: TokenSaveResult) {
        graph.main.post {
            val l = synchronized(lock) { listener }
            if (l != null) {
                l(result)
            } else {
                synchronized(lock) { undelivered = result }
            }
        }
    }

    fun verifyAndSave(rawToken: String) {
        val tok = DuckApi.normalizeToken(rawToken)
        synchronized(lock) {
            if (busy) {
                postResult(TokenSaveResult.Busy(tok))
                return
            }
            busy = true
        }
        graph.authIo.execute {
            val res = try {
                DuckApi.checkToken(tok)
            } catch (e: Exception) {
                CheckResult.HttpError(-1)
            }
            val out: TokenSaveResult = when (res) {
                CheckResult.Valid ->
                    if (graph.tokenStore.save(tok)) TokenSaveResult.Saved(tok) else TokenSaveResult.StoreFailed(tok)
                CheckResult.Rejected -> TokenSaveResult.Rejected(tok)
                CheckResult.RateLimited -> TokenSaveResult.Unverified(tok, "DuckDuckGo is rate-limiting right now")
                CheckResult.NetworkError -> TokenSaveResult.Unverified(tok, "couldn't reach DuckDuckGo")
                is CheckResult.HttpError -> TokenSaveResult.Unverified(tok, "verification returned HTTP ${res.code}")
            }
            busy = false
            postResult(out)
        }
    }

    /** Explicit user choice when verification was impossible (e.g. offline). */
    fun saveUnverified(rawToken: String): Boolean {
        val tok = DuckApi.normalizeToken(rawToken)
        return tok.isNotEmpty() && graph.tokenStore.save(tok)
    }
}
