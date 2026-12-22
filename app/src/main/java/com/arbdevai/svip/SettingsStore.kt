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

    var askedNotificationPermission: Boolean
        get() = prefs.getBoolean(KEY_ASKED_NOTIFICATION, false)
        set(value) = prefs.edit().putBoolean(KEY_ASKED_NOTIFICATION, value).apply()

    var askedInstallPermission: Boolean
        get() = prefs.getBoolean(KEY_ASKED_INSTALL, false)
        set(value) = prefs.edit().putBoolean(KEY_ASKED_INSTALL, value).apply()

    var askedBatteryPermission: Boolean
        get() = prefs.getBoolean(KEY_ASKED_BATTERY, false)
        set(value) = prefs.edit().putBoolean(KEY_ASKED_BATTERY, value).apply()

    var lastUpdateCheckMs: Long
        get() = prefs.getLong(KEY_LAST_UPDATE_CHECK, 0L)
        set(value) = prefs.edit().putLong(KEY_LAST_UPDATE_CHECK, value).apply()

    var lastSeenVersionCode: Int
        get() = prefs.getInt(KEY_LAST_SEEN_VERSION, 0)
        set(value) = prefs.edit().putInt(KEY_LAST_SEEN_VERSION, value).apply()

    companion object {
        private const val KEY_ADBLOCK = "adblock"
        private const val KEY_BACKGROUND = "background"
        private const val KEY_PIP = "pip"
        private const val KEY_LAST_UPDATE_CHECK = "last_update_check"
        private const val KEY_LAST_SEEN_VERSION = "last_seen_version"
        private const val KEY_ASKED_NOTIFICATION = "asked_notification"
        private const val KEY_ASKED_INSTALL = "asked_install"
        private const val KEY_ASKED_BATTERY = "asked_battery"
    }
}
