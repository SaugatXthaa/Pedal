package com.scriptura.metropulse.update

/* Build fingerprint used by the in-app OTA updater. CI overwrites BUILD_ID
 * with dev-<run_number>-<short_sha> before compiling; locally built binaries
 * stay "local". Updates compare VERSION numbers: the prompt only fires when
 * the newest published release version is greater than VERSION_NAME. */
object BuildInfo {
    /* v1.58.0: the missing features and options, all free — the Ear Training
     * quiz (intervals/chords/scales with levels, streaks and persisted
     * lifetime stats; 8th Quick Access tile + a Music Theory banner),
     * metronome click subdivisions (1/4 · 1/8 · 8T · 1/16) and the tuner's
     * concert-pitch calibration (A4 415–466 Hz) that the engine always
     * supported but the UI never exposed. NO paywall — user request. */
    const val VERSION_NAME = "1.58.0"
    const val BUILD_ID = "local"

    /* The release keystore certificate's SHA-256 (metropulse-release.keystore,
     * alias "metropulse" — keytool -list). The keystore has been committed
     * ONCE and never regenerated, so every published APK/IPA build carries
     * this same signer. Android's App Updates sheet compares this constant
     * against the installed app's actual signing fingerprint (see
     * appSigningSha256) so the user can VERIFY the update path on-device. */
    const val RELEASE_SIGNING_SHA256 =
        "E5:68:CA:93:7A:92:33:00:EB:96:B0:C5:74:DA:28:1A:62:A2:21:CC:43:4E:83:66:B5:12:3F:AB:20:A4:F5:55"
}
