package com.monkey453qw.duckmail

import android.content.Context

class Prefs(context: Context) {
    private val sp = context.applicationContext.getSharedPreferences("duckmail_prefs", Context.MODE_PRIVATE)

    var theme: String
        get() = sp.getString("theme", "light") ?: "light"
        set(v) = sp.edit().putString("theme", v).apply()

    var textScale: Float
        get() = sp.getFloat("textScale", 1f)
        set(v) = sp.edit().putFloat("textScale", v).apply()

    var highContrast: Boolean
        get() = sp.getBoolean("highContrast", false)
        set(v) = sp.edit().putBoolean("highContrast", v).apply()

    var reducedMotion: Boolean
        get() = sp.getBoolean("reducedMotion", false)
        set(v) = sp.edit().putBoolean("reducedMotion", v).apply()

    var autoCopy: Boolean
        get() = sp.getBoolean("autoCopy", true)
        set(v) = sp.edit().putBoolean("autoCopy", v).apply()

    var confirmDelete: Boolean
        get() = sp.getBoolean("confirmDelete", false)
        set(v) = sp.edit().putBoolean("confirmDelete", v).apply()

    var confirmCreate: Boolean
        get() = sp.getBoolean("confirmCreate", true)
        set(v) = sp.edit().putBoolean("confirmCreate", v).apply()

    var clipTimer: String
        get() = sp.getString("clipTimer", "off") ?: "off"
        set(v) = sp.edit().putString("clipTimer", v).apply()

    var dailyCap: Int
        get() = sp.getInt("dailyCap", 30).coerceIn(1, 30)
        set(v) = sp.edit().putInt("dailyCap", v.coerceIn(1, 30)).apply()

    var lastPoolId: String?
        get() = sp.getString("lastPoolId", null)
        set(v) = sp.edit().putString("lastPoolId", v).apply()

    /** Optional manual HTTP proxy (host:port). Empty means use the Android network proxy. */
    var httpProxy: String
        get() = sp.getString("httpProxy", "") ?: ""
        set(v) = sp.edit().putString("httpProxy", v.trim()).apply()
}
