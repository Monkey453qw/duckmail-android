package com.monkey453qw.duckmail

import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31], qualifiers = "w360dp-h740dp-xhdpi")
class MailboxActivityTest {

    private fun app(): DuckMailApp = RuntimeEnvironment.getApplication() as DuckMailApp

    private fun launch(poolId: String, alias: String? = null): MailboxActivity {
        val intent = Intent(app(), MailboxActivity::class.java)
            .putExtra(MailboxActivity.EXTRA_POOL_ID, poolId)
        if (alias != null) intent.putExtra(MailboxActivity.EXTRA_ALIAS, alias)
        return Robolectric.buildActivity(MailboxActivity::class.java, intent).setup().get()
    }

    private fun message(
        id: String,
        now: Long,
        expiresAt: Long,
        kept: Boolean = false,
        body: String = "Hello",
    ): MailMessage = MailMessage(
        id = id,
        folder = "INBOX",
        uidValidity = 1L,
        uid = id.hashCode().toLong(),
        alias = "alias@duck.com",
        senderName = "Sender",
        senderEmail = "sender@example.com",
        subject = "Subject $id",
        preview = body.take(60),
        body = body,
        bodyIsHtml = false,
        receivedAt = now,
        messageId = "msg-$id@example.com",
        unread = true,
        kept = kept,
        expiresAt = expiresAt,
        attachments = emptyList(),
        remoteImages = false,
        colorIndex = 0,
    )

    @Test
    fun unconfiguredMailboxOpensSetupAndBackKeepsDraftFields() {
        val a = launch("mb-setup-test")
        assertEquals("setup", a.screen)
        assertEquals(1, a.setupStep)

        a.draftHost = "imap.example.com"
        a.draftPort = "993"
        a.draftUsername = "user@example.com"
        a.draftPassword = "app-password"
        a.setupStep = 4
        a.render()

        a.setupBack()
        assertEquals("setup", a.screen)
        assertEquals(3, a.setupStep)
        assertEquals("imap.example.com", a.draftHost)
        assertEquals("993", a.draftPort)
        assertEquals("user@example.com", a.draftUsername)
        assertEquals("app-password", a.draftPassword)

        a.setupBack()
        assertEquals(2, a.setupStep)
        assertEquals("imap.example.com", a.draftHost)
    }

    @Test
    fun expiringFilterCoversTwoDaysAndGraceButNotKeptOrExpired() {
        val poolId = "mb-filter-test"
        val a0 = app()
        val now = System.currentTimeMillis()
        val cfg = MailboxConfig(
            provider = "custom",
            host = "imap.example.com",
            port = 993,
            security = "TLS",
            username = "user@example.com",
            wizardDone = true,
            retentionDays = 7,
            cooldownHours = 24,
        )
        assertTrue(a0.graph.mailStore.saveConfig(poolId, cfg))
        val saved = listOf(
            message("near", now, now + 2 * DAY_MS - 60_000L, body = "Your verification code is 482913"),
            message("far", now, now + 6 * DAY_MS),
            message("grace", now, now - HOUR_MS),
            message("kept", now, now - 30 * DAY_MS, kept = true),
            message("expired", now, now - 30 * DAY_MS),
        )
        assertTrue(a0.graph.mailStore.saveMails(poolId, saved))

        val a = launch(poolId)
        assertEquals("mailbox", a.screen)
        assertEquals(5, a.mails.size)

        a.tabFilter = "expiring"
        val expiring = a.filteredMails().map { it.id }.toSet()
        assertEquals(setOf("near", "grace"), expiring)

        a.tabFilter = "all"
        a.searchQuery = "482913"
        assertEquals(listOf("near"), a.filteredMails().map { it.id })
    }

    @Test
    fun localActionsPersistWithoutTouchingServerState() {
        val poolId = "mb-actions-test"
        val a0 = app()
        val now = System.currentTimeMillis()
        val cfg = MailboxConfig(
            provider = "custom",
            host = "imap.example.com",
            username = "user@example.com",
            wizardDone = true,
        )
        assertTrue(a0.graph.mailStore.saveConfig(poolId, cfg))
        assertTrue(
            a0.graph.mailStore.saveMails(
                poolId,
                listOf(
                    message("one", now, now + 3 * DAY_MS),
                    message("two", now - 1000L, now + 3 * DAY_MS),
                ),
            ),
        )

        val a = launch(poolId, alias = "alias@duck.com")
        assertEquals("alias@duck.com", a.aliasFilter)
        assertEquals("mailbox", a.screen)

        a.toggleUnread("one")
        assertFalse(a.mails.first { it.id == "one" }.unread)
        assertFalse(a0.graph.mailStore.loadMails(poolId).first { it.id == "one" }.unread)

        a.applyKeep("one", indefinite = true)
        assertTrue(a.mails.first { it.id == "one" }.kept)
        assertTrue(a0.graph.mailStore.loadMails(poolId).first { it.id == "one" }.kept)

        a.openReader("two")
        assertEquals("reader", a.screen)
        a.backToMailbox()
        assertEquals("mailbox", a.screen)

        a.deleteLocal("two")
        assertEquals(listOf("one"), a.mails.map { it.id })
        assertEquals(listOf("one"), a0.graph.mailStore.loadMails(poolId).map { it.id })
    }
}
