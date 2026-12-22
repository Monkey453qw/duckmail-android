package com.monkey453qw.duckmail

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateLogicTest {

    @Test
    fun parsesPublishedVersionFileAndRejectsGarbage() {
        val v = UpdateLogic.parseVersionFile("versionName=1.3.0\nversionCode=5\n")
        assertNotNull(v)
        assertEquals("1.3.0", v!!.name)
        assertEquals(5, v.code)
        assertEquals("1.2.0", UpdateLogic.parseVersionFile("versionName=v1.2.0")!!.name)
        assertNull(UpdateLogic.parseVersionFile(""))
        assertNull(UpdateLogic.parseVersionFile("versionName=<script>"))
        assertNull(UpdateLogic.parseVersionFile("versionName=1"))
        assertEquals(0, UpdateLogic.parseVersionFile("versionName=1.3.0")!!.code)
    }

    @Test
    fun comparesVersionsNumerically() {
        assertTrue(UpdateLogic.compareVersions("1.10.0", "1.9.9") > 0)
        assertTrue(UpdateLogic.compareVersions("1.2", "1.2.0") == 0)
        assertTrue(UpdateLogic.compareVersions("2.0.0", "1.99.99") > 0)
        assertFalse(UpdateLogic.isNewer(RemoteVersion("1.3.0", 5), "1.3.0", 5))
        assertTrue(UpdateLogic.isNewer(RemoteVersion("1.3.0", 6), "1.3.0", 5))
        assertTrue(UpdateLogic.isNewer(RemoteVersion("1.4.0", 1), "1.3.0", 5))
        assertFalse(UpdateLogic.isNewer(RemoteVersion("1.2.9", 99), "1.3.0", 5))
    }

    @Test
    fun parsesChecksumAndValidatesApkNames() {
        val hash = "c7198503cac5fa37e52d4dda0f42ff37c1ee6ed11c4d9ff86c5f227a7dd855a0"
        assertEquals(hash, UpdateLogic.parseChecksum("$hash  DuckMail.apk\n"))
        assertEquals(hash, UpdateLogic.parseChecksum("C7198503CAC5FA37E52D4DDA0F42FF37C1EE6ED11C4D9FF86C5F227A7DD855A0  DuckMail.apk"))
        assertNull(UpdateLogic.parseChecksum("not a checksum"))
        assertNull(UpdateLogic.parseChecksum("abc123"))
        assertTrue(UpdateLogic.validApkName("DuckMail-1.3.0.apk"))
        assertFalse(UpdateLogic.validApkName("../DuckMail-1.3.0.apk"))
        assertFalse(UpdateLogic.validApkName("evil.apk"))
        assertFalse(UpdateLogic.validApkName("DuckMail-1.3.0.apk.txt"))
    }
}
