package com.lycaennaa.iosselectall

import kotlin.math.hypot

/**
 * Pure double-tap detection over ACTION_DOWN positions only.
 *
 * The service delegates every press to the app on DOWN, after which the
 * framework stops delivering motion events, so DOWN is the only event
 * available to judge a double-tap from. The detector keeps the most
 * recent tap and reports whether a new tap pairs with it.
 */
class DoubleTapDetector(
    private val windowMs: Long,
    private val maxDistancePx: Float,
) {
    private var lastTimeMs: Long? = null
    private var lastX: Float = 0f
    private var lastY: Float = 0f

    /** Returns true when this tap is the second tap of a double-tap. */
    fun onDown(timeMs: Long, x: Float, y: Float): Boolean {
        val previousTimeMs = lastTimeMs
        if (previousTimeMs != null &&
            timeMs - previousTimeMs in 0..windowMs &&
            hypot(x - lastX, y - lastY) <= maxDistancePx
        ) {
            clear()
            return true
        }
        lastTimeMs = timeMs
        lastX = x
        lastY = y
        return false
    }

    /** Forget any pending first tap (e.g. multi-touch or cancel). */
    fun clear() {
        lastTimeMs = null
    }
}
