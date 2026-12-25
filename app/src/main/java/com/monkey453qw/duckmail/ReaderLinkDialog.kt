package com.monkey453qw.duckmail

import android.text.TextUtils
import android.view.ViewGroup.LayoutParams.MATCH_PARENT as MP
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT as WC
import android.widget.LinearLayout

/** Themed long-press action sheet for a link in the reader body. */
internal fun MailboxActivity.showReaderLinkDialog(url: String) {
    val p = palette
    showMailDialog("Link") { col, d ->
        col.addView(
            t(url, 12.5f, p.inkSecondary, monoNormal).apply {
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.MIDDLE
            },
            llp(MP, WC, top = 4),
        )
        addDialogOption(col, "Open") {
            d.dismiss()
            ReaderLinkMovementMethod.openUrl(this, url)
        }
        addDialogOption(col, "Share") {
            d.dismiss()
            ReaderLinkMovementMethod.shareUrl(this, url)
        }
        addDialogOption(col, "Copy link") {
            d.dismiss()
            ReaderLinkMovementMethod.copyUrl(this, url)
        }
        val cancel = NeuButton(this, "Cancel", p, BtnStyle.GHOST, 44, 15f, textScale = prefs.textScale) {
            d.dismiss()
        }
        col.addView(cancel, llp(MP, dpi(44), top = 6))
    }
}
