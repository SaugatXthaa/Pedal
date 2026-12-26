package com.scriptura.metropulse.update

/* Build fingerprint used by the in-app OTA updater. CI overwrites BUILD_ID
 * with dev-<run_number>-<short_sha> before compiling; locally built binaries
 * stay "local". Updates compare VERSION numbers: the prompt only fires when
 * the newest published release version is greater than VERSION_NAME. */
object BuildInfo {
    /* v1.56.0: the version line JUMPS from 1.39.x past 1.55.0 on purpose.
     * The old updater (pointed at Scriptura) OTA-installed Scriptura's
     * MetroPulse 1.55.0 build over this app, so the installed baseline on
     * devices is 1.55.0 — anything below it (1.39.4) is a versionName AND
     * versionCode downgrade that Android refuses to install. 1.56.0 is the
     * first Pedal version that outranks it, making this build installable
     * over what the phone actually runs. */
    const val VERSION_NAME = "1.56.0"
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
