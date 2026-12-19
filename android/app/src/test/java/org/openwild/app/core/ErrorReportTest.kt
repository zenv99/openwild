package org.openwild.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ErrorReportTest {
    private val results = ErrorReport.Diagnostics(
        screen = ErrorReport.Screen.RESULTS, appVersion = "1.0.17", regionId = "MM", packVersion = 7,
        modelId = "bioclip", topMatch = "Thunbergia hederifolia", topScore = 41, tier = "LOW",
        photoCount = 2, onlineStatus = "plantnet:NO_CONNECTION, deep:NO_CONNECTION",
    )

    @Test fun needsReasonOrNote() {
        assertFalse(ErrorReport.canSend(null, ""))
        assertFalse(ErrorReport.canSend(null, "   "))
        assertTrue(ErrorReport.canSend(ErrorReport.Reason.APP_BUG, ""))
        assertTrue(ErrorReport.canSend(null, "crashed"))
    }

    @Test fun resultsReportCarriesSafeDiagnostics() {
        val f = ErrorReport.fields(ErrorReport.Reason.WRONG_MATCH, "  not this plant ", results).toMap()
        assertEquals("error_report", f["kind"])
        assertEquals("wrong_match", f["reason"])
        assertEquals("results", f["screen"])
        assertEquals("not this plant", f["note"])
        assertEquals("1.0.17", f["app_version"])
        assertEquals("MM", f["region"])
        assertEquals(7, f["pack_version"])
        assertEquals("Thunbergia hederifolia", f["top_match"])
        assertEquals(41, f["top_score"])
        assertEquals("LOW", f["tier"])
        assertEquals(2, f["photo_count"])
        assertEquals("plantnet:NO_CONNECTION, deep:NO_CONNECTION", f["online_status"])
        // No location unless the person opts in (added by the dialog only when ticked).
        assertFalse(f.containsKey("lat"))
        assertFalse(f.containsKey("lon"))
    }

    @Test fun aboutReportLeavesOutIdentificationFields() {
        val about = ErrorReport.Diagnostics(ErrorReport.Screen.ABOUT, "1.0.17", "MM", 7, null, null, null, null, null, null)
        val f = ErrorReport.fields(null, "screen froze", about).toMap()
        assertEquals("other", f["reason"])
        assertEquals("about", f["screen"])
        assertFalse(f.containsKey("top_match"))
        assertFalse(f.containsKey("online_status"))
        assertFalse(f.containsKey("model"))
    }

    @Test fun noteIsCapped() {
        val f = ErrorReport.fields(ErrorReport.Reason.OTHER, "x".repeat(5000), results).toMap()
        assertEquals(ErrorReport.MAX_NOTE, (f["note"] as String).length)
    }

    @Test fun onlineStatusCodes() {
        assertEquals("not_used", ErrorReport.onlineStatus(false, "off", "off"))
        assertEquals("running", ErrorReport.onlineStatus(true, "working", "off"))
        assertEquals("answered", ErrorReport.onlineStatus(true, "answered", "answered"))
        assertEquals("answered; deep:TIMED_OUT", ErrorReport.onlineStatus(true, "answered", "TIMED_OUT"))
        assertEquals("plantnet:NO_CONNECTION, deep:PAYMENT_REQUIRED", ErrorReport.onlineStatus(true, "NO_CONNECTION", "PAYMENT_REQUIRED"))
        assertEquals("plantnet:stopped", ErrorReport.onlineStatus(true, "stopped", "off"))
    }

    @Test fun copyTextAndInboxName() {
        val text = ErrorReport.copyText(ErrorReport.fields(ErrorReport.Reason.MISSING_PHOTO, "", results), 0)
        assertTrue(text.startsWith("OpenWild error report"))
        assertTrue(text.contains("reason: missing_photo"))
        assertTrue(text.endsWith("photos_attached: 0"))
        assertEquals("error report missing photo", ErrorReport.inboxName(ErrorReport.Reason.MISSING_PHOTO))
        assertEquals("error report other", ErrorReport.inboxName(null))
    }
}
