package org.openwild.app.core

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * When a plant was seen, for "Send these photos to improve OpenWild". Pure, so it is unit-tested.
 *
 * The date comes from the photo itself when it carries one (read before the photos are re-saved without any
 * EXIF), else from when the app's camera took it, else the day it is sent. Day precision, plus the hour when
 * it is known. The photos that leave the phone still carry no EXIF at all.
 */
object ObservationDate {
    const val FROM_PHOTO = "photo"
    const val FROM_CAMERA = "capture"
    const val FROM_SUBMISSION = "submitted"

    /** A moment and where it came from. */
    data class Stamp(val time: LocalDateTime, val source: String)

    data class Seen(val date: LocalDate, val hour: Int?, val source: String)

    private val EXIF = DateTimeFormatter.ofPattern("yyyy:MM:dd HH:mm:ss")

    /** "2026:12:15 14:03:22" (EXIF DateTimeOriginal) or null for anything else, including the "0000:00:00" fillers. */
    fun parseExif(text: String?): LocalDateTime? =
        runCatching { LocalDateTime.parse(text?.trim().orEmpty(), EXIF) }.getOrNull()

    /** A real date: not before 2000 and not in the future (clocks and files are sometimes wrong). */
    fun plausible(t: LocalDateTime, now: LocalDateTime): Boolean = t.year >= 2000 && !t.isAfter(now.plusDays(1))

    /** The earliest plausible photo moment, else the day of sending. */
    fun pick(stamps: List<Stamp?>, now: LocalDateTime): Seen {
        val best = stamps.filterNotNull().filter { plausible(it.time, now) }.minByOrNull { it.time }
        return if (best != null) Seen(best.time.toLocalDate(), best.time.hour, best.source)
        else Seen(now.toLocalDate(), null, FROM_SUBMISSION)
    }
}
