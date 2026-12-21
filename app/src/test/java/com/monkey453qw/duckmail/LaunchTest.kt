package com.monkey453qw.duckmail

import android.app.Dialog
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31], qualifiers = "w360dp-h740dp-xhdpi")
class LaunchTest {

    @Test
    fun launchesWithoutToken() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        assertNotNull(activity)
    }

    @Test
    fun rendersPopulatedScreenAndEveryDialog() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val a = controller.get()

        // Simulate a saved token without touching AndroidKeyStore (not available under Robolectric).
        val tok = "test-token-1234567890"
        a.token = tok
        val pid = a.store.poolIdFor(tok)
        a.poolId = pid
        val now = System.currentTimeMillis()
        val list = mutableListOf(
            AliasEntry("1", "first@duck.com", "shopping", now, 2, true),
            AliasEntry("2", "second@duck.com", "", now - 1000, 0, false),
            AliasEntry("3", "third@duck.com", "newsletters", now - 2000, 1, false),
            AliasEntry("4", "fourth@duck.com", "", now - 3000, 0, false),
            AliasEntry("5", "fifth@duck.com", "", now - 4000, 0, false),
        )
        a.store.saveEntries(pid, list)
        repeat(27) { a.store.addUsage(pid) }
        a.entries = a.store.loadEntries(pid)
        a.render()

        // Search path, server-limit warning path, and dark/high-contrast palettes.
        a.searchQuery = "news"
        a.render()
        a.searchQuery = ""
        a.store.setServerLimitDay(pid, a.store.dayKey())
        a.render()
        a.store.clearServerLimit(pid)
        a.prefs.theme = "dark"
        a.prefs.highContrast = true
        a.applyPalette()
        a.render()
        a.prefs.theme = "light"
        a.prefs.highContrast = false
        a.applyPalette()
        a.render()

        // Every dialog should build and show without throwing.
        val e = a.entries.first()
        a.showCreateConfirm(false)
        dismissLatest()
        a.showSelfCapDialog(30, 30)
        dismissLatest()
        a.showDeleteConfirm(e)
        dismissLatest()
        a.showClearHistoryDialog()
        dismissLatest()
        a.showNoteDialog(e)
        dismissLatest()
        a.showTokenDialog()
        dismissLatest()
        a.showRemoveTokenConfirm()
        dismissLatest()
        a.showAboutDialog()
        dismissLatest()
        a.showSettings()
        dismissLatest()
        a.showSignInDialog("janedoe")
        dismissLatest()
        assertNotNull(a.window)
        dismissLatest()
    }

    private fun dismissLatest() {
        val d: Dialog? = ShadowDialog.getLatestDialog()
        if (d != null && d.isShowing) d.dismiss()
    }
}
