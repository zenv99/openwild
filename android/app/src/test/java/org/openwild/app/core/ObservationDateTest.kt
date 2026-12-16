package org.openwild.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

class ObservationDateTest {
    private val now = LocalDateTime.of(2026, 12, 15, 20, 30)

    @Test fun parsesExifTimeAndRejectsJunk() {
        assertEquals(LocalDateTime.of(2026, 3, 9, 14, 3, 22), ObservationDate.parseExif("2026:03:09 14:03:22"))
        assertNull(ObservationDate.parseExif("0000:00:00 00:00:00"))
        assertNull(ObservationDate.parseExif(""))
        assertNull(ObservationDate.parseExif(null))
    }

    @Test fun usesTheEarliestPlausiblePhotoTime() {
        val a = ObservationDate.Stamp(LocalDateTime.of(2026, 3, 9, 14, 0), ObservationDate.FROM_PHOTO)
        val b = ObservationDate.Stamp(LocalDateTime.of(2026, 3, 8, 9, 15), ObservationDate.FROM_PHOTO)
        val junk = ObservationDate.Stamp(LocalDateTime.of(1970, 1, 1, 0, 0), ObservationDate.FROM_PHOTO)
        val future = ObservationDate.Stamp(LocalDateTime.of(2030, 1, 1, 0, 0), ObservationDate.FROM_PHOTO)
        val s = ObservationDate.pick(listOf(a, null, junk, future, b), now)
        assertEquals(LocalDate.of(2026, 3, 8), s.date)
        assertEquals(9, s.hour)
        assertEquals("photo", s.source)
    }

    @Test fun cameraShotsCountAsCaptureTime() {
        val s = ObservationDate.pick(listOf(ObservationDate.Stamp(now.minusMinutes(2), ObservationDate.FROM_CAMERA)), now)
        assertEquals("capture", s.source)
        assertEquals(LocalDate.of(2026, 12, 15), s.date)
        assertEquals(20, s.hour)
    }

    @Test fun fallsBackToTheDayOfSendingWithNoHour() {
        val s = ObservationDate.pick(listOf(null, null), now)
        assertEquals(LocalDate.of(2026, 12, 15), s.date)
        assertNull(s.hour)
        assertEquals("submitted", s.source)
        assertEquals("submitted", ObservationDate.pick(emptyList(), now).source)
    }
}
