package com.monkey453qw.duckmail

import android.text.InputFilter
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT as MP
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT as WC
import android.widget.LinearLayout

/**
 * Action sheets and confirmations for cached mail. Every destructive action here only touches
 * the local cache; no dialog offers a server-side delete, move, flag or remote mutation, and
 * there are deliberately no reply, forward, compose or send actions.
 */

internal fun MailboxActivity.showMailActions(id: String) {
    val m = mails.firstOrNull { it.id == id } ?: return
    val p = palette
    val dlg = showMailDialog(m.subject.ifBlank { "Message" }) { col, d ->
        col.addView(
            t(m.senderName.ifBlank { m.senderEmail }, 12.5f, p.inkSecondary, sansMedium).apply {
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            },
            llp(MP, WC, top = 4),
        )
        addDialogOption(col, if (m.unread) "Mark as read" else "Mark as unread") {
            d.dismiss()
            toggleUnread(id)
        }
        addDialogOption(col, "★ Keep / Extend retention") {
            d.dismiss()
            showKeepDialog(id)
        }
        addDialogOption(col, "Copy sender (${m.senderEmail})") {
            d.dismiss()
            copyPlain("sender", m.senderEmail, "Copied sender")
        }
        addDialogOption(col, "Copy subject") {
            d.dismiss()
            copyPlain("subject", m.subject, "Copied subject")
        }
        addDialogOption(col, "Delete cached copy", danger = true) {
            d.dismiss()
            requestDelete(id)
        }
        val cancel = NeuButton(
            this, "Cancel", p, BtnStyle.GHOST, 44, 15f,
            textScale = prefs.textScale,
        ) { d.dismiss() }
        col.addView(cancel, llp(MP, dpi(44), top = 6))
    }
    dlg.setCanceledOnTouchOutside(true)
}

internal fun MailboxActivity.showKeepDialog(id: String) {
    val p = palette
    val dlg = showMailDialog("Keep / Extend Message") { col, d ->
        addDialogBody(
            col,
            "Choose how long to keep this cached copy on this phone before auto-deletion. " +
                "Keeping it never changes your IMAP inbox.",
            top = 8,
        )
        addDialogOption(col, "★ Keep indefinitely") {
            d.dismiss()
            applyKeep(id, indefinite = true)
        }
        addDialogOption(col, "+ 1 more day") {
            d.dismiss()
            applyKeep(id, indefinite = false, days = 1)
        }
        addDialogOption(col, "+ 7 more days") {
            d.dismiss()
            applyKeep(id, indefinite = false, days = 7)
        }
        addDialogOption(col, "+ 30 more days") {
            d.dismiss()
            applyKeep(id, indefinite = false, days = 30)
        }

        col.addView(
            t("Custom number of days", 11.5f, p.inkMuted, sansMedium),
            llp(MP, WC, top = 14),
        )
        val customRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val input = mkEditText(
            "Days (1–365)", p, InputType.TYPE_CLASS_NUMBER, 13.5f * prefs.textScale, mono = true,
        )
        input.filters = arrayOf(InputFilter.LengthFilter(3))
        input.setPadding(dpi(10), 0, dpi(10), 0)
        customRow.addView(
            input,
            LinearLayout.LayoutParams(0, MP, 1f).apply { marginEnd = dpi(8) },
        )
        val apply = NeuButton(
            this, "Apply", p, BtnStyle.PRIMARY, 44, 13.5f,
            textScale = prefs.textScale,
        ) {
            val days = input.text.toString().trim().toIntOrNull()
            if (days == null || days !in 1..365) {
                toast("Enter a number of days between 1 and 365")
            } else {
                d.dismiss()
                applyKeep(id, indefinite = false, days = days)
            }
        }
        customRow.addView(
            apply,
            LinearLayout.LayoutParams(dpi(88), dpi(44)),
        )
        col.addView(mailField(customRow, 50, 8, 3), llp(MP, WC, top = 6))

        val cancel = NeuButton(
            this, "Cancel", p, BtnStyle.GHOST, 44, 15f,
            textScale = prefs.textScale,
        ) { d.dismiss() }
        col.addView(cancel, llp(MP, dpi(44), top = 8))
    }
    dlg.setCanceledOnTouchOutside(true)
}

internal fun MailboxActivity.showDeleteDialog(m: MailMessage) {
    val p = palette
    val dlg = showMailDialog("Delete cached copy?") { col, d ->
        col.addView(
            plainPill("Local copy only", p.accentText, p.accentSoft, p.accentBorder),
            llp(MP, WC, top = 10),
        )
        addDialogBody(
            col,
            "Removes DuckMail's stored copy of “${m.subject.ifBlank { "(No subject)" }}” from this " +
                "phone. Your real forwarding inbox stays untouched. Nothing is deleted, moved, " +
                "flagged or marked on your mail server.",
        )
        addDialogActionButtons(
            col, d, "Delete", danger = true,
            onConfirm = { deleteLocal(m.id) },
        )
    }
    dlg.setCanceledOnTouchOutside(true)
}

internal fun MailboxActivity.showClearCacheDialog() {
    val p = palette
    val dlg = showMailDialog("Clear cached mail?") { col, d ->
        col.addView(
            plainPill("${mails.size} cached message(s)", p.inkSecondary, p.bgBase),
            llp(MP, WC, top = 10),
        )
        addDialogBody(
            col,
            "Deletes all locally cached messages from this phone. Your connected inbox, aliases, " +
                "retention settings and sync cursors stay intact. Your IMAP server is never modified.",
        )
        addDialogActionButtons(
            col, d, "Clear cache", danger = true,
            onConfirm = {
                graph.mailStore.clearMails(poolId)
                mails.clear()
                activeMailId = null
                screen = "mailbox"
                render()
                toast("Cleared local mail cache")
            },
        )
    }
    dlg.setCanceledOnTouchOutside(true)
}

internal fun MailboxActivity.showRemoveCaptureDialog() {
    val p = palette
    val dlg = showMailDialog("Remove mail capture?") { col, d ->
        col.addView(
            plainPill("Local only · aliases kept", p.warn, p.warnSoft),
            llp(MP, WC, top = 10),
        )
        addDialogBody(
            col,
            "Wipes your encrypted IMAP app password, mailbox server settings and all cached mail " +
                "from this phone. Your @duck.com addresses are kept. Your real mail server is not touched.",
        )
        addDialogActionButtons(
            col, d, "Remove", danger = true,
            onConfirm = {
                if (graph.mailbox.syncing) {
                    toast("A sync is running — try again once it finishes")
                } else {
                    graph.mailCredentials.clear(poolId)
                    graph.mailStore.clearAllForPool(poolId)
                    reloadData()
                    config = MailboxConfig()
                    activeMailId = null
                    aliasFilter = "all"
                    tabFilter = "all"
                    searchQuery = ""
                    clearBanner()
                    screen = "mailbox"
                    render()
                    toast("Mail capture removed · aliases kept")
                }
            },
        )
    }
    dlg.setCanceledOnTouchOutside(true)
}
