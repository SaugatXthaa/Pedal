package com.scriptura.metropulse.audio

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.scriptura.metropulse.bible.BibleRepo
import com.scriptura.metropulse.bible.BibleVerse
import com.scriptura.metropulse.bible.translation
import com.scriptura.metropulse.core.cacheBinaryPath
import com.scriptura.metropulse.core.cacheFileExists
import com.scriptura.metropulse.core.devanagariToLatin
import com.scriptura.metropulse.core.epochMillis
import com.scriptura.metropulse.core.httpDownloadToFile
import com.scriptura.metropulse.core.isNetworkOnline
import com.scriptura.metropulse.core.ttsSpeak
import com.scriptura.metropulse.core.ttsSpeakBatch
import com.scriptura.metropulse.core.ttsStop
import com.scriptura.metropulse.core.ttsPauseSpeech
import com.scriptura.metropulse.core.ttsResumeSpeech
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/* ── GLOBAL Audio Bible controller ────────────────────────────────────────
 * One app-wide playback engine for the Audio Bible: the chapter keeps
 * PLAYING when the user leaves the Bible reader and moves to Home, Songs,
 * Notes, Settings — every tab (user: "make this audio bible playable in
 * other sections as well … when user changes make it still playable"). It
 * is NOT playable in the Guitar tab (its microphone does the tuning —
 * App.kt pauses this controller the moment the Guitar tab opens).
 *
 * OFFLINE, "downloaded with the app" (user: "make it also download directly
 * with app without needing to download audio book separately and works
 * offline also"):
 *   • BSB / KJV chapter recordings (the only translations with free human
 *     audio) are fetched into the on-disk cache AUTOMATICALLY — the reader
 *     prefetches the chapter the moment it opens online ([prefetch]) and
 *     play always reads the local file first. Once a chapter is cached,
 *     playback needs no network at all, forever (the cache directory is
 *     the app's own storage — the recording "came with the app").
 *   • Every other translation (all the Nepali packs + the English ones
 *     without free recordings) plays through the OFFLINE device-voice
 *     reader — the bundled chapter text spoken by the platform voice — so
 *     all books and all verses of every translation always have a working
 *     Audio Bible with zero network.
 *
 * The controller owns the snapshot state every screen observes live, so the
 * Bible reader's speaker icon and the floating mini player (home, songs,
 * …) always show the same truth. */

object AudioBible {

    /* Audio hardware is NEVER touched at app startup (iOS crash history) —
     * the player is constructed on the very first play/prefetch only. */
    private val player: AudioStreamPlayer by lazy { createAudioStreamPlayer() }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    /* one download at a time — a double-tap can never interleave two
     * downloads into the same cache file */
    private val downloadMutex = Mutex()

    /* ── observable playback state (live everywhere) ───────────────────── */
    var active by mutableStateOf(false); private set      // a chapter is loaded
    var playing by mutableStateOf(false); private set
    var transId by mutableStateOf(""); private set
    var bookId by mutableStateOf(""); private set
    var bookName by mutableStateOf(""); private set       // display name for the mini bar
    var chapter by mutableStateOf(0); private set
    var pos by mutableStateOf(0f); private set            // recorded-mode position (s)
    var dur by mutableStateOf(-1f); private set           // recorded-mode duration (s)
    var speed by mutableStateOf(1f); private set
    var voice by mutableStateOf(false); private set       // device-voice reader mode
    var voiceSeg by mutableStateOf(0); private set        // current TTS segment
    var segCount by mutableStateOf(0); private set        // total TTS segments
    var downloading by mutableStateOf(false); private set
    var downloadProgress by mutableStateOf(0f); private set

    /* chapter-local voice-reader state */
    private var segments: List<String> = emptyList()
    private var latinSegments: List<String> = emptyList()
    private var langTag = "en-US"
    private var voiceLatin = false
    private var voiceRetrySeg = ""
    private var cacheName: String? = null
    private var playJob: Job? = null
    /* TRUE when the chapter text was handed to the platform's NATIVE utterance
     * queue ([ttsSpeakBatch], iOS): gapless segment boundaries, word-boundary
     * pause, resume continues mid-sentence. FALSE = the sequential loop
     * (Android) speaks segment-by-segment and pauses via a full stop. */
    private var voiceBatch = false
    /* TRUE after a batch pause HELD mid-utterance (word boundary) — resume is
     * continueSpeaking(); FALSE = the pause landed in an inter-utterance gap
     * (the queue was cleared) — resume re-enqueues from [voiceSeg]. */
    private var voiceHeld = false
    /* recorded chapter finished naturally: the platform player was RELEASED
     * (MediaPlayer.stop()/AVPlayer item cleared) — the next resume must REPLAY
     * the cached file, not call player.resume() into a dead player */
    private var ended = false
    /* just after a mini-bar seek the platform player needs a moment to land
     * the new position — the tick loop used to overwrite `pos` with the
     * PRE-SEEK `currentPosition` in that window, so the progress line visibly
     * SNAPPED BACK while sliding (user: "progress bar shows this while
     * sliding or playing"). Overwrites are suppressed until this deadline. */
    private var seekHoldUntil = 0L
    /* the chapter's verses, kept so a finished recorded chapter can still
     * fall back to the device voice if the cache file vanished */
    private var startVerses: List<BibleVerse> = emptyList()

    /** True when THIS translation/book/chapter is the loaded track. */
    fun isCurrent(t: String, b: String, c: Int): Boolean =
        active && transId == t && bookId == b && chapter == c

    /** True when it is the loaded track AND currently audible. */
    fun isCurrentPlaying(t: String, b: String, c: Int): Boolean =
        isCurrent(t, b, c) && playing

    /** Start/toggle playback for a chapter — the Bible reader's speaker icon.
     *  Same chapter loaded → play/pause toggle; a different one → switch. */
    fun toggle(t: String, b: String, bookDisplay: String, c: Int, verses: List<BibleVerse>) {
        if (isCurrent(t, b, c)) {
            if (playing) pause() else resume()
        } else {
            start(t, b, bookDisplay, c, verses)
        }
    }

    /** Load a chapter and play it (recorded MP3 when available and cached /
     *  downloadable, device voice otherwise). */
    fun start(t: String, b: String, bookDisplay: String, c: Int, verses: List<BibleVerse>) {
        if (verses.isEmpty()) return
        if (isCurrent(t, b, c) && downloading) return // a load is already running
        startVerses = verses
        scope.launch {
            stopAll()
            transId = t; bookId = b; bookName = bookDisplay; chapter = c
            active = true
            val url = BibleRepo.recordedAudioUrl(t, b, c)
            if (url == null) {
                // translation without recordings — the offline device voice
                startVoice(t, verses)
            } else {
                cacheName = "audio_${t}_${b}_$c.mp3"
                when {
                    cacheFileExists(cacheName!!) -> beginRecorded()
                    !isNetworkOnline() -> startVoice(t, verses) // OFFLINE fast-path
                    else -> {
                        downloading = true
                        downloadProgress = 0f
                        val ok = downloadMutex.withLock {
                            if (cacheFileExists(cacheName!!)) true
                            else httpDownloadToFile(url, cacheName!!) { downloadProgress = it }
                        }
                        downloading = false
                        // the track may have been switched away while downloading
                        if (isCurrent(t, b, c)) {
                            if (playing) {
                                // only auto-play when the user still wants it —
                                // a pause during the download must be honoured
                                if (ok && cacheFileExists(cacheName!!)) beginRecorded()
                                else startVoice(t, verses)
                            } else {
                                // paused while downloading — the chapter is ready;
                                // resume() replays the cache (or falls back to the
                                // device voice when the download failed)
                                ended = true
                            }
                        }
                    }
                }
            }
        }
    }

    /** Silent background prefetch — the chapter's recording "downloads with
     *  the app": open a chapter while online and its MP3 lands in the cache
     *  without any button, so a later offline session plays the REAL human
     *  recording. No-ops for voice-only translations, offline, or when the
     *  chapter is already cached / already downloading for playback. */
    fun prefetch(t: String, b: String, c: Int) {
        val url = BibleRepo.recordedAudioUrl(t, b, c) ?: return
        val name = "audio_${t}_${b}_$c.mp3"
        if (cacheFileExists(name)) return
        if (isCurrent(t, b, c) && (downloading || playing)) return
        if (!isNetworkOnline()) return
        scope.launch {
            if (cacheFileExists(name)) return@launch
            downloadMutex.withLock {
                if (cacheFileExists(name)) return@withLock
                httpDownloadToFile(url, name) { }
            }
        }
    }

    /** Pause (recorded audio AND the device voice). State is kept so the
     *  chapter resumes exactly where it stopped. */
    fun pause() {
        playing = false
        playJob?.cancel()
        playJob = null
        when {
            !voice -> player.pause()
            // native queue: hold at a WORD boundary — resume continues
            // mid-sentence instead of replaying the segment from its start
            voiceBatch -> voiceHeld = ttsPauseSpeech()
            else -> ttsStop()
        }
    }

    /** Resume the loaded chapter (recorded → same position, replay if it
     *  finished; voice → the position it stopped on, mid-sentence on the
     *  native queue). */
    fun resume() {
        if (!active || playing) return
        playing = true
        if (voice) {
            if (voiceBatch) {
                if (voiceHeld) {
                    ttsResumeSpeech()
                } else {
                    // the pause cleared the queue (gap landing) — re-enqueue
                    // from the segment the reader reached
                    speakBatchFrom(voiceSeg.coerceIn(0, (segCount - 1).coerceAtLeast(0)))
                }
                voiceHeld = false
                armBatchWatchdog()
            }
            else playJob = scope.launch { voiceLoop() }
        } else if (ended) {
            // the chapter played to its end — the platform player was released;
            // replay the cached recording from the top
            ended = false
            beginRecorded()
        } else {
            player.resume()
            playJob = scope.launch { tickLoop() }
        }
    }

    /** Fully stop and unload (mini bar's X). */
    fun stop() {
        stopAll()
    }

    /** Seek — recorded mode: absolute time from a 0..1 fraction (the mini
     *  bar's slideable slider). Voice mode: jump to the matching segment. */
    fun seekToFraction(frac: Float) {
        if (!active) return
        val f = frac.coerceIn(0f, 1f)
        if (voice) {
            if (segCount <= 0) return
            voiceSeg = (f * segCount).toInt().coerceIn(0, segCount - 1)
            voiceRetrySeg = ""
            if (voiceBatch) {
                // clear the native queue, then enqueue the chapter from the
                // target segment at the current rate
                ttsStop()
                voiceHeld = false
                if (playing) speakBatchFrom(voiceSeg)
            } else if (playing) {
                playJob?.cancel()
                playJob = scope.launch { voiceLoop() }
            }
        } else if (dur > 0) {
            player.seekTo(f * dur)
            pos = f * dur
            // let the platform player land the seek before the tick loop
            // resumes driving `pos` from `currentPosition`
            seekHoldUntil = epochMillis() + 800L
        }
    }

    /** Playback rate for both engines (recorded: live; voice: next segment).
     *  Named [setRate] — the JVM signature `setSpeed(F)V` already belongs to
     *  the `speed` property's setter (platform declaration clash). */
    fun setRate(rate: Float) {
        speed = rate
        when {
            !voice -> player.setSpeed(rate)
            // the native queue bakes the rate into each utterance — re-enqueue
            // from the current segment at the new rate
            voiceBatch -> {
                ttsStop()
                voiceHeld = false
                if (playing) speakBatchFrom(voiceSeg.coerceIn(0, (segCount - 1).coerceAtLeast(0)))
            }
            // sequential loop: the next segment reads [speed] when it speaks
        }
    }

    /** Cycle 0.75 → 1 → 1.25 → 1.5 → 2 → 0.75 … and return the new rate. */
    fun cycleSpeed(): Float {
        val rates = listOf(0.75f, 1f, 1.25f, 1.5f, 2f)
        val idx = ((rates.indexOf(speed).takeIf { it >= 0 } ?: 1) + 1) % rates.size
        setRate(rates[idx])
        return speed
    }

    /* ── internals ─────────────────────────────────────────────────────── */

    private fun stopAll() {
        playJob?.cancel()
        playJob = null
        ttsStop()
        player.stop()
        playing = false
        active = false
        voice = false
        pos = 0f; dur = -1f
        voiceSeg = 0; segCount = 0
        voiceBatch = false
        voiceHeld = false
        downloading = false; downloadProgress = 0f
        cacheName = null
        voiceRetrySeg = ""
        ended = false
    }

    /** Recorded chapter — play the CACHED local file (offline-safe). */
    private fun beginRecorded() {
        val path = cacheName?.let { cacheBinaryPath(it) }
        if (path == null || !cacheFileExists(cacheName!!)) {
            // cache file missing (directory unresolvable / evicted) — still
            // plays via the device voice using the chapter text kept at start
            startVoice(transId, startVerses)
            return
        }
        dur = -1f
        pos = 0f
        player.play(path)
        playing = true
        playJob = scope.launch { tickLoop() }
    }

    /** Device-voice reader — the bundled chapter text, spoken by the
     *  platform voice, fully offline, for every translation / book / verse.
     *  The native batch queue ([ttsSpeakBatch]) is preferred: the WHOLE
     *  chapter goes into ONE platform utterance queue — gapless segment
     *  boundaries (the old speak→stop→speak per-segment driving chopped
     *  word tails: the "glitching voice"), one voice for the whole chapter,
     *  one audio-session activation, word-boundary pause/resume. Platforms
     *  without a batch engine (Android) keep the sequential loop below. */
    private fun startVoice(t: String, verses: List<BibleVerse>) {
        segments = voiceSegments(verses)
        if (segments.isEmpty()) {
            active = false
            return
        }
        latinSegments = segments.map { devanagariToLatin(it) }
        langTag = if (translation(t).nepali) "ne-NP" else "en-US"
        voice = true
        voiceLatin = false
        voiceSeg = 0
        segCount = segments.size
        playing = true
        if (!speakBatchFrom(0)) {
            playJob = scope.launch { voiceLoop() }
        } else {
            armBatchWatchdog()
        }
    }

    /** Enqueue [segments] from [from] into the native queue. Returns false
     *  when the platform has no batch engine — the caller falls back to the
     *  sequential [voiceLoop]. */
    private fun speakBatchFrom(from: Int): Boolean {
        val ok = ttsSpeakBatch(
            segments, from, langTag, speed,
            onSegmentDone = { done -> voiceSeg = (done + 1).coerceAtMost(segCount) },
            onAllDone = {
                if (playing) { // finished the whole chapter
                    playing = false
                    voiceSeg = 0
                }
            },
        )
        voiceBatch = ok
        return ok
    }

    /** Batch-mode watchdog — the sequential loop's bounded-stall guard, for
     *  the native queue. An external interruption (phone call, Siri, audio
     *  route change) cancels the queue SILENTLY: no didFinish ever fires, no
     *  handler runs, the bar shows "playing" with no voice. The watchdog
     *  re-enqueues from the current segment when nothing has completed for
     *  longer than that segment's speech budget (same 8 chars/s + 8 s slack
     *  rule as [voiceLoop] — a real voice always finishes well inside it).
     *  pause() cancels this loop first, so a held pause never re-enqueues. */
    private fun armBatchWatchdog() {
        playJob?.cancel()
        playJob = scope.launch { batchWatchdog() }
    }

    private suspend fun batchWatchdog() {
        var last = voiceSeg
        var idleMs = 0L
        while (playing && voiceBatch) {
            delay(1000)
            if (!playing || !voiceBatch) return
            val seg = voiceSeg.coerceAtMost(segCount)
            if (seg >= segCount) return // nothing left to guard
            if (seg != last) { last = seg; idleMs = 0; continue }
            idleMs += 1000
            val budgetMs = (((segments[seg].length * 1000.0 / 8) / speed) + 8000.0)
                .coerceIn(12_000.0, 150_000.0).toLong()
            if (idleMs >= budgetMs) {
                // stalled — rebuild the queue from the current segment
                ttsStop()
                voiceHeld = false
                speakBatchFrom(seg.coerceIn(0, (segCount - 1).coerceAtLeast(0)))
                last = voiceSeg
                idleMs = 0
            }
        }
    }

    /* recorded mode: tick the real position/duration while playing, stop at
     * the natural end of the chapter recording. Ticks every 250 ms so the
     * mini bar's progress line glides instead of visibly stepping. */
    private suspend fun tickLoop() {
        while (playing) {
            val (p, d) = player.position()
            if (d > 0) dur = d
            // honour a fresh seek — do not snap the bar back to the pre-seek
            // position while the platform player is still landing it
            if (epochMillis() >= seekHoldUntil) pos = p
            if (dur > 0 && p >= dur - 0.4f && epochMillis() >= seekHoldUntil) {
                playing = false
                pos = 0f
                ended = true // player released — resume() must replay the cache
                player.stop()
                break
            }
            delay(250)
        }
    }

    /* device-voice reader: speak segment, await its callback, advance —
     * pause flips `playing`, the loop exits, resume restarts it from
     * [voiceSeg]. Watchdog + race-guard ported from the reader bar that
     * shipped in v1.21+ (bounded on every path — a chapter can never hang). */
    private suspend fun voiceLoop() {
        if (segments.isEmpty()) {
            playing = false
            return
        }
        var seg = voiceSeg.coerceIn(0, segments.lastIndex)
        while (playing && seg <= segments.lastIndex) {
            voiceSeg = seg
            val speakText = if (voiceLatin) latinSegments[seg] else segments[seg]
            val t0 = epochMillis()
            // WATCHDOG — a wedged TTS engine (failed init, missing voice pack,
            // a completion callback that never fires) can never strand the
            // reader: real speech never exceeds ~8 chars/second at any
            // supported speed, plus 8 s of engine slack.
            val budgetMs = ((speakText.length * 1000.0 / 8) / speed + 8000.0)
                .coerceIn(12_000.0, 150_000.0).toLong()
            kotlinx.coroutines.withTimeoutOrNull(budgetMs) {
                kotlinx.coroutines.suspendCancellableCoroutine<Unit> { cont ->
                    ttsSpeak(speakText, langTag, speed) {
                        if (cont.isActive) cont.resumeWith(kotlin.Result.success(Unit))
                    }
                }
            }
            // RACE GUARD: a real voice reads at most ~25 chars/second. A
            // segment finishing far faster than that could not be read —
            // re-speak it (Romanized for Devanagari chapters; plain retry
            // otherwise). Max one retry per segment, then move on.
            val elapsed = epochMillis() - t0
            val minRealMs = segments[seg].length * 1000L / 45
            val retryKey = "$bookId:$chapter:$seg"
            if (segments[seg].length > 80 && elapsed < minRealMs &&
                voiceRetrySeg != retryKey
            ) {
                if (langTag.startsWith("ne") && !voiceLatin) {
                    voiceLatin = true
                }
                voiceRetrySeg = retryKey
                continue
            }
            voiceRetrySeg = ""
            if (!playing) return
            seg++
            voiceSeg = seg
        }
        if (playing) { // finished the whole chapter
            playing = false
            voiceSeg = 0
        }
    }
}

/* Chapter text split into TTS-sized chunks (verses kept intact, ≤700 chars)
 * so even Psalms 119 reads through without tripping the engine string limits.
 * Every chunk is passed through [sanitizeForSpeech] — TTS engines WITHOUT a
 * voice for the verse's language silently drop the letters and ANNOUNCE the
 * punctuation by name ("comma … comma … question mark"). With the punctuation
 * stripped the engine either reads the words or stays silent. */
private fun sanitizeForSpeech(text: String): String {
    val sb = StringBuilder(text.length)
    for (i in text.indices) {
        val ch = text[i]
        when {
            ch.isLetterOrDigit() || ch.isWhitespace() -> sb.append(ch)
            (ch == '\'' || ch == '-') && i > 0 && i < text.length - 1 &&
                text[i - 1].isLetterOrDigit() && text[i + 1].isLetterOrDigit() -> sb.append(ch)
            // anything else (punctuation, symbols, zero-width marks) is dropped
        }
    }
    return sb.toString().replace(Regex("\\s+"), " ").trim()
}

private fun voiceSegments(verses: List<BibleVerse>): List<String> {
    val out = mutableListOf<String>()
    val sb = StringBuilder()
    for (v in verses) {
        val piece = sanitizeForSpeech(v.text.trim()) + " "
        if (piece.isBlank()) continue
        if (sb.length + piece.length > 700 && sb.isNotEmpty()) {
            out.add(sb.toString().trim()); sb.clear()
        }
        sb.append(piece)
    }
    if (sb.isNotEmpty()) out.add(sb.toString().trim())
    return out.filter { it.isNotBlank() }
}
