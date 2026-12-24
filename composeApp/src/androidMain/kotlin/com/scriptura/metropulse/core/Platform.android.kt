package com.scriptura.metropulse.core

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.core.content.ContextCompat
import com.scriptura.metropulse.AppContext

actual fun epochMillis(): Long = System.currentTimeMillis()

/** Contextual microphone permission request (see commonMain Platform.kt).
 *  Delegates to MainActivity's registered ActivityResultContract — the
 *  system dialog can only be fired from the activity that registered it.
 *  Already granted → immediate true; refused by the system (permanently
 *  denied) → false, the caller then offers the settings page. */
actual fun requestMicPermission(onResult: (Boolean) -> Unit) {
    val granted = try {
        ContextCompat.checkSelfPermission(
            AppContext.get(), android.Manifest.permission.RECORD_AUDIO,
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
    } catch (_: Exception) {
        false
    }
    if (granted) {
        onResult(true)
        return
    }
    com.scriptura.metropulse.MainActivity.requestMicNow(onResult)
}

/** Home-tab back confirmation → close the app (Android only). */
actual fun exitApp() {
    try {
        val ctx = AppContext.get()
        val activity = when (ctx) {
            is android.app.Activity -> ctx
            else -> AppContext.activity()
        } ?: return
        activity.finishAffinity()
    } catch (_: Exception) {
    }
}

actual val isIosDevice: Boolean = false

/** Orientation gate (v1.39, user: "Fix the landscape to portrait for all
 *  section. Only keep landscape for pedals"): enabled = the pedal stage is
 *  up → SENSOR_LANDSCAPE (real rotation, follows both landscape sides);
 *  disabled → SENSOR_PORTRAIT for every other section. The manifest keeps
 *  "portrait" as the cold-start default and configChanges absorbs the flip
 *  without an activity recreation, so Compose state survives the change. */
actual fun setLandscapeLock(enabled: Boolean) {
    try {
        val ctx = AppContext.get()
        val activity = when (ctx) {
            is android.app.Activity -> ctx
            else -> AppContext.activity()
        } ?: return
        activity.requestedOrientation = if (enabled) {
            android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
        }
    } catch (_: Exception) {
    }
}

@Composable
actual fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit) {
    androidx.activity.compose.BackHandler(enabled = enabled, onBack = onBack)
}

/** The device's current timezone offset from UTC in minutes (DST-aware). */
actual fun tzOffsetMinutes(ts: Long): Int = try {
    java.util.TimeZone.getDefault().getOffset(ts) / 60_000
} catch (_: Exception) {
    0
}

/** Settings → Always On Display: FLAG_KEEP_SCREEN_ON on the current activity
 *  window (the flag only keeps the screen on while the window is visible, so
 *  it is safe to leave set). */
actual fun setKeepScreenAwake(awake: Boolean) {
    try {
        val ctx = AppContext.get()
        val activity = when (ctx) {
            is android.app.Activity -> ctx
            else -> AppContext.activity()
        } ?: return
        if (awake) {
            activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    } catch (_: Exception) {
    }
}

/** Opens this app's page in the Android system settings, where the
 *  microphone toggle lives. */
actual fun openAppSettings() {
    val ctx = AppContext.get()
    try {
        ctx.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                .setData(Uri.fromParts("package", ctx.packageName, null))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    } catch (_: Exception) {
        try {
            ctx.startActivity(
                Intent(Settings.ACTION_APPLICATION_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        } catch (_: Exception) {
        }
    }
}

/* ── app lifecycle watcher (mic release on minimize) ───────────────────── */
/* onResume/onPause with a counter: MainActivity is the only activity, so
 * resumed==0 exactly when the app is minimized / another app is in front —
 * the same moment Android's mic privacy dot is allowed to go dark. */
private var lifecycleResumed = 0

actual fun watchAppLifecycle(onBackground: () -> Unit, onForeground: () -> Unit): () -> Unit {
    val app = AppContext.get() as? android.app.Application
        ?: return {} // never observed without an Application — tuner still works
    val cb = object : android.app.Application.ActivityLifecycleCallbacks {
        override fun onActivityResumed(activity: android.app.Activity) {
            lifecycleResumed++
            if (lifecycleResumed == 1) onForeground()
        }
        override fun onActivityPaused(activity: android.app.Activity) {
            lifecycleResumed = (lifecycleResumed - 1).coerceAtLeast(0)
            if (lifecycleResumed == 0) onBackground()
        }
        override fun onActivityCreated(activity: android.app.Activity, savedInstanceState: android.os.Bundle?) {}
        override fun onActivityStarted(activity: android.app.Activity) {}
        override fun onActivityStopped(activity: android.app.Activity) {}
        override fun onActivitySaveInstanceState(activity: android.app.Activity, outState: android.os.Bundle) {}
        override fun onActivityDestroyed(activity: android.app.Activity) {}
    }
    app.registerActivityLifecycleCallbacks(cb)
    return { app.unregisterActivityLifecycleCallbacks(cb) }
}

/* ── bundled text assets (offline bible packs) ─────────────────────────── */
actual fun bundledTextAsset(path: String): String? = try {
    AppContext.get().assets.open(path).bufferedReader().use { it.readText() }
} catch (_: Exception) {
    null
}

/* ── bundled binary assets (tuner note samples) ────────────────────────── */
actual fun bundledBinaryAsset(path: String): ByteArray? = try {
    AppContext.get().assets.open(path).use { it.readBytes() }
} catch (_: Exception) {
    null
}

/* ── device text-to-speech (offline audio bible, all translations) ───────
 * Reliability rules (each fixes a real "audio bible does not play / glitches"
 * report):
 *  1. Engine-init FAILURE must never strand the reader: the old code left
 *     `then()`/onDone uncalled when TextToSpeech init returned an error, so
 *     the reader coroutine waited forever — play button on, no sound. Init
 *     now falls back to the system default engine once, then unblocks the
 *     pending callbacks regardless.
 *  2. Sequential segments are queued with QUEUE_ADD (never QUEUE_FLUSH):
 *     a flush into a still-playing utterance is exactly the chopped-phoneme
 *     "glitching sound" several engines emit. The reader awaits each
 *     segment's completion before enqueueing the next, and only an explicit
 *     stop()/skip uses flush semantics.
 *  3. Language + rate are set ONLY when they change — re-issuing
 *     setLanguage/setSpeechRate per utterance makes some engines
 *     reconfigure their output track mid-chapter (audible clicks).
 *  4. Speech renders with USAGE_MEDIA + CONTENT_TYPE_SPEECH attributes so
 *     it routes (and scales volume) like media playback on every device.
 *  5. All state is touched under one lock: the completion callbacks arrive
 *     on a binder thread while speakNow runs on main. */
private object AndroidTts {
    var engine: android.speech.tts.TextToSpeech? = null
    var ready = false
    var failed = false
    val pending = ArrayDeque<Pending>()
    var rate: Float = 1f
    var seq = 0
    var lastLangTag: String? = null
    var lastRate: Float = -1f

    class Pending(val text: String, val langTag: String, val onDone: (() -> Unit)?)

    fun ensure(ctx: android.content.Context, then: () -> Unit) {
        synchronized(this) {
            if (engine != null) { then(); return }
            var retried = false
            fun onCreate(status: Int) {
                synchronized(this@AndroidTts) {
                    if (status == android.speech.tts.TextToSpeech.SUCCESS) {
                        ready = true
                        failed = false
                        try {
                            engine?.setAudioAttributes(
                                android.media.AudioAttributes.Builder()
                                    .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH)
                                    .build(),
                            )
                        } catch (_: Exception) {}
                        try {
                            engine?.setOnUtteranceProgressListener(object : android.speech.tts.UtteranceProgressListener() {
                                override fun onStart(utteranceId: String?) {}
                                override fun onDone(utteranceId: String?) {
                                    val cb = synchronized(this@AndroidTts) {
                                        utteranceId?.let { doneCallbacks.remove(it) }
                                    }
                                    cb?.invoke()
                                }
                                @Deprecated("Deprecated in Java")
                                override fun onError(utteranceId: String?) {
                                    val cb = synchronized(this@AndroidTts) {
                                        utteranceId?.let { doneCallbacks.remove(it) }
                                    }
                                    cb?.invoke()
                                }
                                override fun onError(utteranceId: String?, errorCode: Int) {
                                    val cb = synchronized(this@AndroidTts) {
                                        utteranceId?.let { doneCallbacks.remove(it) }
                                    }
                                    cb?.invoke()
                                }
                            })
                        } catch (_: Exception) {}
                    } else {
                        // init failed — one retry with the device default engine,
                        // then give up and unblock whoever is waiting
                        if (!retried) {
                            retried = true
                            try { engine?.shutdown() } catch (_: Exception) {}
                            engine = null
                            ready = false
                            val ctx2 = AppContext.get()
                            if (ctx2 != null) {
                                engine = android.speech.tts.TextToSpeech(ctx2) { s2 -> onCreate(s2) }
                                return
                            }
                        }
                        ready = false
                        failed = true
                    }
                    // init settled: speak everything queued while it was pending,
                    // then run the starter continuation
                    val queued = List(pending.size) { pending.removeFirst() }
                    pending.clear()
                    if (ready) {
                        queued.forEach { speakNowLocked(it.text, it.langTag, it.onDone) }
                    } else {
                        // no engine — fail every queued callback so the reader
                        // advances instead of hanging on a silent chapter
                        queued.forEach { it.onDone?.invoke() }
                    }
                    then()
                }
            }
            engine = android.speech.tts.TextToSpeech(ctx) { s -> onCreate(s) }
        }
    }

    /* completion callbacks by utterance id (touched under the object lock) */
    val doneCallbacks = HashMap<String, () -> Unit>()

    fun speakNow(text: String, langTag: String, onDone: (() -> Unit)?) {
        synchronized(this) {
            val tts = engine
            when {
                tts == null || failed -> {
                    // engine missing or unusable — still unblock the reader loop
                    pending.clear()
                    onDone?.invoke()
                }
                !ready -> {
                    // engine constructed but the init callback has not landed yet —
                    // queue the utterance (init speaks them in order)
                    pending.addLast(Pending(text, langTag, onDone))
                }
                else -> speakNowLocked(text, langTag, onDone)
            }
        }
    }

    /** caller holds the lock; engine ready */
    private fun speakNowLocked(text: String, langTag: String, onDone: (() -> Unit)?) {
        val tts = engine ?: run { onDone?.invoke(); return }
        try {
            val locale = java.util.Locale.forLanguageTag(langTag.ifBlank { "en" })
            // Devanagari coverage: engines without a Nepali voice drop every
            // letter and ANNOUNCE punctuation names ("comma … question mark")
            // instead of reading the verse — or fail the utterance instantly,
            // so the chapter races by at ~2x speed with most verses skipped
            // (the NNRV audio bible bug). Walk the Devanagari-script family
            // from most to least specific; when the device has NONE of them,
            // speak the Romanized text so ANY installed voice reads every
            // word at its natural 1x rate.
            var speakText = text
            val chosen: java.util.Locale = if (langTag.startsWith("ne") ||
                text.any { it in '\u0900'..'\u097F' }) {
                val chain = listOf(
                    locale,
                    java.util.Locale("hi", "IN"),
                    java.util.Locale("mr", "IN"),
                    java.util.Locale("sa", "IN"),
                    java.util.Locale("mai", "IN"),
                    java.util.Locale("kok", "IN"),
                    java.util.Locale("doi", "IN"),
                    java.util.Locale("bho", "IN"),
                    java.util.Locale("brx", "IN"),
                )
                chain.firstOrNull { tts.isLanguageAvailable(it) >= android.speech.tts.TextToSpeech.LANG_AVAILABLE }
                    ?: run {
                        // no Devanagari voice at all — transliterate
                        speakText = devanagariToLatin(text)
                        java.util.Locale.getDefault()
                    }
            } else locale
            // re-configure the engine ONLY when something actually changed —
            // per-utterance setLanguage/setSpeechRate clicks on some engines
            if (lastLangTag != langTag || lastRate != rate) {
                tts.language = chosen
                tts.setSpeechRate(rate)
                lastLangTag = langTag
                lastRate = rate
            }
            seq++
            val id = "scriptura-tts-$seq"
            if (onDone != null) doneCallbacks[id] = onDone
            val params = android.os.Bundle()
            // QUEUE_ADD: the reader awaits each segment, so the queue never
            // holds more than one — and a queued utterance can never chop the
            // tail off the one before it (the QUEUE_FLUSH glitch)
            tts.speak(speakText, android.speech.tts.TextToSpeech.QUEUE_ADD, params, id)
        } catch (_: Exception) {
            onDone?.invoke()
        }
    }
}

actual fun ttsSpeak(text: String, langTag: String, rate: Float, onDone: (() -> Unit)?) {
    AndroidTts.rate = rate
    AndroidTts.ensure(AppContext.get()) { AndroidTts.speakNow(text, langTag, onDone) }
}

actual fun ttsStop() {
    synchronized(AndroidTts) {
        try { AndroidTts.engine?.stop() } catch (_: Exception) {}
        // callbacks for the stopped utterances never fire — unblock them so
        // a pause/stop can never leave the reader waiting
        val cbs = AndroidTts.doneCallbacks.toList()
        AndroidTts.doneCallbacks.clear()
        cbs.forEach { it.second() }
    }
}

/* No native batch engine on Android — the sequential QUEUE_ADD loop in
 * AudioBible (each segment awaited before the next is enqueued, never
 * flushed mid-utterance) stays the voice path, unchanged. */
actual fun ttsSpeakBatch(
    segments: List<String>,
    from: Int,
    langTag: String,
    rate: Float,
    onSegmentDone: (Int) -> Unit,
    onAllDone: () -> Unit,
): Boolean = false

actual fun ttsPauseSpeech(): Boolean = false /* sequential path pauses via ttsStop */

actual fun ttsResumeSpeech() { /* sequential path resumes via voiceLoop */ }

/* Offline fast-path for the Audio Bible: ConnectivityManager's active network
 * with an INTERNET capability. Pure hint — any failure reads as "offline"
 * (the caller then skips the doomed download and speaks the bundled text). */
actual fun isNetworkOnline(): Boolean = try {
    val cm = AppContext.get()
        .getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager
    val net = cm?.activeNetwork ?: return false
    val caps = cm.getNetworkCapabilities(net) ?: return false
    caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)
} catch (_: Exception) {
    false
}

/* Play-Protect verification (v1.28.0): SHA-256 of the signing certificate the
 * installed app carries. The App Updates sheet prints it so the user can
 * confirm every OTA/sideloaded build is the SAME stable release key — the
 * property that keeps Google's package verifiers from re-flagging every
 * update ("self-signed / unsafe app") the way a per-build key does. */
actual fun appSigningSha256(): String? = try {
    val pm = AppContext.get().packageManager
    val info = @Suppress("DEPRECATION")
    pm.getPackageInfo(AppContext.get().packageName, android.content.pm.PackageManager.GET_SIGNATURES)
    val sig = info.signatures?.firstOrNull() ?: return null
    val md = java.security.MessageDigest.getInstance("SHA-256")
    md.update(sig.toByteArray())
    md.digest().joinToString(":") { "%02X".format(it) }
} catch (_: Exception) {
    null
}
