package com.lycaennaa.iosselectall

import android.accessibilityservice.AccessibilityServiceInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FlagsWithTouchExplorationTest {

    private val touchExploration = AccessibilityServiceInfo.FLAG_REQUEST_TOUCH_EXPLORATION_MODE
    private val otherFlags = AccessibilityServiceInfo.DEFAULT or
        AccessibilityServiceInfo.FLAG_SEND_MOTION_EVENTS

    @Test
    fun `enabling adds the flag and preserves other flags`() {
        val result = flagsWithTouchExploration(otherFlags, enabled = true)
        assertTrue(result and touchExploration != 0)
        assertEquals(otherFlags or touchExploration, result)
    }

    @Test
    fun `disabling removes the flag and preserves other flags`() {
        val result = flagsWithTouchExploration(otherFlags or touchExploration, enabled = false)
        assertFalse(result and touchExploration != 0)
        assertEquals(otherFlags, result)
    }

    @Test
    fun `enabling when already enabled is a no-op`() {
        val flags = otherFlags or touchExploration
        assertEquals(flags, flagsWithTouchExploration(flags, enabled = true))
    }

    @Test
    fun `disabling when already disabled is a no-op`() {
        assertEquals(otherFlags, flagsWithTouchExploration(otherFlags, enabled = false))
    }
}
