package com.monkey453qw.duckmail

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.text.Spannable
import android.text.method.LinkMovementMethod
import android.text.style.URLSpan
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.TextView
import android.widget.Toast
import kotlin.math.abs

/**
 * Handles taps and long presses on links inside the reader body while keeping the rest of
 * the text selectable. Tap opens the link, long press on a link opens DuckMail's action
 * dialog, and long press elsewhere falls through to normal text selection.
 */
class ReaderLinkMovementMethod private constructor() : LinkMovementMethod() {

    companion object {
        val instance = ReaderLinkMovementMethod()

        fun openUrl(context: Context, url: String) {
            try {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            } catch (_: ActivityNotFoundException) {
                Toast.makeText(context, "No app can open this link", Toast.LENGTH_SHORT).show()
            }
        }

        fun shareUrl(context: Context, url: String) {
            try {
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, url)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(
                    Intent.createChooser(intent, "Share link").apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    },
                )
            } catch (_: ActivityNotFoundException) {
                Toast.makeText(context, "Unable to share this link", Toast.LENGTH_SHORT).show()
            }
        }

        fun copyUrl(context: Context, url: String) {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("Email link", url))
            Toast.makeText(context, "Link copied", Toast.LENGTH_SHORT).show()
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    private var downUrl: String? = null
    private var longPressed = false
    private var downX = 0f
    private var downY = 0f

    private val longPressRunnable = Runnable {
        val url = downUrl ?: return@Runnable
        val view = activeView ?: return@Runnable
        longPressed = true
        showLinkMenu(view, url)
    }

    private var activeView: TextView? = null

    override fun onTouchEvent(widget: TextView, buffer: Spannable, event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val url = findUrl(widget, buffer, event)
                if (url != null) {
                    activeView = widget
                    downUrl = url
                    longPressed = false
                    downX = event.x
                    downY = event.y
                    handler.removeCallbacks(longPressRunnable)
                    handler.postDelayed(longPressRunnable, ViewConfiguration.getLongPressTimeout().toLong())
                    return true
                }
                clearGesture()
                return super.onTouchEvent(widget, buffer, event)
            }

            MotionEvent.ACTION_MOVE -> {
                if (downUrl != null) {
                    val slop = ViewConfiguration.get(widget.context).scaledTouchSlop
                    if (abs(event.x - downX) > slop || abs(event.y - downY) > slop) {
                        clearGesture()
                    }
                    return true
                }
            }

            MotionEvent.ACTION_UP -> {
                val url = downUrl
                val wasLongPressed = longPressed
                if (url != null) {
                    handler.removeCallbacks(longPressRunnable)
                    clearGesture()
                    if (!wasLongPressed) openUrl(widget.context, url)
                    return true
                }
            }

            MotionEvent.ACTION_CANCEL -> {
                if (downUrl != null) {
                    clearGesture()
                    return true
                }
            }
        }
        return super.onTouchEvent(widget, buffer, event)
    }

    private fun findUrl(view: TextView, text: Spannable, event: MotionEvent): String? {
        val layout = view.layout ?: return null
        if (text.isEmpty()) return null
        val x = event.x - view.totalPaddingLeft + view.scrollX
        val y = event.y - view.totalPaddingTop + view.scrollY
        if (y < 0 || y > layout.height) return null
        val line = layout.getLineForVertical(y.toInt())
        if (x < layout.getLineLeft(line) || x > layout.getLineRight(line)) return null
        val offset = layout.getOffsetForHorizontal(line, x)
        if (offset < 0 || offset >= text.length) return null
        return text.getSpans(offset, offset + 1, URLSpan::class.java).firstOrNull()?.url
    }

    private fun clearGesture() {
        handler.removeCallbacks(longPressRunnable)
        downUrl = null
        activeView = null
        longPressed = false
    }

    private fun showLinkMenu(view: TextView, url: String) {
        val activity = view.context as? MailboxActivity
        if (activity != null) {
            activity.showReaderLinkDialog(url)
        } else {
            Toast.makeText(view.context, url, Toast.LENGTH_SHORT).show()
        }
    }
}
