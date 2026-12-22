package com.lycaennaa.iosselectall

import org.junit.Assert.assertEquals
import org.junit.Test

class KeyguardActionTest {

    @Test
    fun `first read while locked suspends`() {
        assertEquals(KeyguardAction.SUSPEND, keyguardAction(previous = null, locked = true))
    }

    @Test
    fun `first read while unlocked restores`() {
        assertEquals(KeyguardAction.RESTORE, keyguardAction(previous = null, locked = false))
    }

    @Test
    fun `repeat read while locked is a no-op`() {
        assertEquals(KeyguardAction.NONE, keyguardAction(previous = true, locked = true))
    }

    @Test
    fun `repeat read while unlocked is a no-op`() {
        assertEquals(KeyguardAction.NONE, keyguardAction(previous = false, locked = false))
    }

    @Test
    fun `locking suspends`() {
        assertEquals(KeyguardAction.SUSPEND, keyguardAction(previous = false, locked = true))
    }

    @Test
    fun `unlocking restores`() {
        assertEquals(KeyguardAction.RESTORE, keyguardAction(previous = true, locked = false))
    }
}
