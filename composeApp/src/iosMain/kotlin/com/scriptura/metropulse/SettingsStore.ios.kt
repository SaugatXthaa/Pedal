package com.scriptura.metropulse.core

import platform.Foundation.NSUserDefaults

/* NSUserDefaults-backed settings (same keys as the web "sc_mp1"). */
actual class SettingsStore actual constructor() {
    private val defaults = NSUserDefaults.standardUserDefaults

    actual fun getString(key: String): String? = defaults.stringForKey(key)

    actual fun putString(key: String, value: String) {
        defaults.setObject(value, key)
    }
}
