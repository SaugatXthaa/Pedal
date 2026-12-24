package com.scriptura.metropulse.tuner

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/* RingBufferTest — spec acceptance tests 7 & 8 plus the streaming cadence
 * and window-content guarantees. */
class RingBufferTest {

    @Test
    fun t7_freshBuffer_1024Samples_returnsZeroWindows() {
        val ring = RingBuffer(4096)
        val windows = ring.write(ShortArray(1024))
        assertEquals(0, windows, "not enough data yet")
        assertEquals(1024, ring.heldCount())
    }

    @Test
    fun t8_freshBuffer_8192Samples_returnsTwoWindows() {
        val ring = RingBuffer(4096)
        val windows = ring.write(ShortArray(8192))
        assertEquals(2, windows, "two complete 4096 windows")
        assertEquals(4096, ring.heldCount(), "ring holds the newest window")
    }

    @Test
    fun t9_exactFill_returnsOneWindow() {
        val ring = RingBuffer(4096)
        assertEquals(1, ring.write(ShortArray(4096)), "filling exactly to size completes one window")
    }

    @Test
    fun t10_streamingChunks_produceOneWindowPerChunkOnceFull() {
        val ring = RingBuffer(4096)
        val chunk = ShortArray(1024)
        assertEquals(0, ring.write(chunk), "chunk 1 (fill 1024)")
        assertEquals(0, ring.write(chunk), "chunk 2 (fill 2048)")
        assertEquals(0, ring.write(chunk), "chunk 3 (fill 3072)")
        assertEquals(1, ring.write(chunk), "chunk 4 → first full window")
        // steady state: EVERY non-empty chunk refreshes the window — one
        // detection per ~23 ms of audio at 44100 Hz (≥ 30 fps cadence)
        assertEquals(1, ring.write(chunk), "chunk 5")
        assertEquals(1, ring.write(chunk), "chunk 6")
        assertEquals(1, ring.write(ShortArray(1)), "even a single sample refreshes")
    }

    @Test
    fun t11_readWindow_returnsNewestSamplesInOrder() {
        val ring = RingBuffer(8)
        val data = shortArrayOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12)
        assertEquals(1, ring.write(data, 0, 8))          // 1..8
        var w = ring.readWindow()
        assertTrue(w.contentEquals(shortArrayOf(1, 2, 3, 4, 5, 6, 7, 8)), "first window")
        assertEquals(1, ring.write(data, 8, 4))          // append 9..12 → newest 8
        w = ring.readWindow()
        assertTrue(w.contentEquals(shortArrayOf(5, 6, 7, 8, 9, 10, 11, 12)), "slid window keeps the newest samples in order")
    }

    @Test
    fun t12_zeroLengthWrite_returnsZero() {
        val ring = RingBuffer(4096)
        assertEquals(0, ring.write(ShortArray(0)))
        assertEquals(0, ring.write(ShortArray(16), offset = 16, length = 0))
        assertEquals(0, ring.heldCount())
    }

    @Test
    fun t13_reset_emptiesTheAccumulator() {
        val ring = RingBuffer(4096)
        ring.write(ShortArray(2048))
        ring.reset()
        assertEquals(0, ring.heldCount())
        assertEquals(0, ring.write(ShortArray(1024)))
    }
}
