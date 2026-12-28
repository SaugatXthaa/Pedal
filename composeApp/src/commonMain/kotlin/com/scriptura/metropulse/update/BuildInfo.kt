package com.scriptura.metropulse.update

/* Build fingerprint used by the in-app OTA updater. CI overwrites BUILD_ID
 * with dev-<run_number>-<short_sha> before compiling; locally built binaries
 * stay "local". Updates compare VERSION numbers: the prompt only fires when
 * the newest published release version is greater than VERSION_NAME. */
object BuildInfo {
    /* v1.62.0: visualizer settings — "Reset to defaults" restores every
     * visualizer setting to a fresh-install state (presets/streak/tour
     * survive); the Scale Type / CHORD QUALITY headers no longer collide in
     * the narrow drawer (weighted title, right-aligned value, one size
     * step down); the "keep your phone close" mic hint now shows on EVERY
     * mic start press and auto-hides after 3 s. No paywall (user request). */
    const val VERSION_NAME = "1.62.0"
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
