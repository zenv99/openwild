package org.openwild.app.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.openwild.app.core.Tier

class ResultsLayoutTest {
    @Test
    fun veryConfidentMatchKeepsTheOnDeviceResultOnTop() {
        assertFalse(ResultsLayout.leadWithOnlineCheck(Tier.HIGH))
    }

    @Test
    fun otherwiseCheckOnlineLeadsAndGuessesAreUnconfirmed() {
        assertTrue(ResultsLayout.leadWithOnlineCheck(Tier.MEDIUM))
        assertTrue(ResultsLayout.leadWithOnlineCheck(Tier.LOW))
        assertTrue(ResultsLayout.leadWithOnlineCheck(Tier.UNKNOWN))
    }
}
