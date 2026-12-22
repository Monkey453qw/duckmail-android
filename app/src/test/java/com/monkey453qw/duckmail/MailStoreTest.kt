package com.monkey453qw.duckmail

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class MailStoreTest {

    private fun message(
        id: String,
        folder: String = "INBOX",
        kept: Boolean = false,
        unread: Boolean = true,
    ): MailMessage = MailMessage(
        id = id,
        folder = folder,
        uidValidity = 123L,
        uid = id.hashCode().toLong().let { if (it < 0) -it else it },
        alias = "alias@duck.com",
        senderName = "Sender",
        senderEmail = "sender@example.com",
        subject = "Subject $id",
        preview = "Preview $id",
        body = "Body $id",
        bodyIsHtml = false,
        receivedAt = 1_000L,
        messageId = "message-$id@example",
        unread = unread,
        kept = kept,
        expiresAt = 2_000L,
        attachments = listOf(MailAttachment("2", "file.pdf", "application/pdf", 42)),
        remoteImages = false,
        colorIndex = 3,
    )

    @Test
    fun configAndMailsRoundTripPerPool() {
        val store = MailStore(RuntimeEnvironment.getApplication())
        val pid = "store-roundtrip"
        val other = "store-other"
        val cfg = MailboxConfig(
            provider = "custom",
            host = "imap.example.com",
            port = 143,
            security = "STARTTLS",
            username = "user@example.com",
            enabled = false,
            showOtpInList = false,
            retentionDays = 14,
            cooldownHours = 36,
            autoCaptureAliases = false,
            selectedAliases = listOf("a@duck.com", "b@duck.com"),
            knownAliases = listOf("a@duck.com", "b@duck.com", "c@duck.com"),
            folders = listOf("INBOX", "Spam"),
            customFolder = "DuckMail",
            wizardDone = true,
        )
        assertTrue(store.saveConfig(pid, cfg))
        assertEquals(cfg, store.loadConfig(pid))
        assertEquals(MailboxConfig(), store.loadConfig(other))

        val mails = listOf(message("1"), message("2", kept = true, unread = false))
        assertTrue(store.saveMails(pid, mails))
        assertEquals(mails, store.loadMails(pid))
        assertTrue(store.loadMails(other).isEmpty())
        assertEquals(MailboxConfig(), store.loadConfig(other))
    }

    @Test
    fun clearMailsKeepsConfigAndClearAllRemovesOnlyOnePool() {
        val store = MailStore(RuntimeEnvironment.getApplication())
        val pid = "store-clear"
        val other = "store-keep"
        assertTrue(store.saveConfig(pid, MailboxConfig(host = "imap.example.com", username = "u")))
        assertTrue(store.saveConfig(other, MailboxConfig(host = "imap.other.com", username = "o")))
        assertTrue(store.saveMails(pid, listOf(message("1"))))
        assertTrue(store.saveMails(other, listOf(message("2"))))
        store.setLastUid(pid, "INBOX", 123L, 99L)
        store.setLastUid(other, "INBOX", 123L, 77L)
        store.setLastSyncAt(pid, 5_000L)
        store.setLastSyncStatus(pid, "ok")

        assertTrue(store.clearMails(pid))
        assertTrue(store.loadMails(pid).isEmpty())
        assertEquals("imap.example.com", store.loadConfig(pid).host)
        assertEquals(99L, store.lastUid(pid, "INBOX", 123L))
        assertFalse(store.loadMails(other).isEmpty())

        store.clearScanState(pid)
        assertEquals(0L, store.lastUid(pid, "INBOX", 123L))
        assertEquals(77L, store.lastUid(other, "INBOX", 123L))
        assertFalse(store.loadMails(other).isEmpty())

        assertTrue(store.clearAllForPool(pid))
        assertEquals(MailboxConfig(), store.loadConfig(pid))
        assertTrue(store.loadMails(pid).isEmpty())
        assertEquals(0L, store.lastUid(pid, "INBOX", 123L))
        assertEquals(0L, store.lastSyncAt(pid))
        assertEquals("", store.lastSyncStatus(pid))

        assertEquals("imap.other.com", store.loadConfig(other).host)
        assertEquals(1, store.loadMails(other).size)
        assertEquals(77L, store.lastUid(other, "INBOX", 123L))
    }

    @Test
    fun defaultConfigIsSafeAndEmptyMailsRoundTrip() {
        val store = MailStore(RuntimeEnvironment.getApplication())
        val pid = "store-defaults"
        val cfg = store.loadConfig(pid)
        assertEquals("gmail", cfg.provider)
        assertEquals("", cfg.host)
        assertEquals(993, cfg.port)
        assertEquals("TLS", cfg.security)
        assertEquals(7, cfg.retentionDays)
        assertEquals(24, cfg.cooldownHours)
        assertEquals(listOf("INBOX"), cfg.folders)
        assertFalse(cfg.wizardDone)
        assertTrue(store.saveMails(pid, emptyList()))
        assertTrue(store.loadMails(pid).isEmpty())
    }

    @Test
    fun credentialConfigMapsToImapConfig() {
        val creds = MailCredentials("imap.example.com", 993, "TLS", "user", "pass")
        val imap = creds.toImapConfig()
        assertEquals("imap.example.com", imap.host)
        assertEquals(993, imap.port)
        assertEquals("TLS", imap.security)
        assertEquals("user", imap.username)
        assertEquals("pass", imap.password)
    }
}
