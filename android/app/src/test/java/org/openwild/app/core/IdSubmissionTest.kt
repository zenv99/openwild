package org.openwild.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    @Test fun locationIsOffByDefaultAndRoundedWhenOn() {
        val off = IdSubmission.fields(base)
        assertFalse(off.containsKey("lat"))
        assertEquals(false, off["share_location"])
        val on = IdSubmission.fields(base.copy(lat = -8.65432, lon = 115.21987))
        assertEquals(-8.7, on["lat"] as Double, 1e-9)
        assertEquals(115.2, on["lon"] as Double, 1e-9)
        assertEquals(true, on["share_location"])
    }

    @Test fun carriesNoDeviceIdentifiers() {
        val keys = IdSubmission.fields(base.copy(lat = 1.0, lon = 2.0)).keys
        listOf("device", "device_id", "android_id", "imei", "serial", "ip", "gps", "exif").forEach { assertFalse(keys.contains(it)) }
        assertTrue(keys.contains("consent"))
    }
}
