package com.monkey453qw.duckmail

import android.graphics.Color

data class Palette(
    val dark: Boolean,
    val highContrast: Boolean,
    val bgStage: Int,
    val bgBase: Int,
    val bgSurface: Int,
    val neuLight: Int,
    val neuDark: Int,
    val hairline: Int,
    val borderSubtle: Int,
    val ink: Int,
    val inkSecondary: Int,
    val inkMuted: Int,
    val accent: Int,
    val accentBright: Int,
    val accentText: Int,
    val accentSoft: Int,
    val accentInk: Int,
    val accentShadow: Int,
    val accentBorder: Int,
    val ok: Int,
    val okSoft: Int,
    val warn: Int,
    val warnSoft: Int,
    val danger: Int,
    val dangerSoft: Int,
    val toastBg: Int,
    val toastText: Int,
    val backdrop: Int,
) {
    companion object {
        fun of(dark: Boolean, highContrast: Boolean): Palette {
            return if (!dark) {
                Palette(
                    dark = false,
                    highContrast = highContrast,
                    bgStage = c("#E8EAEF"),
                    bgBase = c("#F2F3F6"),
                    bgSurface = c("#F5F6F9"),
                    neuLight = c("#FFFFFF"),
                    neuDark = c("#D3D7DF"),
                    hairline = c("#B8FFFFFF"),
                    borderSubtle = if (highContrast) c("#57181A1F") else c("#0F181B20"),
                    ink = c("#181A1F"),
                    inkSecondary = c("#545A66"),
                    inkMuted = c("#666D7B"),
                    // Bright orange fill with dark ink for contrast (white on bright orange fails AA).
                    accent = c("#F97316"),
                    accentBright = c("#FB923C"),
                    accentText = c("#9A3412"),
                    accentSoft = c("#FFF1E6"),
                    accentInk = c("#2B1400"),
                    accentShadow = c("#66F97316"),
                    accentBorder = c("#4D9A3412"),
                    ok = c("#15803D"),
                    okSoft = c("#E9F8EF"),
                    warn = c("#B45309"),
                    warnSoft = c("#FEF4E2"),
                    danger = c("#B91C1C"),
                    dangerSoft = c("#FDECEC"),
                    toastBg = c("#1B1D23"),
                    toastText = c("#F5F6F9"),
                    backdrop = c("#7A0A0C10"),
                )
            } else {
                Palette(
                    dark = true,
                    highContrast = highContrast,
                    bgStage = c("#0A0B0E"),
                    bgBase = c("#131519"),
                    bgSurface = c("#171A20"),
                    neuLight = c("#22262F"),
                    neuDark = c("#07080A"),
                    hairline = c("#0DFFFFFF"),
                    borderSubtle = if (highContrast) c("#4DF2F4F8") else c("#0EFFFFFF"),
                    ink = c("#F2F4F8"),
                    inkSecondary = c("#9CA4B5"),
                    inkMuted = c("#808A9D"),
                    accent = c("#1D4ED8"),
                    accentBright = c("#2563EB"),
                    accentText = c("#60A5FA"),
                    accentSoft = c("#1D2B42"),
                    accentInk = c("#FFFFFF"),
                    accentShadow = c("#6B1D4ED8"),
                    accentBorder = c("#6660A5FA"),
                    ok = c("#4ADE80"),
                    okSoft = c("#1D322C"),
                    warn = c("#FBBF24"),
                    warnSoft = c("#302E20"),
                    danger = c("#F87171"),
                    dangerSoft = c("#36262B"),
                    toastBg = c("#F2F4F8"),
                    toastText = c("#131519"),
                    backdrop = c("#8C000000"),
                )
            }
        }

        private fun c(hex: String): Int = Color.parseColor(hex)
    }
}
