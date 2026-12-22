package com.monkey453qw.duckmail

import java.util.Locale
import kotlin.math.ceil

data class MailboxProvider(
    val id: String,
    val name: String,
    val host: String,
    val port: Int,
    val security: String,
    val tip: String,
)

val MAILBOX_PROVIDERS = listOf(
    MailboxProvider(
        "gmail", "Gmail", "imap.gmail.com", 993, "TLS",
        "Create a 16-character Google App Password under Security → 2-Step Verification.",
    ),
    MailboxProvider(
        "icloud", "iCloud", "imap.mail.me.com", 993, "TLS",
        "Generate an app-specific password at appleid.apple.com.",
    ),
    MailboxProvider(
        "outlook", "Outlook", "outlook.office365.com", 993, "TLS",
        "Enable IMAP in Outlook settings and use an app password.",
    ),
    MailboxProvider(
        "fastmail", "Fastmail", "imap.fastmail.com", 993, "TLS",
        "Create a read-only IMAP app password in Fastmail Privacy & Security.",
    ),
    MailboxProvider(
        "custom", "Custom", "", 993, "STARTTLS",
        "Enter your mail host, port (993 for TLS or 143 for STARTTLS), and app password.",
    ),
)

fun mailProvider(id: String): MailboxProvider =
    MAILBOX_PROVIDERS.firstOrNull { it.id == id } ?: MAILBOX_PROVIDERS.first()

data class MailboxConfig(
    val provider: String = "gmail",
    val host: String = "",
    val port: Int = 993,
    val security: String = "TLS",
    val username: String = "",
    val enabled: Boolean = true,
    val showOtpInList: Boolean = true,
    val retentionDays: Int = 7,
    val cooldownHours: Int = 24,
    val autoCaptureAliases: Boolean = true,
    val selectedAliases: List<String> = emptyList(),
    val knownAliases: List<String> = emptyList(),
    val folders: List<String> = listOf("INBOX"),
    val customFolder: String = "",
    val wizardDone: Boolean = false,
) {
    fun resolvedFolders(): List<String> {
        val out = LinkedHashSet<String>()
        for (f in folders) {
            val name = when (f) {
                "INBOX" -> "INBOX"
                "Spam" -> when (provider) {
                    "gmail" -> "[Gmail]/Spam"
                    "icloud" -> "Junk"
                    "outlook" -> "Junk Email"
                    else -> "Spam"
                }
                "All Mail" -> when (provider) {
                    "gmail" -> "[Gmail]/All Mail"
                    "icloud" -> "Archive"
                    "outlook" -> "Archive"
                    else -> "All Mail"
                }
                "Custom" -> customFolder.trim()
                else -> f
            }
            if (name.isNotEmpty()) out.add(name)
        }
        if (out.isEmpty()) out.add("INBOX")
        return out.toList()
    }
}

data class MailCredentials(
    val host: String,
    val port: Int,
    val security: String,
    val username: String,
    val password: String,
) {
    fun toImapConfig(): ImapConfig = ImapConfig(host, port, security, username, password)
}

data class MailAttachment(
    val partId: String,
    val name: String,
    val mime: String,
    val sizeBytes: Int,
)

data class MailMessage(
    val id: String,
    val folder: String,
    val uidValidity: Long,
    val uid: Long,
    val alias: String,
    val senderName: String,
    val senderEmail: String,
    val subject: String,
    val preview: String,
    val body: String,
    val bodyIsHtml: Boolean,
    val receivedAt: Long,
    val messageId: String,
    val unread: Boolean,
    val kept: Boolean,
    val expiresAt: Long,
    val attachments: List<MailAttachment>,
    val remoteImages: Boolean,
    val colorIndex: Int,
)

enum class MailExpiry { NORMAL, GRACE, EXPIRED, KEPT }

const val DAY_MS = 24L * 60L * 60L * 1000L
const val HOUR_MS = 60L * 60L * 1000L

val MAIL_AVATAR_COLORS = intArrayOf(
    0xFFC2410C.toInt(),
    0xFF1D4ED8.toInt(),
    0xFF15803D.toInt(),
    0xFF475569.toInt(),
    0xFF7C3AED.toInt(),
    0xFF6D28D9.toInt(),
    0xFFB45309.toInt(),
    0xFF0369A1.toInt(),
    0xFF64748B.toInt(),
)

fun mailExpiryState(m: MailMessage, cfg: MailboxConfig, now: Long = System.currentTimeMillis()): MailExpiry {
    if (m.kept) return MailExpiry.KEPT
    if (now <= m.expiresAt) return MailExpiry.NORMAL
    if (now <= m.expiresAt + cfg.cooldownHours.coerceAtLeast(1) * HOUR_MS) return MailExpiry.GRACE
    return MailExpiry.EXPIRED
}

fun mailDaysLeft(m: MailMessage, now: Long = System.currentTimeMillis()): Int? {
    if (m.kept) return null
    val diff = m.expiresAt - now
    if (diff <= 0L) return 0
    return ceil(diff.toDouble() / DAY_MS).toInt()
}

fun mailGraceHoursLeft(m: MailMessage, cfg: MailboxConfig, now: Long = System.currentTimeMillis()): Int {
    val end = m.expiresAt + cfg.cooldownHours.coerceAtLeast(1) * HOUR_MS
    val diff = end - now
    if (diff <= 0L) return 0
    return ceil(diff.toDouble() / HOUR_MS).toInt()
}

fun MailMessage.keepIndefinitely(): MailMessage = copy(kept = true)

fun MailMessage.extendDays(days: Int, now: Long = System.currentTimeMillis()): MailMessage =
    copy(kept = false, expiresAt = maxOf(now, expiresAt) + days.coerceIn(1, 365) * DAY_MS)

fun formatBytes(bytes: Int): String = when {
    bytes >= 1024 * 1024 -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
    bytes >= 1024 -> String.format(Locale.US, "%.0f KB", bytes / 1024.0)
    else -> "$bytes B"
}

fun mailInitials(name: String): String {
    val parts = name.replace(Regex("[^A-Za-z0-9\\s]"), " ").trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (parts.isEmpty()) return "?"
    val a = parts[0].firstOrNull()?.uppercaseChar() ?: '?'
    val b = parts.getOrNull(1)?.firstOrNull()?.uppercaseChar() ?: return a.toString()
    return "$a$b"
}

fun mailPreview(plain: String, html: String?): String {
    val source = if (plain.isNotBlank()) plain else OtpExtractor.stripHtml(html.orEmpty())
    return source.replace(Regex("\\s+"), " ").trim().take(160)
}

fun mailExpiryLabel(m: MailMessage, cfg: MailboxConfig, now: Long = System.currentTimeMillis()): String {
    return when (mailExpiryState(m, cfg, now)) {
        MailExpiry.KEPT -> "Kept indefinitely"
        MailExpiry.GRACE -> "In grace period — deletes in ${mailGraceHoursLeft(m, cfg, now)} h"
        MailExpiry.EXPIRED -> "Expired"
        MailExpiry.NORMAL -> "Deletes in ${mailDaysLeft(m, now) ?: 0} days"
    }
}

fun buildMailMessage(
    parsed: ParsedMail,
    alias: String,
    folder: String,
    uidValidity: Long,
    uid: Long,
    cfg: MailboxConfig,
    fallbackNow: Long,
): MailMessage {
    val received = if (parsed.receivedAt > 0L) parsed.receivedAt else fallbackNow
    val bodyHtml = parsed.textHtml
    val bodyPlain = parsed.textPlain
    val useHtml = bodyHtml != null
    val rawBody = (if (useHtml) bodyHtml else bodyPlain).orEmpty().take(200_000)
    val remoteImages = ReaderSanitizer.hasRemoteImages(bodyHtml)
    val colorIdx = Math.floorMod((parsed.fromName.ifBlank { parsed.fromEmail }).hashCode(), MAIL_AVATAR_COLORS.size)
    val msgId = (if (folder == "INBOX") "" else "$folder:") + "$uidValidity:$uid"
    return MailMessage(
        id = msgId,
        folder = folder,
        uidValidity = uidValidity,
        uid = uid,
        alias = alias,
        senderName = parsed.fromName.ifBlank { parsed.fromEmail.substringBefore('@').ifBlank { "Unknown sender" } },
        senderEmail = parsed.fromEmail.ifBlank { "unknown" },
        subject = parsed.subject,
        preview = mailPreview(bodyPlain.orEmpty(), bodyHtml),
        body = rawBody,
        bodyIsHtml = useHtml,
        receivedAt = received,
        messageId = parsed.messageId,
        unread = true,
        kept = false,
        expiresAt = received + cfg.retentionDays.coerceIn(1, 90) * DAY_MS,
        attachments = parsed.attachments.map { MailAttachment(it.partId, it.name, it.mime, it.sizeBytes) },
        remoteImages = remoteImages,
        colorIndex = colorIdx,
    )
}
