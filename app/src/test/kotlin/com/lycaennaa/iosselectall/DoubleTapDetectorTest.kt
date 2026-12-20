package com.lycaennaa.iosselectall

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DoubleTapDetectorTest {

    private fun detector(windowMs: Long = 300L, maxDistancePx: Float = 32f) =
        DoubleTapDetector(windowMs = windowMs, maxDistancePx = maxDistancePx)

    @Test
    fun `first tap is not a double tap`() {
        val detector = detector()
        assertFalse(detector.onDown(1_000L, 100f, 200f))
    }

    @Test
    fun `second tap within window and distance is a double tap`() {
        val detector = detector()
        assertFalse(detector.onDown(1_000L, 100f, 200f))
        assertTrue(detector.onDown(1_200L, 110f, 210f))
    }

    @Test
    fun `tap at the window boundary still counts`() {
        val detector = detector()
        assertFalse(detector.onDown(1_000L, 100f, 200f))
        assertTrue(detector.onDown(1_300L, 100f, 200f))
    }

    @Test
    fun `tap just past the window is not a double tap`() {
        val detector = detector()
        assertFalse(detector.onDown(1_000L, 100f, 200f))
        assertFalse(detector.onDown(1_301L, 100f, 200f))
    }

    @Test
    fun `tap at the distance boundary still counts`() {
        // 3-4-5 triangle scaled to the 32 px limit.
        val detector = detector()
        assertFalse(detector.onDown(1_000L, 0f, 0f))
        assertTrue(detector.onDown(1_100L, 19.2f, 25.6f))
    }

    @Test
    fun `tap just beyond the distance limit is not a double tap`() {
        val detector = detector()
        assertFalse(detector.onDown(1_000L, 0f, 0f))
        assertFalse(detector.onDown(1_100L, 0f, 33f))
    }

    @Test
    fun `a confirmed double tap consumes the pair, so a third tap starts fresh`() {
        val detector = detector()
        assertFalse(detector.onDown(1_000L, 100f, 200f))
        assertTrue(detector.onDown(1_100L, 100f, 200f))
        // The third tap must not pair with the second tap of the double-tap.
        assertFalse(detector.onDown(1_200L, 100f, 200f))
    }

    @Test
    fun `an expired tap is replaced, so the next tap can pair with the newer one`() {
        val detector = detector()
        assertFalse(detector.onDown(1_000L, 100f, 200f))
        assertFalse(detector.onDown(2_000L, 100f, 200f))
        assertTrue(detector.onDown(2_100L, 100f, 200f))
    }

    @Test
    fun `clear forgets the pending tap`() {
        val detector = detector()
        assertFalse(detector.onDown(1_000L, 100f, 200f))
        detector.clear()
        assertFalse(detector.onDown(1_100L, 100f, 200f))
    }

    @Test
    fun `a tap after a missed pair can still start a new pair`() {
        val detector = detector()
        assertFalse(detector.onDown(1_000L, 100f, 200f))
        // Too far away to be a double-tap, but it becomes the new first tap.
        assertFalse(detector.onDown(1_100L, 500f, 500f))
        assertTrue(detector.onDown(1_200L, 510f, 510f))
    }

    @Test
    fun `out-of-order timestamps do not count as a double tap`() {
        val detector = detector()
        assertFalse(detector.onDown(1_000L, 100f, 200f))
        assertFalse(detector.onDown(900L, 100f, 200f))
    }

    @Test
    fun `accepts a sequence of taps and reports exactly the paired ones`() {
        val detector = detector()
        val results = listOf(
            detector.onDown(1_000L, 100f, 200f),
            detector.onDown(1_100L, 100f, 200f), // double-tap
            detector.onDown(2_000L, 100f, 200f), // fresh first tap
            detector.onDown(2_100L, 100f, 200f), // double-tap
            detector.onDown(3_000L, 100f, 200f),
        )
        assertEquals(listOf(false, true, false, true, false), results)
    }
}
