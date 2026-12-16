package org.openwild.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IdSubmissionTest {
    private val base = IdSubmission.Payload(
        verdict = IdSubmission.Verdict.CORRECT,
        deviceTop = listOf("Hibiscus rosa-sinensis" to 0.62, "Hibiscus syriacus" to 0.1),
        online = listOf(Triple("plantnet", "Hibiscus rosa-sinensis", 0.81)),
        onlineTop = "Hibiscus rosa-sinensis",
        highConfidence = true,
    )

    @Test fun correctVerdictNamesTheOnlineAnswer() {
        val f = IdSubmission.fields(base)
        assertEquals("online_id", f["kind"])
        assertEquals("correct", f["verdict"])
        assertEquals("Hibiscus rosa-sinensis", f["chosen"])
        assertEquals("Hibiscus rosa-sinensis 62%; Hibiscus syriacus 10%", f["top_matches"])
        assertEquals("plantnet: Hibiscus rosa-sinensis 81%", f["online_matches"])
        assertEquals("CC BY 4.0", f["license"])
        assertEquals("Anonymous", f["credit"])
        assertEquals("Hibiscus rosa-sinensis", IdSubmission.plantFor(base))
    }

    @Test fun wrongVerdictUsesWhatThePersonTyped() {
        val p = base.copy(verdict = IdSubmission.Verdict.WRONG, actual = "  Malvaviscus arboreus ")
        val f = IdSubmission.fields(p)
        assertEquals("", f["chosen"])
        assertEquals("Malvaviscus arboreus", f["suggested"])
        assertEquals("Malvaviscus arboreus", IdSubmission.plantFor(p))
    }

    @Test fun photoSharingIsOnByDefaultAndCanBeTurnedOff() {
        val on = IdSubmission.fields(base)
        assertEquals(true, on["consent"])
        assertEquals("CC BY 4.0", on["license"])
        val off = IdSubmission.fields(base.copy(sharePhotos = false))
        assertEquals(false, off["consent"])
        assertEquals("", off["license"])
    }

    @Test fun preciseLocationWithAccuracyWhenAvailable() {
        val none = IdSubmission.fields(base)
        assertFalse(none.containsKey("lat"))
        assertEquals(false, none["share_location"])
        val on = IdSubmission.fields(base.copy(lat = 10.1234567, lon = 20.9876543, accuracyM = 6.4))
        assertEquals(10.123457, on["lat"] as Double, 1e-9)
        assertEquals(20.987654, on["lon"] as Double, 1e-9)
        assertEquals(6, on["location_accuracy_m"])
        assertEquals("precise", on["location_precision"])
        assertEquals(true, on["share_location"])
        val bad = IdSubmission.fields(base.copy(lat = Double.NaN, lon = 20.9))
        assertFalse(bad.containsKey("lat"))
        assertFalse(IdSubmission.fields(base.copy(lat = 1.0, lon = 2.0)).containsKey("location_accuracy_m"))
    }

    @Test fun howSureAndBackground() {
        assertFalse(IdSubmission.fields(base).containsKey("how_sure"))
        assertEquals("none", IdSubmission.fields(base)["background"])
        val f = IdSubmission.fields(base.copy(sure = 4, background = IdSubmission.Background.LOCAL))
        assertEquals(4, f["how_sure"])
        assertEquals("local_knowledge", f["background"])
        assertFalse(IdSubmission.fields(base.copy(sure = 9)).containsKey("how_sure"))
        assertEquals(IdSubmission.Background.BOTANIST, IdSubmission.Background.of("botanist"))
        assertEquals(IdSubmission.Background.NONE, IdSubmission.Background.of("doctor"))
    }

    @Test fun submitterIsAOneWayHashNeverTheId() {
        val raw = "0123456789abcdef0123456789abcdef"
        val h = IdSubmission.submitterHash(raw)
        assertTrue(Regex("[0-9a-f]{64}").matches(h))
        assertEquals(h, IdSubmission.submitterHash(raw))
        assertNotEquals(h, IdSubmission.submitterHash("f" + raw.drop(1)))
        // Same value the inbox job computes (pipeline trust.hash_install_id).
        assertEquals("04ff66b8cbe1c799339aeef237ba7231f092e33536e62a2d02761e53a7b174c2", h)
        val f = IdSubmission.fields(base.copy(submitter = h))
        assertEquals(h, f["submitter"])
        assertFalse(f.values.any { it == raw })
        assertFalse(IdSubmission.fields(base.copy(submitter = raw)).containsKey("submitter"))
    }

    @Test fun carriesNoDeviceIdentifiers() {
        val keys = IdSubmission.fields(base.copy(lat = 1.0, lon = 2.0, submitter = IdSubmission.submitterHash("x"))).keys
        listOf("device", "device_id", "android_id", "imei", "serial", "ip", "gps", "exif", "install_id").forEach { assertFalse(keys.contains(it)) }
        assertTrue(keys.contains("consent"))
    }

    @Test fun observationDateAndClientIdAreSent() {
        val seen = ObservationDate.Seen(java.time.LocalDate.of(2026, 3, 9), 14, ObservationDate.FROM_PHOTO)
        val f = IdSubmission.fields(base.copy(observed = seen, clientId = "c".repeat(32)))
        assertEquals("2026-03-09", f["observed_on"])
        assertEquals(14, f["observed_hour"])
        assertEquals("photo", f["observed_source"])
        assertEquals("c".repeat(32), f["client_id"])
        val none = IdSubmission.fields(base.copy(observed = ObservationDate.Seen(java.time.LocalDate.of(2026, 3, 9), null, "submitted"), clientId = "bad"))
        assertFalse(none.containsKey("observed_hour"))
        assertFalse(none.containsKey("client_id"))
        assertFalse(IdSubmission.fields(base).containsKey("observed_on"))
    }

    @Test fun asksByItselfOnlyAfterAFinishedConfidentOnlineSearch() {
        assertTrue(IdSubmission.shouldPromptAfterOnline(finished = true, highConfidence = true, hasResult = true, inboxEnabled = true, alreadyPrompted = false))
        assertFalse(IdSubmission.shouldPromptAfterOnline(finished = false, highConfidence = true, hasResult = true, inboxEnabled = true, alreadyPrompted = false))
        assertFalse(IdSubmission.shouldPromptAfterOnline(finished = true, highConfidence = false, hasResult = true, inboxEnabled = true, alreadyPrompted = false))
        assertFalse(IdSubmission.shouldPromptAfterOnline(finished = true, highConfidence = true, hasResult = false, inboxEnabled = true, alreadyPrompted = false))
        assertFalse(IdSubmission.shouldPromptAfterOnline(finished = true, highConfidence = true, hasResult = true, inboxEnabled = false, alreadyPrompted = false))
        assertFalse(IdSubmission.shouldPromptAfterOnline(finished = true, highConfidence = true, hasResult = true, inboxEnabled = true, alreadyPrompted = true))
    }

    @Test fun quickSendWithoutAnAnswerIsUnsureNeverCorrect() {
        assertEquals(IdSubmission.Verdict.UNSURE, IdSubmission.verdictForSend(null, quick = true))
        assertEquals(IdSubmission.Verdict.WRONG, IdSubmission.verdictForSend(IdSubmission.Verdict.WRONG, quick = true))
        assertEquals(IdSubmission.Verdict.CORRECT, IdSubmission.verdictForSend(IdSubmission.Verdict.CORRECT, quick = true))
        assertEquals(null, IdSubmission.verdictForSend(null, quick = false))
        val f = IdSubmission.fields(base.copy(verdict = IdSubmission.Verdict.UNSURE))
        assertEquals("unsure", f["verdict"])
        assertEquals("", f["chosen"])
    }

    @Test fun sharingAndLocationStayOnByDefault() {
        assertTrue(base.sharePhotos)
        assertEquals(true, IdSubmission.fields(base.copy(lat = -8.5, lon = 115.2))["share_location"])
    }
}
