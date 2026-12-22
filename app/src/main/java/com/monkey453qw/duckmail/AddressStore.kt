package com.monkey453qw.duckmail

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

data class AliasEntry(
    val id: String,
    val address: String,
    val note: String,
    val createdAt: Long,
    val copies: Int,
    val pinned: Boolean,
)

/**
 * Per-token ("pool") local storage. Every token hashes to an opaque pool id, so different
 * accounts never share an address list, a daily usage ledger, or a limit lock state on the
 * same device. The raw token is never used as a storage key.
 */
class AddressStore(context: Context) {
    private val sp = context.applicationContext.getSharedPreferences("duckmail_pools", Context.MODE_PRIVATE)

    fun poolIdFor(token: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(token.toByteArray(Charsets.UTF_8))
        val sb = StringBuilder()
        for (i in 0 until 8) {
            sb.append((digest[i].toInt() and 0xff).toString(16).padStart(2, '0'))
        }
        return sb.toString()
    }

    fun loadEntries(poolId: String): MutableList<AliasEntry> {
        val list = mutableListOf<AliasEntry>()
        val raw = sp.getString(keyEntries(poolId), null) ?: return list
        runCatching {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val address = o.optString("address", "")
                if (address.isBlank()) continue
                list.add(
                    AliasEntry(
                        id = o.optString("id", "a${i}"),
                        address = address,
                        note = o.optString("note", ""),
                        createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                        copies = o.optInt("copies", 0),
                        pinned = o.optBoolean("pinned", false),
                    ),
                )
            }
        }
        return list
    }

    /** Synchronously persists the list. Returns false if the write could not be committed. */
    fun saveEntries(poolId: String, entries: List<AliasEntry>): Boolean {
        val arr = JSONArray()
        entries.forEach { e ->
            arr.put(
                JSONObject()
                    .put("id", e.id)
                    .put("address", e.address)
                    .put("note", e.note)
                    .put("createdAt", e.createdAt)
                    .put("copies", e.copies)
                    .put("pinned", e.pinned),
            )
        }
        return runCatching {
            sp.edit().putString(keyEntries(poolId), arr.toString()).commit()
        }.getOrDefault(false)
    }

    // --- Daily usage ledger (independent from the address history) ---

    internal fun loadUsage(poolId: String): MutableList<Long> {
        val list = mutableListOf<Long>()
        val raw = sp.getString(keyUsage(poolId), null) ?: return list
        runCatching {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val ts = arr.optLong(i, 0L)
                if (ts > 0L) list.add(ts)
            }
        }
        return list
    }

    private fun saveUsage(poolId: String, timestamps: List<Long>): Boolean {
        val arr = JSONArray()
        timestamps.forEach { arr.put(it) }
        return runCatching {
            sp.edit().putString(keyUsage(poolId), arr.toString()).commit()
        }.getOrDefault(false)
    }

    /** Records a successful creation. Failed attempts must never call this. */
    fun addUsage(poolId: String, timestamp: Long = System.currentTimeMillis()): Boolean {
        val cutoff = timestamp - 48L * 60L * 60L * 1000L
        val list = loadUsage(poolId).filter { it > cutoff }.toMutableList()
        list.add(timestamp)
        return saveUsage(poolId, list)
    }

    fun todayCount(poolId: String, now: Long = System.currentTimeMillis()): Int {
        val zone = ZoneId.systemDefault()
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val start = today.atStartOfDay(zone).toInstant().toEpochMilli()
        val end = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        return loadUsage(poolId).count { it in start until end }
    }

    fun dayKey(now: Long = System.currentTimeMillis()): String =
        LocalDate.now(ZoneId.systemDefault()).format(DateTimeFormatter.ISO_LOCAL_DATE)

    fun serverLimitDay(poolId: String): String? = sp.getString(keyLimitDay(poolId), null)

    fun setServerLimitDay(poolId: String, day: String): Boolean {
        return runCatching { sp.edit().putString(keyLimitDay(poolId), day).commit() }.getOrDefault(false)
    }

    fun clearServerLimit(poolId: String): Boolean {
        return runCatching { sp.edit().remove(keyLimitDay(poolId)).commit() }.getOrDefault(false)
    }

    private fun keyEntries(poolId: String) = "pool.$poolId.addresses"
    private fun keyUsage(poolId: String) = "pool.$poolId.usage"
    private fun keyLimitDay(poolId: String) = "pool.$poolId.limitDay"
}
