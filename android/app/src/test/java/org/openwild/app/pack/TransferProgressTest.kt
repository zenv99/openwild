package org.openwild.app.pack

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TransferProgressTest {
    @Test
    fun knownSizeGivesPercent() {
        val p = TransferProgress(120_000_000, 290_000_000)
        assertTrue(p.known)
        assertEquals(41, p.percent)
        assertEquals("120 of 290 MB", ByteSize.formatRange(p.bytesDone, p.bytesTotal))
    }

    @Test
    fun unknownSizeHasNoPercent() {
        val p = TransferProgress(bytesDone = 12_000_000, bytesTotal = 0)
        assertFalse(p.known)
        assertNull(p.percent)
        assertNull(p.fraction)
        assertEquals("12 MB", ByteSize.format(p.bytesDone))
    }

    @Test
    fun finishedIsOneHundred() {
        val p = TransferProgress(290_000_000, 290_000_000)
        assertEquals(100, p.percent)
        assertEquals(1f, p.fraction)
    }

    @Test
    fun gigabytesShareOneUnit() {
        assertEquals("1.2 of 3.4 GB", ByteSize.formatRange(1_200_000_000, 3_400_000_000))
    }

    @Test
    fun smallFilesUseKilobytes() {
        assertEquals("450 of 800 KB", ByteSize.formatRange(450_000, 800_000))
        assertEquals("12 B", ByteSize.format(12))
    }
}
