package com.scriptura.metropulse.core

/* Tiny key/value persistence for metronome settings (same keys as the web
 * app's "sc_mp1" storage). SharedPreferences on Android, NSUserDefaults on iOS. */
expect class SettingsStore() {
    fun getString(key: String): String?
    fun putString(key: String, value: String)
}
