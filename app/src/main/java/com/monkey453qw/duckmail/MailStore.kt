package com.monkey453qw.duckmail

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Local-only mailbox configuration and cached messages. Scoped by token pool id so
 * different DuckDuckGo accounts never share cached mail. Nothing is uploaded anywhere.
 */
class MailStore(context: Context) {
    private val sp = context.applicationContext.getSharedPreferences("duckmail_mail", Context.MODE_PRIVATE)

    fun loadConfig(poolId: String): MailboxConfig {
        val raw = sp.getString("config.$poolId", null) ?: return MailboxConfig()
        return runCatching {
            val o = JSONObject(raw)
            MailboxConfig(
                provider = o.optString("provider", "gmail"),
                host = o.optString("host", ""),
                port = o.optInt("port", 993),
                security = o.optString("security", "TLS"),
                username = o.optString("username", ""),
                enabled = o.optBoolean("enabled", true),
                showOtpInList = o.optBoolean("showOtpInList", true),
                retentionDays = o.optInt("retentionDays", 7).coerceIn(1, 90),
                cooldownHours = o.optInt("cooldownHours", 24).coerceIn(1, 72),
                autoCaptureAliases = o.optBoolean("autoCaptureAliases", true),
                selectedAliases = o.optJSONArray("selectedAliases").toStringList(),
                knownAliases = o.optJSONArray("knownAliases").toStringList(),
                folders = o.optJSONArray("folders").toStringList().ifEmpty { listOf("INBOX") },
                customFolder = o.optString("customFolder", ""),
                wizardDone = o.optBoolean("wizardDone", false),
            )
        }.getOrDefault(MailboxConfig())
    }

    fun saveConfig(poolId: String, cfg: MailboxConfig): Boolean {
        val o = JSONObject()
            .put("provider", cfg.provider)
            .put("host", cfg.host)
            .put("port", cfg.port)
            .put("security", cfg.security)
            .put("username", cfg.username)
            .put("enabled", cfg.enabled)
            .put("showOtpInList", cfg.showOtpInList)
            .put("retentionDays", cfg.retentionDays)
            .put("cooldownHours", cfg.cooldownHours)
            .put("autoCaptureAliases", cfg.autoCaptureAliases)
            .put("selectedAliases", JSONArray(cfg.selectedAliases))
            .put("knownAliases", JSONArray(cfg.knownAliases))
            .put("folders", JSONArray(cfg.folders))
            .put("customFolder", cfg.customFolder)
            .put("wizardDone", cfg.wizardDone)
        return runCatching { sp.edit().putString("config.$poolId", o.toString()).commit() }.getOrDefault(false)
    }

    fun loadMails(poolId: String): MutableList<MailMessage> {
        val out = ArrayList<MailMessage>()
        val raw = sp.getString("mails.$poolId", null) ?: return out
        runCatching {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id", "")
                if (id.isBlank()) continue
                val attachments = ArrayList<MailAttachment>()
                val aa = o.optJSONArray("attachments")
                if (aa != null) {
                    for (j in 0 until aa.length()) {
                        val a = aa.optJSONObject(j) ?: continue
                        attachments.add(
                            MailAttachment(
                                partId = a.optString("partId", "1"),
                                name = a.optString("name", "attachment"),
                                mime = a.optString("mime", "application/octet-stream"),
                                sizeBytes = a.optInt("sizeBytes", 0),
                            ),
                        )
                    }
                }
                out.add(
                    MailMessage(
                        id = id,
                        folder = o.optString("folder", "INBOX"),
                        uidValidity = o.optLong("uidValidity", 0L),
                        uid = o.optLong("uid", 0L),
                        alias = o.optString("alias", ""),
                        senderName = o.optString("senderName", ""),
                        senderEmail = o.optString("senderEmail", ""),
                        subject = o.optString("subject", ""),
                        preview = o.optString("preview", ""),
                        body = o.optString("body", ""),
                        bodyIsHtml = o.optBoolean("bodyIsHtml", false),
                        receivedAt = o.optLong("receivedAt", 0L),
                        messageId = o.optString("messageId", ""),
                        unread = o.optBoolean("unread", false),
                        kept = o.optBoolean("kept", false),
                        expiresAt = o.optLong("expiresAt", 0L),
                        attachments = attachments,
                        remoteImages = o.optBoolean("remoteImages", false),
                        colorIndex = o.optInt("colorIndex", 0),
                    ),
                )
            }
        }
        return out
    }

    fun saveMails(poolId: String, mails: List<MailMessage>): Boolean {
        val arr = JSONArray()
        for (m in mails) {
            val aArr = JSONArray()
            for (a in m.attachments) {
                aArr.put(
                    JSONObject()
                        .put("partId", a.partId)
                        .put("name", a.name)
                        .put("mime", a.mime)
                        .put("sizeBytes", a.sizeBytes),
                )
            }
            arr.put(
                JSONObject()
                    .put("id", m.id)
                    .put("folder", m.folder)
                    .put("uidValidity", m.uidValidity)
                    .put("uid", m.uid)
                    .put("alias", m.alias)
                    .put("senderName", m.senderName)
                    .put("senderEmail", m.senderEmail)
                    .put("subject", m.subject)
                    .put("preview", m.preview)
                    .put("body", m.body)
                    .put("bodyIsHtml", m.bodyIsHtml)
                    .put("receivedAt", m.receivedAt)
                    .put("messageId", m.messageId)
                    .put("unread", m.unread)
                    .put("kept", m.kept)
                    .put("expiresAt", m.expiresAt)
                    .put("attachments", aArr)
                    .put("remoteImages", m.remoteImages)
                    .put("colorIndex", m.colorIndex),
            )
        }
        return runCatching { sp.edit().putString("mails.$poolId", arr.toString()).commit() }.getOrDefault(false)
    }

    fun clearMails(poolId: String): Boolean =
        runCatching { sp.edit().remove("mails.$poolId").commit() }.getOrDefault(false)

    fun lastUid(poolId: String, folder: String, uidValidity: Long): Long =
        sp.getLong("lastUid.$poolId.$folder.$uidValidity", 0L)

    fun setLastUid(poolId: String, folder: String, uidValidity: Long, uid: Long) {
        sp.edit().putLong("lastUid.$poolId.$folder.$uidValidity", uid).apply()
    }

    private fun clearScanStateInto(editor: android.content.SharedPreferences.Editor, poolId: String) {
        val prefix = "lastUid.$poolId."
        sp.all.keys.filter { it.startsWith(prefix) }.forEach { editor.remove(it) }
    }

    fun clearScanState(poolId: String) {
        val editor = sp.edit()
        clearScanStateInto(editor, poolId)
        editor.apply()
    }

    fun clearAllForPool(poolId: String): Boolean =
        runCatching {
            val editor = sp.edit()
                .remove("mails.$poolId")
                .remove("config.$poolId")
                .remove("syncAt.$poolId")
                .remove("syncStatus.$poolId")
            clearScanStateInto(editor, poolId)
            editor.commit()
        }.getOrDefault(false)

    fun lastSyncAt(poolId: String): Long = sp.getLong("syncAt.$poolId", 0L)

    fun setLastSyncAt(poolId: String, at: Long) {
        sp.edit().putLong("syncAt.$poolId", at).apply()
    }

    fun lastSyncStatus(poolId: String): String = sp.getString("syncStatus.$poolId", "") ?: ""

    fun setLastSyncStatus(poolId: String, status: String) {
        sp.edit().putString("syncStatus.$poolId", status).apply()
    }

    private fun JSONArray?.toStringList(): List<String> {
        if (this == null) return emptyList()
        val out = ArrayList<String>()
        for (i in 0 until length()) {
            val v = optString(i, "").trim()
            if (v.isNotEmpty() && v !in out) out.add(v)
        }
        return out
    }
}

/**
 * Encrypts the IMAP app password with an Android Keystore AES-256-GCM key. The key never
 * leaves the keystore; only IV + ciphertext are kept in private SharedPreferences.
 */
class MailCredentialStore(context: Context) {
    private val sp = context.applicationContext.getSharedPreferences("duckmail_mail_secure", Context.MODE_PRIVATE)
    private val cache = HashMap<String, MailCredentials?>()
    private val loaded = HashSet<String>()

    @Synchronized
    fun load(poolId: String): MailCredentials? {
        if (poolId in loaded) return cache[poolId]
        loaded.add(poolId)
        val key = keyFor(poolId)
        val stored = sp.getString(key, null)
        val parsed = if (stored == null) null else runCatching { parse(decrypt(stored)) }.getOrNull()
        cache[poolId] = parsed
        if (stored != null && parsed == null) sp.edit().remove(key).apply()
        return parsed
    }

    @Synchronized
    fun save(poolId: String, creds: MailCredentials): Boolean {
        return try {
            val json = JSONObject()
                .put("host", creds.host)
                .put("port", creds.port)
                .put("security", creds.security)
                .put("username", creds.username)
                .put("password", creds.password)
                .toString()
            val enc = encrypt(json)
            val ok = sp.edit().putString(keyFor(poolId), enc).commit()
            if (ok) {
                cache[poolId] = creds
                loaded.add(poolId)
            }
            ok
        } catch (e: Exception) {
            false
        }
    }

    @Synchronized
    fun clear(poolId: String): Boolean {
        val ok = runCatching { sp.edit().remove(keyFor(poolId)).commit() }.getOrDefault(false)
        if (ok) {
            cache[poolId] = null
            loaded.add(poolId)
        }
        return ok
    }

    private fun keyFor(poolId: String): String = KEY_PREFIX + poolId

    private fun parse(raw: String): MailCredentials? = runCatching {
        val o = JSONObject(raw)
        val host = o.optString("host", "")
        val user = o.optString("username", "")
        val pass = o.optString("password", "")
        if (host.isBlank() || user.isBlank() || pass.isEmpty()) return@runCatching null
        MailCredentials(
            host = host,
            port = o.optInt("port", 993).coerceIn(1, 65535),
            security = o.optString("security", "TLS"),
            username = user,
            password = pass,
        )
    }.getOrNull()

    private fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val ct = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(ct, Base64.NO_WRAP)
    }

    private fun decrypt(stored: String): String {
        val parts = stored.split(":")
        require(parts.size == 2) { "malformed ciphertext" }
        val iv = Base64.decode(parts[0], Base64.NO_WRAP)
        val ct = Base64.decode(parts[1], Base64.NO_WRAP)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
        return String(cipher.doFinal(ct), Charsets.UTF_8)
    }

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = (ks.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.secretKey
        if (existing != null) return existing
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build(),
        )
        return generator.generateKey()
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "duckmail_mailbox_key"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val KEY_PREFIX = "mail_credentials."
    }
}
