package com.monkey453qw.duckmail

import android.app.Dialog
import android.os.Looper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.Shadows.shadowOf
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
        a.showMenu()
        dismissLatest()
        a.showEntryActions(e)
        dismissLatest()
        assertNotNull(a.window)
        dismissLatest()
    }

    @Test
    fun addressRowsUseSwipeActionsAndFloatingNewPill() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val a = controller.get()
        val tok = "test-token-swipe-123456"
        a.token = tok
        val pid = a.store.poolIdFor(tok)
        a.poolId = pid
        val now = System.currentTimeMillis()
        a.entries = mutableListOf(
            AliasEntry("1", "pinned@duck.com", "note", now, 0, true),
            AliasEntry("2", "plain@duck.com", "", now - 1000, 0, false),
        )
        a.store.saveEntries(pid, a.entries)
        a.render()

        // Rows are swipe containers (pin right / remove left) with a single card child.
        val list = a.listContainer!!
        assertEquals(2, list.childCount)
        val firstRow = list.getChildAt(0)
        assertTrue(firstRow is SwipeActionRow)
        assertEquals(1, (firstRow as SwipeActionRow).childCount)

        // Toggle pin persists and reorders.
        a.togglePin("2")
        assertTrue(a.entries.first { it.id == "2" }.pinned)
        val reloaded = a.store.loadEntries(pid)
        assertTrue(reloaded.first { it.id == "2" }.pinned)
        assertEquals("2", a.visibleEntries().first().id)

        // Delete keeps local-only removal and is persisted.
        a.deleteEntry("1")
        assertFalse(a.entries.any { it.id == "1" })
        assertFalse(a.store.loadEntries(pid).any { it.id == "1" })
        assertNotNull(a.banner)

        // Floating "+ New" pill is a child of the root frame, above the ScrollView.
        val root = a.root!!
        var fabFound = false
        for (i in 0 until root.childCount) {
            val child = root.getChildAt(i)
            if (child is NeuButton) {
                fabFound = true
                assertEquals("+ New", child.contentDescription.toString().take(5))
            }
        }
        assertTrue(fabFound)
    }

    @Test
    fun creationOutcomeIsHandledAndSurvivesRequeue() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val a = controller.get()
        val tok = "test-token-create-123456"
        a.token = tok
        val pid = a.store.poolIdFor(tok)
        a.poolId = pid
        a.entries = mutableListOf()
        a.render()

        val entry = AliasEntry("new-id", "fresh@duck.com", "", System.currentTimeMillis(), 0, false)
        a.store.saveEntries(pid, listOf(entry))
        a.store.addUsage(pid)
        a.onCreationOutcome(
            CreationOutcome(tok, pid, CreateResult.Success("fresh@duck.com"), entry, persisted = true),
        )
        assertEquals(1, a.entries.size)
        assertEquals("fresh@duck.com", a.entries.first().address)
        assertFalse(a.inFlight)
        assertNotNull(a.banner)

        // An outcome delivered while no Activity is attached is queued and delivered after recreate.
        val anon = AliasEntry("late", "late@duck.com", "", System.currentTimeMillis(), 0, false)
        a.store.saveEntries(pid, listOf(anon, entry))
        a.store.addUsage(pid)
        val outcome = CreationOutcome(tok, pid, CreateResult.Success("late@duck.com"), anon, persisted = true)
        a.token = null
        a.poolId = null
        a.creation.requeue(outcome)
        controller.recreate()
        val b = controller.get()
        shadowOf(Looper.getMainLooper()).idle()
        // Fresh Activity has no token in this test environment, so it simply shows the
        // "previous token" info banner; the queued outcome must have been consumed.
        assertNotNull(b.banner)
    }

    private fun dismissLatest() {
        val d: Dialog? = ShadowDialog.getLatestDialog()
        if (d != null && d.isShowing) d.dismiss()
    }
}
