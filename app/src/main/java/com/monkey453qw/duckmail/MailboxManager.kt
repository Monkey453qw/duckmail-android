package com.monkey453qw.duckmail

import java.time.LocalDate
import kotlin.math.ceil

sealed class MailSyncState {
    data object Idle : MailSyncState()
    data object Syncing : MailSyncState()
    data class Success(
        val newCount: Int,
        val total: Int,
        val warnings: List<String>,
        val at: Long,
    ) : MailSyncState()

    data class Error(
        val message: String,
        val authFailed: Boolean = false,
    ) : MailSyncState()
}

data class ConnectionTestResult(val ok: Boolean, val message: String)

/**
 * App-scoped read-only IMAP sync. Connects directly from the phone using the user's own
 * IMAP app password (encrypted at rest), opens folders with EXAMINE only, fetches with
 * BODY.PEEK and caches matching messages locally. Server mail is never changed.
 */
class MailboxManager(private val graph: AppGraph) {
    private val lock = Any()
    @Volatile
    var syncing: Boolean = false
        private set
    private var listener: ((MailSyncState) -> Unit)? = null
    private var lastState: MailSyncState = MailSyncState.Idle

    fun attach(l: (MailSyncState) -> Unit) {
        val deliver: MailSyncState?
        synchronized(lock) {
            listener = l
            deliver = lastState.takeIf { it !is MailSyncState.Idle }
        }
        if (deliver != null) graph.main.post { l(deliver) }
    }

    fun detach(l: (MailSyncState) -> Unit) {
        synchronized(lock) { if (listener === l) listener = null }
    }

    private fun notifyState(state: MailSyncState) {
        synchronized(lock) { lastState = state }
        graph.main.post {
            val l = synchronized(lock) { listener }
            if (l != null) l(state)
        }
    }

    fun testConnection(
        poolId: String,
        creds: MailCredentials,
        proxyRaw: String? = null,
        callback: (ConnectionTestResult) -> Unit,
    ) {
        graph.mailIo.execute {
            val proxy = NetProxyConfig.resolve(proxyRaw)
            val client = ImapClient(creds.toImapConfig().copy(proxy = proxy))
            val result = try {
                client.connectAndLogin()
                val info = client.examine("INBOX")
                runCatching { client.logout() }
                val route = if (proxy != null) " via HTTP proxy ${proxy.label}" else ""
                ConnectionTestResult(
                    true,
                    "Connected read-only to ${creds.host}$route · ${info.exists} message(s) in INBOX",
                )
            } catch (e: ImapException) {
                client.close()
                ConnectionTestResult(false, friendlyImapError(e, creds.host))
            } catch (e: Exception) {
                client.close()
                ConnectionTestResult(false, "Connection failed: ${e.message ?: "unexpected error"}")
            }
            graph.main.post { callback(result) }
        }
    }

    fun sync(poolId: String) {
        synchronized(lock) {
            if (syncing) return
            syncing = true
        }
        notifyState(MailSyncState.Syncing)
        graph.mailIo.execute {
            val state = runCatching { doSync(poolId) }.getOrElse { e ->
                MailSyncState.Error("Sync failed: ${e.message ?: "unexpected error"}")
            }
            val at = System.currentTimeMillis()
            if (state is MailSyncState.Success || state is MailSyncState.Error) {
                graph.mailStore.setLastSyncAt(poolId, at)
                graph.mailStore.setLastSyncStatus(
                    poolId,
                    when (state) {
                        is MailSyncState.Success -> "Synced · ${state.newCount} new · ${state.total} cached"
                        is MailSyncState.Error -> state.message
                        else -> ""
                    },
                )
            }
            syncing = false
            notifyState(state)
        }
    }

    private fun doSync(poolId: String): MailSyncState {
        val store = graph.mailStore
        val creds = graph.mailCredentials.load(poolId)
            ?: return MailSyncState.Error("Connect your IMAP inbox in Mail settings first.")
        var cfg = store.loadConfig(poolId)
        if (!cfg.enabled) return MailSyncState.Error("Mail capture is paused in Mail settings.")
        if (cfg.host.isBlank() || cfg.username.isBlank()) {
            return MailSyncState.Error("Finish mailbox setup to connect your inbox.")
        }

        val entries = graph.store.loadEntries(poolId)
        val addresses = entries.map { it.address }
        if (addresses.isEmpty()) {
            return MailSyncState.Error("No @duck.com aliases yet. Create or add one on the main screen first.")
        }
        val known = cfg.knownAliases.toSet()
        val newAddrs = addresses.filter { it !in known }
        if (newAddrs.isNotEmpty()) {
            val selected = cfg.selectedAliases.toMutableList()
            if (cfg.autoCaptureAliases) {
                for (a in newAddrs) if (a !in selected) selected.add(a)
            }
            cfg = cfg.copy(knownAliases = addresses, selectedAliases = selected)
            store.saveConfig(poolId, cfg)
        }
        val selectedSet = cfg.selectedAliases.toSet()
        val aliases = addresses.filter { it in selectedSet }
        if (aliases.isEmpty()) {
            return MailSyncState.Error("No aliases selected. Pick aliases in Mail settings.")
        }

        val client = ImapClient(creds.toImapConfig().copy(proxy = NetProxyConfig.active()))
        return try {
            client.connectAndLogin()
            val existing = store.loadMails(poolId).associateBy { it.id }.toMutableMap()
            val now = System.currentTimeMillis()
            val searchDays = (cfg.retentionDays + ceil(cfg.cooldownHours / 24.0).toInt() + 1).coerceAtLeast(1)
            val since = LocalDate.now().minusDays(searchDays.toLong())
            var newCount = 0
            val warnings = ArrayList<String>()

            for (folder in cfg.resolvedFolders()) {
                val info = try {
                    client.examine(folder)
                } catch (e: ImapException) {
                    if (isFatal(e)) throw e
                    warnings.add("Skipped folder $folder")
                    continue
                }
                if (info.uidValidity != 0L) {
                    existing.entries.removeAll { (_, m) ->
                        m.folder == folder && m.uidValidity != info.uidValidity
                    }
                }
                val uids = try {
                    client.searchSince(since)
                } catch (e: ImapException) {
                    if (isFatal(e)) throw e
                    warnings.add("Search failed in $folder")
                    continue
                }
                val lastUid = store.lastUid(poolId, folder, info.uidValidity)
                val knownUids = existing.values.filter {
                    it.folder == folder && it.uidValidity == info.uidValidity
                }.map { it.uid }.toSet()
                val need = uids.filter { it > lastUid && it !in knownUids }.sorted()
                if (need.isEmpty()) continue

                for (chunk in need.chunked(40)) {
                    val headers = try {
                        client.fetchHeaders(chunk)
                    } catch (e: ImapException) {
                        if (isFatal(e)) throw e
                        warnings.add("Header fetch failed in $folder")
                        break
                    }
                    var maxUid = lastUid
                    for (uid in chunk) {
                        val headerBytes = headers[uid] ?: continue
                        val raw = MimeParser.parseHeadersOnly(headerBytes)
                        val alias = MimeParser.matchAlias(raw, aliases)
                        if (alias == null) {
                            maxUid = maxOf(maxUid, uid)
                            continue
                        }
                        val full = try {
                            client.fetchFull(uid)
                        } catch (e: ImapException) {
                            if (isFatal(e)) throw e
                            warnings.add("Skipped message $uid in $folder")
                            maxUid = maxOf(maxUid, uid)
                            continue
                        }
                        val parsed = MimeParser.parseMessage(full)
                        val msg = buildMailMessage(parsed, alias, folder, info.uidValidity, uid, cfg, now)
                        val duplicate = if (msg.messageId.isNotBlank()) {
                            existing.values.firstOrNull { other ->
                                other.messageId == msg.messageId &&
                                    mailExpiryState(other, cfg, now) != MailExpiry.EXPIRED
                            }
                        } else {
                            null
                        }
                        if (duplicate != null) {
                            // Same message seen in another folder (e.g. INBOX and All Mail); keep one copy.
                            maxUid = maxOf(maxUid, uid)
                            continue
                        }
                        existing[msg.id] = msg
                        newCount++
                        maxUid = maxOf(maxUid, uid)
                    }
                    if (maxUid > lastUid) store.setLastUid(poolId, folder, info.uidValidity, maxUid)
                }
            }
            runCatching { client.logout() }

            val kept = existing.values.filter { mailExpiryState(it, cfg, now) != MailExpiry.EXPIRED }
                .sortedByDescending { it.receivedAt }
            val saved = store.saveMails(poolId, kept)
            if (!saved) {
                return MailSyncState.Error("Fetched ${kept.size} messages but couldn't save them to this phone.")
            }
            MailSyncState.Success(newCount, kept.size, warnings, System.currentTimeMillis())
        } catch (e: ImapException) {
            if (e.kind == ImapException.Kind.AUTH) {
                MailSyncState.Error("IMAP sign-in failed — check your app password in Mail settings.", authFailed = true)
            } else if (e.kind == ImapException.Kind.NETWORK || e.kind == ImapException.Kind.TLS) {
                MailSyncState.Error(friendlyImapError(e, creds.host))
            } else {
                MailSyncState.Error("Mail server error: ${e.message ?: "request failed"}")
            }
        } finally {
            client.close()
        }
    }

    private fun isFatal(e: ImapException): Boolean =
        e.kind == ImapException.Kind.AUTH || e.kind == ImapException.Kind.NETWORK ||
            e.kind == ImapException.Kind.TLS || e.kind == ImapException.Kind.PROTOCOL

    private fun friendlyImapError(e: ImapException, host: String): String = when (e.kind) {
        ImapException.Kind.AUTH -> "IMAP sign-in failed — check your username and app password."
        ImapException.Kind.NETWORK -> {
            val detail = e.message.orEmpty()
            if (detail.contains("proxy", ignoreCase = true)) {
                "Couldn't reach $host. $detail. Check your connection and server details."
            } else {
                "Couldn't reach $host. Check your connection and server details."
            }
        }
        ImapException.Kind.TLS -> "Secure connection to $host failed. Check the port and TLS / STARTTLS setting."
        ImapException.Kind.PROTOCOL -> "Unexpected response from $host: ${e.message}"
        ImapException.Kind.SERVER -> "Mail server error: ${e.message}"
    }
}
