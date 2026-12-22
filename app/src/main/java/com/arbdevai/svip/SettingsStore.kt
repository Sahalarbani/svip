package com.arbdevai.svip

import android.content.Context

/** Pengaturan SVIP yang disimpan lokal di perangkat. */
class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("svip_settings", Context.MODE_PRIVATE)

    var adblockEnabled: Boolean
        get() = prefs.getBoolean(KEY_ADBLOCK, true)
        set(value) = prefs.edit().putBoolean(KEY_ADBLOCK, value).apply()

    var backgroundEnabled: Boolean
        get() = prefs.getBoolean(KEY_BACKGROUND, true)
        set(value) = prefs.edit().putBoolean(KEY_BACKGROUND, value).apply()

    var pipEnabled: Boolean
        get() = prefs.getBoolean(KEY_PIP, true)
        set(value) = prefs.edit().putBoolean(KEY_PIP, value).apply()

    var lastUpdateCheckMs: Long
        get() = prefs.getLong(KEY_LAST_UPDATE_CHECK, 0L)
        set(value) = prefs.edit().putLong(KEY_LAST_UPDATE_CHECK, value).apply()

    companion object {
        private const val KEY_ADBLOCK = "adblock"
        private const val KEY_BACKGROUND = "background"
        private const val KEY_PIP = "pip"
        private const val KEY_LAST_UPDATE_CHECK = "last_update_check"
    }
}
