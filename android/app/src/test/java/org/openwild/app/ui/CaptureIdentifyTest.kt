package org.openwild.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CaptureIdentifyTest {
    @Test
    fun identifyIsOfferedFromTheFirstPhoto() {
        assertFalse(CaptureIdentify.showIdentifyButton(0))
        assertFalse(CaptureIdentify.canIdentify(0))
        for (n in 1..CaptureIdentify.MAX_PHOTOS) {
            assertTrue("count $n", CaptureIdentify.showIdentifyButton(n))
            assertTrue("count $n", CaptureIdentify.canIdentify(n))
        }
    }

    @Test
    fun busyHidesNothingButDisablesIdentify() {
        assertTrue(CaptureIdentify.showIdentifyButton(1))
        assertFalse(CaptureIdentify.canIdentify(1, busy = true))
    }

    @Test
    fun anyNumberOfPhotosCanBeSubmitted() {
        // No five-photo cap: well past five photos, more can still be added and identified.
        assertTrue(CaptureIdentify.MAX_PHOTOS >= 20)
        for (n in 1..20) {
            assertTrue("count $n", CaptureIdentify.canAddPhoto(n))
            assertTrue("count $n", CaptureIdentify.canIdentify(n))
            assertTrue("count $n", CaptureIdentify.showOptionalMoreHint(n))
        }
        assertFalse(CaptureIdentify.showOptionalMoreHint(0))
    }
}
