package com.monkey453qw.duckmail

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MailModelsTest {

    private fun msg(
        id: String = "1",
        expiresAt: Long,
        kept: Boolean = false,
        unread: Boolean = true,
    ): MailMessage = MailMessage(
        id = id,
        folder = "INBOX",
        uidValidity = 9L,
        uid = 42L,
        alias = "alias@duck.com",
        senderName = "Bank",
        senderEmail = "alerts@bank.example",
        subject = "Your code",
        preview = "Your code is 482913",
        body = "Your code is 482913",
        bodyIsHtml = false,
        receivedAt = 1_000L,
        messageId = "m1@example",
        unread = unread,
        kept = kept,
        expiresAt = expiresAt,
        attachments = emptyList(),
        remoteImages = false,
        colorIndex = 1,
    )

    @Test
    fun resolvesFolderNamesPerProvider() {
        assertEquals(listOf("INBOX"), MailboxConfig().resolvedFolders())
        assertEquals(
            listOf("INBOX", "[Gmail]/Spam", "[Gmail]/All Mail"),
            MailboxConfig(provider = "gmail", folders = listOf("INBOX", "Spam", "All Mail")).resolvedFolders(),
        )
        assertEquals(
            listOf("Junk", "Archive"),
            MailboxConfig(provider = "icloud", folders = listOf("Spam", "All Mail")).resolvedFolders(),
        )
        assertEquals(
            listOf("Junk Email", "Archive"),
            MailboxConfig(provider = "outlook", folders = listOf("Spam", "All Mail")).resolvedFolders(),
        )
        assertEquals(
            listOf("DuckMail"),
            MailboxConfig(provider = "custom", folders = listOf("Custom"), customFolder = "DuckMail")
                .resolvedFolders(),
        )
        assertEquals(
            listOf("INBOX"),
            MailboxConfig(folders = listOf("INBOX", "Custom"), customFolder = "INBOX").resolvedFolders(),
        )
        assertEquals(
            listOf("INBOX"),
            MailboxConfig(folders = listOf("Custom"), customFolder = " ").resolvedFolders(),
        )
    }

    @Test
    fun computesExpiryGraceAndKeptStates() {
        val now = 1_700_000_000_000L
        val cfg = MailboxConfig(retentionDays = 7, cooldownHours = 24)

        val normal = msg(expiresAt = now + DAY_MS)
        assertEquals(MailExpiry.NORMAL, mailExpiryState(normal, cfg, now))
        assertEquals(1, mailDaysLeft(normal, now))

        val grace = msg(expiresAt = now - HOUR_MS)
        assertEquals(MailExpiry.GRACE, mailExpiryState(grace, cfg, now))
        assertEquals(23, mailGraceHoursLeft(grace, cfg, now))

        val expired = msg(expiresAt = now - 25 * HOUR_MS)
        assertEquals(MailExpiry.EXPIRED, mailExpiryState(expired, cfg, now))
        assertEquals(0, mailGraceHoursLeft(expired, cfg, now))
        assertEquals(0, mailDaysLeft(expired, now))

        val kept = msg(expiresAt = now - 30 * DAY_MS, kept = true)
        assertEquals(MailExpiry.KEPT, mailExpiryState(kept, cfg, now))
        assertNull(mailDaysLeft(kept, now))
        assertTrue(mailExpiryLabel(kept, cfg, now).contains("Kept"))
    }

    @Test
    fun extendsAndKeepsMessagesWithoutServerChanges() {
        val now = 1_700_000_000_000L
        val original = msg(expiresAt = now + DAY_MS)
        val extended = original.extendDays(7, now)
        assertEquals(now + 8 * DAY_MS, extended.expiresAt)
        assertEquals(false, extended.kept)

        val expired = msg(expiresAt = now - 5 * DAY_MS)
        assertEquals(now + DAY_MS, expired.extendDays(1, now).expiresAt)

        val kept = original.keepIndefinitely()
        assertTrue(kept.kept)
        assertEquals(original.expiresAt, kept.expiresAt)
    }

    @Test
    fun formatsBytesInitialsAndPreview() {
        assertEquals("500 B", formatBytes(500))
        assertEquals("2 KB", formatBytes(2048))
        assertEquals("2.5 MB", formatBytes(2_621_440))
        assertEquals("AS", mailInitials("Alice Smith"))
        assertEquals("A", mailInitials("Alice"))
        assertEquals("?", mailInitials("***"))
        assertEquals("plain text", mailPreview(" plain   text ", "<b>ignored</b>"))
        assertEquals("Hello world", mailPreview("", "<p>Hello <b>world</b></p>"))
    }

    @Test
    fun buildsCachedMessageFromParsedMail() {
        val now = 1_700_000_000_000L
        val cfg = MailboxConfig(retentionDays = 7)
        val parsed = ParsedMail(
            subject = "Hello",
            fromName = "Alice",
            fromEmail = "alice@example.com",
            toEmails = listOf("alias@duck.com"),
            ccEmails = emptyList(),
            deliveredToEmails = listOf("alias@duck.com"),
            receivedAt = 0L,
            messageId = "m1@example",
            textPlain = null,
            textHtml = "<p>Hello</p><img src=\"https://tracker.example/pixel\">",
            attachments = listOf(ParsedAttachment("2", "a.pdf", "application/pdf", 10)),
        )
        val m = buildMailMessage(parsed, "alias@duck.com", "INBOX", 9L, 42L, cfg, now)
        assertEquals("9:42", m.id)
        assertEquals(now, m.receivedAt)
        assertEquals(now + 7 * DAY_MS, m.expiresAt)
        assertEquals("Hello", m.subject)
        assertEquals("Alice", m.senderName)
        assertEquals("alice@example.com", m.senderEmail)
        assertTrue(m.bodyIsHtml)
        assertTrue(m.remoteImages)
        assertEquals("Hello", m.preview)
        assertEquals(1, m.attachments.size)
        assertEquals("a.pdf", m.attachments.first().name)
        assertTrue(m.colorIndex in MAIL_AVATAR_COLORS.indices)

        val archived = buildMailMessage(parsed, "alias@duck.com", "Archive", 9L, 42L, cfg, now)
        assertEquals("Archive:9:42", archived.id)
    }
}
