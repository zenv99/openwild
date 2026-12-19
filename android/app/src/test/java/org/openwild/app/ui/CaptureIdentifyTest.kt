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
    fun morePhotosStayOptionalUpToTheMaximum() {
        assertEquals(5, CaptureIdentify.MAX_PHOTOS)
        for (n in 0 until CaptureIdentify.MAX_PHOTOS) assertTrue(CaptureIdentify.canAddPhoto(n))
        assertFalse(CaptureIdentify.canAddPhoto(CaptureIdentify.MAX_PHOTOS))
        assertFalse(CaptureIdentify.showOptionalMoreHint(0))
        assertTrue(CaptureIdentify.showOptionalMoreHint(1))
        assertTrue(CaptureIdentify.showOptionalMoreHint(CaptureIdentify.MAX_PHOTOS - 1))
        assertFalse(CaptureIdentify.showOptionalMoreHint(CaptureIdentify.MAX_PHOTOS))
    }
}
