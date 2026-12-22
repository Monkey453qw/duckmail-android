package com.monkey453qw.duckmail

import android.graphics.Color
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class PaletteContrastTest {

    private fun channel(v: Int): Double {
        val s = v / 255.0
        return if (s <= 0.03928) s / 12.92 else Math.pow((s + 0.055) / 1.055, 2.4)
    }

    private fun luminance(color: Int): Double =
        0.2126 * channel(Color.red(color)) + 0.7152 * channel(Color.green(color)) + 0.0722 * channel(Color.blue(color))

    private fun contrast(fg: Int, bg: Int): Double {
        val a = luminance(fg)
        val b = luminance(bg)
        val hi = maxOf(a, b)
        val lo = minOf(a, b)
        return (hi + 0.05) / (lo + 0.05)
    }

    private fun check(p: Palette, label: String) {
        val surfaces = listOf("base" to p.bgBase, "surface" to p.bgSurface)
        for ((name, bg) in surfaces) {
            assertTrue("$label ink on $name", contrast(p.ink, bg) >= 4.5)
            assertTrue("$label inkSecondary on $name", contrast(p.inkSecondary, bg) >= 4.5)
            assertTrue("$label inkMuted on $name", contrast(p.inkMuted, bg) >= 4.5)
            assertTrue("$label inkMuted must stay dimmer than ink", contrast(p.ink, bg) > contrast(p.inkMuted, bg))
            assertTrue("$label accentText on $name", contrast(p.accentText, bg) >= 4.5)
            assertTrue("$label danger on $name", contrast(p.danger, bg) >= 4.5)
        }
        assertTrue("$label accentInk on accent", contrast(p.accentInk, p.accent) >= 4.5)
        assertTrue("$label accentInk on accentBright", contrast(p.accentInk, p.accentBright) >= 4.5)
        assertTrue("$label ok on okSoft", contrast(p.ok, p.okSoft) >= 4.5)
        assertTrue("$label warn on warnSoft", contrast(p.warn, p.warnSoft) >= 4.5)
        assertTrue("$label danger on dangerSoft", contrast(p.danger, p.dangerSoft) >= 4.5)
        assertTrue("$label accentText on accentSoft", contrast(p.accentText, p.accentSoft) >= 4.5)
    }

    @Test
    fun allTextPairsMeetWcagAaInBothThemes() {
        for (dark in listOf(false, true)) {
            for (high in listOf(false, true)) {
                check(Palette.of(dark, high), "dark=$dark high=$high")
            }
        }
    }
}
