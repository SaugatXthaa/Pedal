package com.scriptura.metropulse.tuner

/* RingBuffer — accumulates mic chunks into complete analysis windows.
 *
 * WHY THIS EXISTS: AudioRecord.read() on Android typically returns 128–512
 * samples per call (and the iOS render tap delivers ~512–1024) — never a
 * full 4096-sample YIN window in one call. The ring collects the stream and
 * always exposes the NEWEST `size` samples as the next analysis window.
 *
 * SEMANTICS (matches the spec's usage loop):
 *   while (recording) {
 *     val n = source.read(tempBuf)
 *     if (n > 0) {
 *       val windows = ringBuffer.write(tempBuf, 0, n)
 *       repeat(windows) {
 *         val window = ringBuffer.readWindow()
 *         val result = engine.process(window, source.sampleRate)
 *       }
 *     }
 *   }
 *
 *   - write() returns how many complete windows are ready:
 *       · fill phase (nothing handed out yet): 0 until the accumulated
 *         total reaches `size`; a bulk write can complete several windows
 *         at once (8192 fresh samples → 2 windows; 1024 → 0 windows).
 *       · steady state (ring holds `size` samples): every non-empty write
 *         refreshes the window and returns ≥ 1, so a fresh analysis window
 *         is produced after every mic chunk — with 1024-sample chunks at
 *         44100 Hz that is one detection per ~23 ms of audio (≥ 30 fps).
 *   - readWindow() returns the newest `size` samples, oldest sample first,
 *     newest sample last, as a fresh ShortArray; the ring keeps streaming
 *     (windows overlap in steady state — that is the point: low latency).
 *   - Consuming never clears the ring: the same data slides forward, so
 *     consecutive windows share samples — standard sliding-window analysis.
 */
class RingBuffer(private val size: Int = DEFAULT_SIZE) {

    private val buf = ShortArray(size)
    private var writePos = 0   // next write slot == oldest held sample (when full)
    private var fillLevel = 0  // samples held during the fill phase
    private var full = false   // true once the ring has held `size` samples

    /**
     * Append `length` samples from `data` starting at `offset`.
     * @return number of complete `size`-sample windows ready to read
     *         (0 when not enough data has arrived yet).
     */
    fun write(data: ShortArray, offset: Int = 0, length: Int = data.size - offset): Int {
        if (length <= 0 || offset < 0 || offset + length > data.size) return 0
        var pos = writePos
        for (i in 0 until length) {
            buf[pos] = data[offset + i]
            pos = (pos + 1) % size
        }
        writePos = pos
        return if (!full) {
            val room = size - fillLevel
            if (length < room) {
                fillLevel += length
                return 0
            }
            // crossing (or landing exactly on) the first full window; a bulk
            // write longer than the remaining room completes extra windows
            val extra = if (length > room) (length - room) / size else 0
            full = true
            fillLevel = size
            1 + extra
        } else {
            1 + (length - 1) / size
        }
    }

    /**
     * The newest `size` samples (call only when write() returned > 0).
     * Defensive on early calls: before the ring is full it returns the
     * samples held so far, zero-padded at the FRONT so the newest sample
     * stays last (time-aligned).
     */
    fun readWindow(): ShortArray {
        val out = ShortArray(size)
        if (full) {
            var pos = writePos
            for (i in 0 until size) {
                out[i] = buf[pos]
                pos = (pos + 1) % size
            }
        } else {
            val pad = size - fillLevel
            for (i in 0 until fillLevel) out[pad + i] = buf[i]
        }
        return out
    }

    /** samples currently held (for diagnostics/tests) */
    fun heldCount(): Int = if (full) size else fillLevel

    fun reset() {
        writePos = 0
        fillLevel = 0
        full = false
        buf.fill(0)
    }

    companion object {
        const val DEFAULT_SIZE = 4096
    }
}
