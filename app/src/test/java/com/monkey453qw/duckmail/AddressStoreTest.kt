package com.monkey453qw.duckmail

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class AddressStoreTest {

    @Test
    fun poolsAreIsolatedByTokenAndSurviveReload() {
        val ctx = org.robolectric.RuntimeEnvironment.getApplication()
        val store = AddressStore(ctx)
        val a = store.poolIdFor("token-a")
        val b = store.poolIdFor("token-b")
        assertNotEquals(a, b)

        val list = listOf(AliasEntry("1", "one@duck.com", "shop", 123L, 2, true))
        assertTrue(store.saveEntries(a, list))
        assertTrue(store.addUsage(a, 1000L))
        assertTrue(store.addUsage(a, 2000L))
        assertTrue(store.setServerLimitDay(a, "2026-12-22"))

        val reloaded = AddressStore(ctx)
        val entries = reloaded.loadEntries(a)
        assertEquals(1, entries.size)
        assertEquals("one@duck.com", entries[0].address)
        assertEquals("shop", entries[0].note)
        assertTrue(entries[0].pinned)
        assertEquals(2, entries[0].copies)
        assertEquals(2, reloaded.loadUsage(a).size)
        assertEquals("2026-12-22", reloaded.serverLimitDay(a))
        assertTrue(reloaded.loadEntries(b).isEmpty())
        assertEquals(0, reloaded.todayCount(b, 1000L))
        assertTrue(reloaded.clearServerLimit(a))
        assertEquals(null, reloaded.serverLimitDay(a))
    }

    @Test
    fun usageIsCountedPerLocalDay() {
        val ctx = org.robolectric.RuntimeEnvironment.getApplication()
        val store = AddressStore(ctx)
        val pool = store.poolIdFor("token-usage")
        val zone = java.time.ZoneId.systemDefault()
        val today = java.time.LocalDate.now(zone)
        val start = today.atStartOfDay(zone).toInstant().toEpochMilli()
        val yesterday = today.minusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() + 3600_000L
        assertTrue(store.addUsage(pool, yesterday))
        assertTrue(store.addUsage(pool, start + 1000L))
        assertEquals(1, store.todayCount(pool, start + 5000L))
        assertFalse(store.todayCount(pool, start + 5000L) == 2)
    }
}
