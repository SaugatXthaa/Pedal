package com.scriptura.metropulse.core

import androidx.compose.runtime.Composable

/* Wall-clock epoch milliseconds (needed for the daily-verse rotation).
 * Kept as an expect/actual because commonMain has no clock API. */
expect fun epochMillis(): Long

/** Opens the OS settings page for this app (used when the microphone was
 *  permanently denied — the tuner can then deep-link the user to the toggle). */
expect fun openAppSettings()

/** Asks the OS for microphone access from wherever the user is (the tuner
 *  screen). The OLD flow asked exactly once at app launch — a user who denied
 *  that pre-emptive prompt could never recover: the tuner stayed dead with
 *  "allow it in system settings" until they dug through Settings by hand.
 *  Now the request fires when the user actually opens the tuner and taps the
 *  hint. `onResult(false)` means still denied (Android may refuse to show the
 *  dialog again after "don't ask again") — the caller opens app settings.
 *  iOS: the AVAudioSession record-permission dialog; the callback is
 *  dispatched on the main queue. */
expect fun requestMicPermission(onResult: (Boolean) -> Unit)

/** True on iOS, false on Android — drives the in-app edge-swipe-back handler
 *  (Android's system back gesture is delivered through the BackHandler chain
 *  instead; a touch-level observer there would double-fire). */
expect val isIosDevice: Boolean

/** Closes the app from the Home-tab back confirmation. Android:
 *  finishAffinity on the current activity. iOS: a no-op — Apple forbids
 *  programmatic exit, so the confirmation is Android-only UI. */
expect fun exitApp()

/** Orientation gate — v1.39 (user: "Fix the landscape to portrait for all
 *  section. Only keep landscape for pedals"):
 *  enabled=true is the PEDAL STAGE (Guitar tab) → sensor-landscape;
 *  enabled=false is every other section → portrait.
 *  Android: runtime requestedOrientation flip (manifest default portrait,
 *  configChanges absorbs the change without recreation).
 *  iOS: writes the mp_landscape_lock flag that BOTH app entries answer in
 *  supportedInterfaceOrientationsFor; the Swift shell additionally forces
 *  the geometry update (requestGeometryUpdate on iOS 16+, KVC fallback
 *  before); the framework-free kt IPA renders the stage rotated instead
 *  (FullscreenLandscape) because K/N binds no rotation-request API. */
expect fun setLandscapeLock(enabled: Boolean)

/** System back handling, portable. Android wraps
 *  androidx.activity.compose.BackHandler (gesture + button both land here);
 *  iOS has no system back event, so the actual is a no-op — iOS edge-swipe
 *  back is a touch-level observer installed by the App root instead. */
@Composable
expect fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit)

/** Keeps the screen awake while reading (Settings → Always On Display).
 *  Android: FLAG_KEEP_SCREEN_ON on the activity window; iOS: idleTimerDisabled. */
expect fun setKeepScreenAwake(awake: Boolean)

/** Observes the APP lifecycle: `onBackground` fires when the app is minimized
 *  / paused, `onForeground` when it becomes interactive again. Returns a
 *  dispose function that unregisters the observers.
 *  The tuner uses this to RELEASE THE MICROPHONE the instant the app leaves
 *  the screen — mic access must never survive minimization or a tab change
 *  (the Dynamic Island / privacy dot must go dark when the tuner is closed). */
expect fun watchAppLifecycle(onBackground: () -> Unit, onForeground: () -> Unit): () -> Unit

/** Reads a text asset bundled INSIDE the app binary (offline bible packs).
 *  `path` is relative to the asset root, e.g. "bible/BSB.json".
 *  Android: assets/; iOS: the .app bundle. Null when the asset is absent —
 *  callers fall back to the online fetchers. */
expect fun bundledTextAsset(path: String): String?

/** Reads a BINARY asset bundled INSIDE the app binary (tuner note samples).
 *  `path` is relative to the asset root, e.g. "tuner/guitar_E2.pcm".
 *  Android: assets/; iOS: the .app bundle. Null when the asset is absent. */
expect fun bundledBinaryAsset(path: String): ByteArray?

/** Device text-to-speech so the translations WITHOUT a recorded audio feed
 *  (the Nepali NNRV / NCB / ULB) still get a working Audio Bible bar: the
 *  app reads the real chapter text aloud with the platform voice.
 *  `onDone` fires when the utterance finished (or was replaced/stopped) —
 *  the reader uses it to advance verse-by-verse through the chapter. */
expect fun ttsSpeak(text: String, langTag: String, rate: Float = 1f, onDone: (() -> Unit)? = null)

/** Stops any in-flight text-to-speech playback. */
expect fun ttsStop()

/* ── native batch voice queue (the "glitching voice" fix) ────────────────
 * The device-voice reader used to drive the TTS engine one segment at a
 * time from Kotlin (speak → await callback → stop → speak …): every segment
 * boundary re-triggered the audio session and stopped the synthesizer,
 * chopping word tails — the "glitching voice" heard on every translation.
 *
 * [ttsSpeakBatch] hands the WHOLE chapter to the platform's native queue in
 * one call (iOS AVSpeechSynthesizer queues utterances natively — gapless
 * boundaries, one voice for the whole chapter, one session activation).
 * Platforms without a batch engine (Android — whose sequential QUEUE_ADD
 * loop is already gap-free: each segment is awaited before the next is
 * enqueued, never flushed mid-utterance) return false and the caller keeps
 * the proven sequential loop. */
expect fun ttsSpeakBatch(
    segments: List<String>,
    from: Int,
    langTag: String,
    rate: Float,
    onSegmentDone: (index: Int) -> Unit,
    onAllDone: () -> Unit,
): Boolean

/** Word-boundary pause of a native batch queue — nothing is cancelled, so
 *  resume continues MID-SENTENCE (the old sequential pause cancelled the
 *  utterance and replayed the whole segment from its start). Returns TRUE
 *  when the queue is HELD mid-utterance (resume = continueSpeaking); FALSE
 *  when the pause landed in an inter-utterance gap (the helper then CLEARS
 *  the queue instead — the caller re-enqueues from the current segment on
 *  resume). No-op returning false on Android (its loop stops and re-drives). */
expect fun ttsPauseSpeech(): Boolean

/** Resumes a word-boundary-paused native batch queue. No-op on Android. */
expect fun ttsResumeSpeech()

/** True when the OS reports a usable data network. The Audio Bible uses it
 *  for the OFFLINE FAST-PATH: with no network the chapter download can never
 *  succeed, so instead of sitting on "Loading…" for the connect timeout the
 *  reader switches to the bundled-text device voice IMMEDIATELY.
 *  Must never throw — callers treat it as a pure hint. */
expect fun isNetworkOnline(): Boolean

/** The SHA-256 fingerprint of the signing certificate this installed app was
 *  signed with, formatted "AA:BB:…", or null when the platform has no API
 *  for it (iOS). Play-Protect verification (user, v1.28.0): the App Updates
 *  sheet shows it so a user can confirm every build really is the same
 *  stable release key — the exact check that keeps the sideload verdict
 *  clean across updates (a different signer per build is what makes Play
 *  Protect re-flag every install). Never throws; null = unknown. */
expect fun appSigningSha256(): String?

/** The device's current timezone offset from UTC, in minutes, at [ts] —
 *  so pure-Kotlin date formatting can show the note's LOCAL date/day/time
 *  (the reference app stamps notes with the user's own day and clock time,
 *  not UTC). Android: java.util.TimeZone; iOS: NSTimeZone. */
expect fun tzOffsetMinutes(ts: Long): Int

/** Day of year (1..366) computed from the UTC epoch — pure Kotlin civil-date
 *  algorithm (Howard Hinnant's civil_from_days), no platform calendar APIs.
 *  All arithmetic in Int: z >= 719468 for any date since 1970, so plain
 *  division is equivalent to floor division here. */
fun dayOfYearUtc(): Int {
    val ms = epochMillis()
    var days = ms / 86_400_000L
    if (ms < 0L && ms % 86_400_000L != 0L) days -= 1L // floor semantics pre-1970
    val z = (days + 719_468L).toInt()
    val era = z / 146_097
    val doe = z - era * 146_097
    val yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365
    val y = yoe + era * 400
    val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
    val mp = (5 * doy + 2) / 153
    val d = doy - (153 * mp + 2) / 5 + 1
    val m = if (mp < 10) mp + 3 else mp - 9
    val leap = (y % 4 == 0 && y % 100 != 0) || y % 400 == 0
    val cum = intArrayOf(0, 31, 59, 90, 120, 151, 181, 212, 243, 273, 304, 334)
    var doyOfYear = cum[m - 1] + d
    if (m > 2 && leap) doyOfYear += 1
    return doyOfYear
}

/** Weekday index with Sunday = 0 … Saturday = 6 (UTC, pure Kotlin).
 *  Epoch day 0 (1970-01-01) was a Thursday → index 4. */
fun weekdayIndexUtc(): Int {
    val days = epochMillis() / 86_400_000L
    val idx = ((days + 4) % 7).toInt()
    return if (idx < 0) idx + 7 else idx
}

