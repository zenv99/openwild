package org.openwild.app.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StartupGateTest {
    @Test
    fun startupStaysUpWhilePacksLoad() {
        assertFalse(StartupGate.canFinish(0, ready = false))
        assertFalse(StartupGate.canFinish(10_000, ready = false))
    }

    @Test
    fun startupNeverFlickersPastInUnderASecond() {
        assertTrue(StartupGate.MIN_VISIBLE_MS >= 2000)
        assertFalse(StartupGate.canFinish(900, ready = true))
        assertFalse(StartupGate.canFinish(StartupGate.MIN_VISIBLE_MS - 1, ready = true))
        assertTrue(StartupGate.canFinish(StartupGate.MIN_VISIBLE_MS, ready = true))
    }

    @Test
    fun loadingLineOnlyAfterAMoment() {
        assertTrue(StartupGate.STATUS_AFTER_MS in 800..StartupGate.MIN_VISIBLE_MS)
    }
}
