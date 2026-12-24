package com.scriptura.metropulse.core

import androidx.compose.runtime.Composable
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.readBytes
import kotlinx.cinterop.ObjCSignatureOverride
import platform.AVFAudio.AVSpeechSynthesisVoice
import platform.AVFAudio.AVSpeechSynthesizer
import platform.AVFAudio.AVSpeechUtterance
import platform.Foundation.NSBundle
import platform.Foundation.NSDate
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.Foundation.NSNumber
import platform.Foundation.NSString
import platform.Foundation.NSTimeZone
import platform.Foundation.NSURL
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.create
import platform.Foundation.dateWithTimeIntervalSince1970
import platform.Foundation.defaultTimeZone
import platform.Foundation.timeIntervalSince1970
import platform.UIKit.UIApplication
import platform.UIKit.UIApplicationDidEnterBackgroundNotification
import platform.UIKit.UIApplicationOpenSettingsURLString
import platform.UIKit.UIApplicationWillEnterForegroundNotification
import platform.UIKit.UIDevice
import platform.UIKit.UIViewController
import platform.UIKit.UIWindowScene
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

actual fun epochMillis(): Long = (NSDate().timeIntervalSince1970 * 1000.0).toLong()

/** The device's current timezone offset from UTC in minutes (DST-aware).
 *  The Foundation klib exposes ObjC class members as package-level companion
 *  extensions (import platform.Foundation.defaultTimeZone / dateWithTimeIntervalSince1970,
 *  exactly like nightscout/AndroidAPS's SystemTimeZone.ios.kt) — the plain
 *  companion form does not resolve. secondsFromGMTForDate answers for the
 *  given instant, so DST is honored at [ts], not today. */
actual fun tzOffsetMinutes(ts: Long): Int = runCatching {
    (NSTimeZone.defaultTimeZone.secondsFromGMTForDate(
        NSDate.dateWithTimeIntervalSince1970(ts / 1000.0),
    ) / 60).toInt()
}.getOrDefault(0)

/** Settings → Always On Display: disable the iOS idle timer while reading. */
actual fun setKeepScreenAwake(awake: Boolean) {
    runCatching {
        dispatch_async(dispatch_get_main_queue()) {
            UIApplication.sharedApplication.idleTimerDisabled = awake
        }
    }
}

/** Opens this app's page in the iOS Settings app (the microphone toggle lives
 *  there once it has been denied at least once). Same main-thread dispatch
 *  pattern as the release-page browser hand-off. */
actual fun openAppSettings() {
    runCatching {
        val url = NSURL.URLWithString(UIApplicationOpenSettingsURLString) ?: return
        dispatch_async(dispatch_get_main_queue()) {
            UIApplication.sharedApplication.openURL(
                url,
                options = emptyMap<Any?, Any?>(),
                completionHandler = null,
            )
        }
    }
}

/** Contextual microphone permission request (see commonMain Platform.kt) —
 *  the AVAudioSession record dialog, fired the moment the tuner user taps
 *  the mic hint. The callback rides the main queue like every other UIKit
 *  hand-off here (AVAudioEngine setup must run there). */
actual fun requestMicPermission(onResult: (Boolean) -> Unit) {
    runCatching {
        val session = platform.AVFAudio.AVAudioSession.sharedInstance()
        when (session.recordPermission) {
            platform.AVFAudio.AVAudioSessionRecordPermissionGranted ->
                dispatch_async(dispatch_get_main_queue()) { onResult(true) }
            platform.AVFAudio.AVAudioSessionRecordPermissionDenied ->
                dispatch_async(dispatch_get_main_queue()) { onResult(false) }
            else -> session.requestRecordPermission { granted ->
                dispatch_async(dispatch_get_main_queue()) {
                    runCatching { onResult(granted) }
                }
            }
        }
    }.onFailure { dispatch_async(dispatch_get_main_queue()) { onResult(false) } }
}

/** Apple forbids programmatic exit — the Home back confirmation is
 *  Android-only UI, so this stays a no-op on iOS. */
actual fun exitApp() { /* intentionally empty on iOS */ }

/* ── landscape lock (pedalboard ONLY — user request) ────────────────────── */

/** NSUserDefaults key read by BOTH iOS app entries — the pure-Kotlin
 *  UIApplicationMain delegate (KotlinMain.kt MetroAppDelegate) and the Swift
 *  shell's AppDelegate both answer supportedInterfaceOrientationsFor from
 *  this flag, so the pedalboard alone can hold landscape. */
internal const val LANDSCAPE_LOCK_KEY = "mp_landscape_lock"

@OptIn(ExperimentalForeignApi::class)
actual fun setLandscapeLock(enabled: Boolean) {
    runCatching {
        NSUserDefaults.standardUserDefaults.setBool(enabled, forKey = LANDSCAPE_LOCK_KEY)
        dispatch_async(dispatch_get_main_queue()) {
            runCatching {
                /* 1) classic device-orientation nudge — works on every iOS
                 *    release; Info.plist already allows portrait AND both
                 *    landscape sides, and the app delegate gate re-tightens
                 *    the supported set the moment this flag flips. KVC on
                 *    UIDevice.orientation needs an NSNumber (NSInteger). */
                val target = if (enabled)
                    platform.UIKit.UIInterfaceOrientationLandscapeRight.value
                else
                    platform.UIKit.UIInterfaceOrientationPortrait.value
                platform.UIKit.UIDevice.currentDevice.setValue(
                    NSNumber(value = target), forKey = "orientation",
                )
                /* 2) ask UIKit to re-run the rotation decision — the delegate
                 *    now reports the new supported mask, so the interface
                 *    rotates immediately without waiting for a physical tilt */
                UIViewController.Companion.attemptRotationToDeviceOrientation()
                /* 3) iOS 16+: the sanctioned re-evaluation trigger on the
                 *    hosted Compose root view controller. systemVersion is a
                 *    plain string — parse the major segment in pure Kotlin
                 *    (NSProcessInfo struct interop varies across SDKs). */
                val major = UIDevice.currentDevice.systemVersion
                    .substringBefore('.').toIntOrNull() ?: 0
                if (major >= 16) {
                    val scenes = UIApplication.sharedApplication.connectedScenes
                        .allObjects
                    for (i in 0uL until scenes.count) {
                        (scenes.objectAtIndex(i) as? UIWindowScene)?.let { scene ->
                            scene.windows.firstOrNull { it.isKeyWindow }
                                ?.rootViewController
                                ?.setNeedsUpdateOfSupportedInterfaceOrientations()
                        }
                    }
                }
            }
        }
    }
}

actual val isIosDevice: Boolean = true

/** No system back event exists on iOS — the App root's edge-swipe observer
 *  provides the gesture instead, so this actual is a no-op. */
@Composable
actual fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit) { /* iOS: none */ }

/* ── app lifecycle watcher (mic release on minimize) ───────────────────── */
actual fun watchAppLifecycle(onBackground: () -> Unit, onForeground: () -> Unit): () -> Unit {
    val center = NSNotificationCenter.defaultCenter
    val queue = NSOperationQueue.mainQueue
    val bg = center.addObserverForName(
        UIApplicationDidEnterBackgroundNotification, null, queue,
    ) { _ -> runCatching { onBackground() } }
    val fg = center.addObserverForName(
        UIApplicationWillEnterForegroundNotification, null, queue,
    ) { _ -> runCatching { onForeground() } }
    return {
        runCatching { center.removeObserver(bg) }
        runCatching { center.removeObserver(fg) }
    }
}

/* ── bundled text assets (offline bible packs) ─────────────────────────── */
/* NSData→NSString — the same proven read pattern as FileCache.ios.kt */
@OptIn(ExperimentalForeignApi::class)
actual fun bundledTextAsset(path: String): String? = runCatching {
    val dir = path.substringBeforeLast('/', "")
    val file = path.substringAfterLast('/')
    val name = file.substringBeforeLast('.')
    val ext = file.substringAfterLast('.', "")
    val found = if (dir.isEmpty()) {
        NSBundle.mainBundle.pathForResource(name, ext)
    } else {
        NSBundle.mainBundle.pathForResource(name, ext, dir)
    } ?: return null
    val data = platform.Foundation.NSData.create(contentsOfFile = found) ?: return null
    NSString.create(data = data, encoding = NSUTF8StringEncoding)?.toString()
}.getOrNull()

/* ── bundled binary assets (tuner note samples) ────────────────────────── */
@OptIn(ExperimentalForeignApi::class)
actual fun bundledBinaryAsset(path: String): ByteArray? = runCatching {
    val dir = path.substringBeforeLast('/', "")
    val file = path.substringAfterLast('/')
    val name = file.substringBeforeLast('.')
    val ext = file.substringAfterLast('.', "")
    val found = if (dir.isEmpty()) {
        NSBundle.mainBundle.pathForResource(name, ext)
    } else {
        NSBundle.mainBundle.pathForResource(name, ext, dir)
    } ?: return null
    val data = platform.Foundation.NSData.create(contentsOfFile = found) ?: return null
    val n = data.length.toInt()
    if (n <= 0) return ByteArray(0)
    val src = data.bytes ?: return null
    // the Provisioning.kt pattern — CPointer.readBytes, no version-fragile
    // streaming APIs (once per note, cached afterwards)
    src.readBytes(n)
}.getOrNull()

/* ── device text-to-speech (offline audio bible, every translation) ──────
 * ONE synthesizer, ONE delegate, ONE native utterance queue.
 *
 * The reader used to drive segments one-by-one from Kotlin: per segment it
 * stopped the synthesizer (stopSpeakingAtBoundary), re-activated the audio
 * session, swapped the delegate and spoke again — each boundary chopped the
 * segment tail and reconfigured the audio route, the "glitching voice" the
 * user heard on every translation. Now [ttsSpeakBatch] enqueues the WHOLE
 * chapter at once: AVSpeechSynthesizer plays the utterances back-to-back
 * with zero boundary work, the voice is chosen ONCE per chapter (no
 * mid-chapter voice switches), and pause lands on a WORD boundary so resume
 * continues mid-sentence instead of replaying the segment from its start. */
private object IosTts {
    val synth = AVSpeechSynthesizer()

    /* per-utterance completion handlers keyed by utterance identity
     * (AVSpeechUtterance has no id property; the delegate hands the exact
     * utterance object back). Main-thread only — same single-thread rule
     * as the rest of the app's Compose state. */
    val handlers = mutableMapOf<AVSpeechUtterance, () -> Unit>()

    /* strong reference — AVSpeechSynthesizer.delegate is WEAK on the ObjC
     * side, so a delegate created inline would be garbage-collected and the
     * didFinish callback (the reader's advance signal) could stop firing
     * mid-chapter. Holding it here keeps callbacks alive. */
    var delegate: IosTtsDelegate? = null

    /** Detaches every pending handler and clears the queue. Callers that
     *  want the completion events must have captured their own state first
     *  — a cancel fires NO handler (the controller already decided what
     *  happens next). */
    fun reset() {
        handlers.clear()
        runCatching {
            synth.stopSpeakingAtBoundary(platform.AVFAudio.AVSpeechBoundary.AVSpeechBoundaryImmediate)
        }
    }
}

private fun ensureIosTtsDelegate() {
    if (IosTts.delegate == null) {
        val d = IosTtsDelegate()
        IosTts.delegate = d
        IosTts.synth.delegate = d
    }
}

/* Devanagari-capable voice languages, in fallback priority order. Nepali
 * first (exact), then any Nepali voice, then Hindi, then the wider
 * Devanagari-script family. A voice OUTSIDE this list handed Devanagari
 * text rushes/garbles it — the root cause of the NNRV audio bible racing
 * at ~2x on devices without a Nepali/Hindi voice. */
private val DEVANAGARI_VOICE_PREFIXES = listOf("mr", "sa", "mai", "kok", "doi", "bho", "brx")

private fun devanagariVoiceFor(tag: String): AVSpeechSynthesisVoice? {
    // exact Nepali match only for Nepali tags — a Latin-tag request whose
    // TEXT is Devanagari must NOT settle for a Latin voice
    if (tag.startsWith("ne")) {
        AVSpeechSynthesisVoice.voiceWithLanguage(tag)?.let { return it }
        AVSpeechSynthesisVoice.voiceWithLanguage("hi-IN")?.let { return it }
    }
    val all = runCatching {
        // the device/simulator kbundles type the NSArray return differently
        // (List<AVSpeechSynthesisVoice> vs List<*>) — filterIsInstance
        // compiles under both typings
        AVSpeechSynthesisVoice.speechVoices().filterIsInstance<AVSpeechSynthesisVoice>()
    }.getOrDefault(emptyList())
    if (tag.startsWith("ne")) all.firstOrNull { it.language.startsWith("ne") }?.let { return it }
    all.firstOrNull { it.language.startsWith("hi") }?.let { return it }
    for (prefix in DEVANAGARI_VOICE_PREFIXES) {
        all.firstOrNull { it.language.startsWith(prefix) }?.let { return it }
    }
    return null
}

/** Completion → fire the utterance's own handler. A cancelled utterance
 *  (stop/reset) fires NOTHING — double-advance is exactly the race the old
 *  per-utterance delegate+gen machinery existed for.
 *
 *  AVSpeechSynthesizer delivers delegate callbacks on its OWN internal
 *  queue — every touch of [IosTts.handlers] (a plain Kotlin map, and the
 *  Compose state the handlers write) is therefore hopped onto the MAIN
 *  queue, keeping the whole map single-threaded: inserts happen on main
 *  ([ttsSpeakBatch] / [ttsSpeak] run in AudioBible's Main scope), removes
 *  and invocations on main here, resets on main ([reset]). */
private class IosTtsDelegate :
    NSObject(), platform.AVFAudio.AVSpeechSynthesizerDelegateProtocol {

    /* the delegate's utterance callbacks share one Kotlin signature shape
     * (same types, labels don't distinguish overloads) — @ObjCSignatureOverride
     * is the compiler's own remedy for selector collisions like this pair */
    @ObjCSignatureOverride
    override fun speechSynthesizer(synthesizer: platform.AVFAudio.AVSpeechSynthesizer, didFinishSpeechUtterance: platform.AVFAudio.AVSpeechUtterance) {
        dispatch_async(dispatch_get_main_queue()) {
            val cb = IosTts.handlers.remove(didFinishSpeechUtterance)
            runCatching { cb?.invoke() }
        }
    }

    @ObjCSignatureOverride
    override fun speechSynthesizer(synthesizer: platform.AVFAudio.AVSpeechSynthesizer, didCancelSpeechUtterance: platform.AVFAudio.AVSpeechUtterance) {
        dispatch_async(dispatch_get_main_queue()) {
            IosTts.handlers.remove(didCancelSpeechUtterance)
        }
    }
}

@OptIn(ExperimentalForeignApi::class)
actual fun ttsSpeak(text: String, langTag: String, rate: Float, onDone: (() -> Unit)?) {
    try {
        // the shared audio session must be ACTIVE or AVSpeechSynthesizer can
        // render silence on some devices (the tuner's play-and-record session
        // or a stale route can swallow the speech output entirely — user:
        // "non of them are working ... still not playing"). Playback category
        // + activation is idempotent and cheap.
        com.scriptura.metropulse.audio.audioPreparePlayback()
        IosTts.reset()
        val tag = langTag.ifBlank { "en-US" }
        // Devanagari content needs a Devanagari voice. When the device has
        // NONE (no Nepali, no Hindi, no other Devanagari-script voice), the
        // default voice cannot read the script — it rushes/garbles the verse
        // so the chapter plays ~2x fast (the NNRV audio bible bug). Feeding
        // the engine the Romanized text instead lets ANY installed voice
        // read every word at its natural 1x rate.
        val needsDevanagari = tag.startsWith("ne") || text.any { it in '\u0900'..'\u097F' }
        val voice = if (needsDevanagari) devanagariVoiceFor(tag) else AVSpeechSynthesisVoice.voiceWithLanguage(tag)
        val speakText = if (needsDevanagari && voice == null) devanagariToLatin(text) else text
        val utterance = AVSpeechUtterance(string = speakText)
        utterance.voice = voice
        // documented AVSpeech constants: default 0.5, min 0.0, max 1.0
        utterance.rate = (0.5f * rate).coerceIn(0.0f, 1.0f)
        if (onDone != null) IosTts.handlers[utterance] = onDone
        ensureIosTtsDelegate()
        IosTts.synth.speakUtterance(utterance)
    } catch (_: Exception) {
        onDone?.invoke()
    }
}

@OptIn(ExperimentalForeignApi::class)
actual fun ttsSpeakBatch(
    segments: List<String>,
    from: Int,
    langTag: String,
    rate: Float,
    onSegmentDone: (Int) -> Unit,
    onAllDone: () -> Unit,
): Boolean = try {
    if (segments.isEmpty()) {
        onAllDone()
        true
    } else {
        val first = from.coerceIn(0, segments.lastIndex)
        // ONE session activation for the WHOLE chapter (per-segment
        // activation was part of the glitch — setCategory/setActive churn)
        com.scriptura.metropulse.audio.audioPreparePlayback()
        IosTts.reset()
        val tag = langTag.ifBlank { "en-US" }
        val needsDevanagari = tag.startsWith("ne") ||
            segments.any { it.any { c -> c in '\u0900'..'\u097F' } }
        val voice = if (needsDevanagari) devanagariVoiceFor(tag) else AVSpeechSynthesisVoice.voiceWithLanguage(tag)
        val latin = needsDevanagari && voice == null
        ensureIosTtsDelegate()
        val lastIndex = segments.lastIndex
        for (i in first..lastIndex) {
            val text = if (latin) devanagariToLatin(segments[i]) else segments[i]
            val utterance = AVSpeechUtterance(string = text)
            utterance.voice = voice
            utterance.rate = (0.5f * rate).coerceIn(0.0f, 1.0f)
            val index = i
            IosTts.handlers[utterance] = {
                onSegmentDone(index)
                if (index == lastIndex) onAllDone()
            }
            IosTts.synth.speakUtterance(utterance)
        }
        true
    }
} catch (_: Exception) {
    false
}

actual fun ttsPauseSpeech(): Boolean = runCatching {
    if (IosTts.handlers.isEmpty()) return@runCatching false // nothing queued
    val synth = IosTts.synth
    val held = synth.pauseSpeakingAtBoundary(platform.AVFAudio.AVSpeechBoundary.AVSpeechBoundaryWord)
    if (!held) {
        // the pause landed in the inter-utterance gap — the queue would keep
        // playing while the UI shows "paused". Hold it by clearing the queue;
        // the controller re-enqueues from the current segment on resume.
        synth.stopSpeakingAtBoundary(platform.AVFAudio.AVSpeechBoundary.AVSpeechBoundaryImmediate)
    }
    held
}.getOrDefault(false)

actual fun ttsResumeSpeech() {
    runCatching {
        // a paused session can be deactivated by an interruption (call,
        // route change) — re-assert playback, then continue
        com.scriptura.metropulse.audio.audioPreparePlayback()
        IosTts.synth.continueSpeaking()
    }
}

actual fun ttsStop() {
    IosTts.reset()
}

/* Offline fast-path hint. iOS stays optimistic (true): the chapter download
 * itself now runs on an NSURLSession task with a 10 s request timeout
 * (FileCache.ios.kt), so "no network" fails the download within seconds and
 * the reader falls straight to the bundled-text device voice. A pessimistic
 * hard "offline" verdict here would need the NWPathMonitor callback plumbing
 * for zero audible benefit. */
actual fun isNetworkOnline(): Boolean = true

/* Play-Protect verification (v1.28.0): iOS apps are codesigned by the OS/Xcode
 * pipeline and there is no public API to read the certificate digest of an
 * installed app — the Settings sheet shows "n/a" here. (Play Protect is an
 * Android-side concern only.) */
actual fun appSigningSha256(): String? = null
