package com.scriptura.metropulse.update

/* Build fingerprint used by the in-app OTA updater. CI overwrites BUILD_ID
 * with dev-<run_number>-<short_sha> before compiling; locally built binaries
 * stay "local". Updates compare VERSION numbers: the prompt only fires when
 * the newest published release version is greater than VERSION_NAME. */
object BuildInfo {
    const val VERSION_NAME = "1.27.0"
    const val BUILD_ID = "local"
}
