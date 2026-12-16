package org.openwild.app.core

import java.security.MessageDigest
import kotlin.math.round
import kotlin.math.roundToInt

/**
 * What "Send these photos to improve OpenWild" sends, besides the photos. Pure, so it is unit-tested.
 *
 * Where it goes is set in one place: the OpenWild relay (relay/wrangler.jsonc INBOX_REPO), which files each
 * one as reports/<region>/<plant>/<id>/ in the private inbox repository. The weekly inbox job turns it into a
 * candidate label, weighted by the sender's track record; a maintainer approves before any photo joins the
 * public library under CC BY 4.0.
 *
 * Defaults: photo sharing and precise location are on, each with a visible switch on the send screen and in
 * About. Precise coordinates go only to the private inbox; anything public shows at most a ~20 km cell, and
 * nothing for rare or protected plants. No account and no device ID: the sender is a hash of a random id the
 * app made for itself.
 */
object IdSubmission {
    /** The report kind the inbox job sees. */
    const val KIND = "online_id"
    const val LICENSE = "CC BY 4.0"
    /** Shared-preferences flag from 1.0.15: the person agreed once to publish their photos under [LICENSE]. */
    const val CONSENT_PREF = "submit_cc_by_ok"
    /** Share photos under [LICENSE] when sending (default on). */
    const val SHARE_PHOTOS_PREF = "submit_share_photos"
    /** Include the phone's precise location when sending (default on). */
    const val PRECISE_LOCATION_PREF = "submit_precise_location"
    /** The person's self-reported background ([Background.key]). */
    const val BACKGROUND_PREF = "submit_background"
    /** Hash prefix; the inbox job uses the same one (pipeline trust.py). */
    const val SUBMITTER_SALT = "openwild-submitter-v1:"

    enum class Verdict { CORRECT, WRONG, UNSURE }

    /** Self-reported, optional, no documents. Only a small head start; the track record decides trust. */
    enum class Background(val key: String) {
        NONE("none"), HOBBYIST("hobbyist"), GARDENER("gardener"), FORAGER("forager"),
        LOCAL("local_knowledge"), BOTANIST("botanist"), OTHER("other");

        companion object {
            fun of(key: String?): Background = entries.firstOrNull { it.key == key } ?: NONE
        }
    }

    /** "How sure are you?" from 1 (guessing) to 5 (certain). */
    val SURE_STEPS = 1..5

    data class Payload(
        val verdict: Verdict,
        /** On-device top results: scientific name to probability. */
        val deviceTop: List<Pair<String, Double>>,
        /** Online answers: source, scientific name, score. */
        val online: List<Triple<String, String, Double>>,
        val onlineTop: String,
        val highConfidence: Boolean,
        val actual: String = "",
        val note: String = "",
        val credit: String = "",
        val lat: Double? = null,
        val lon: Double? = null,
        /** Horizontal accuracy of the fix in metres, when the phone reports one. */
        val accuracyM: Double? = null,
        /** 1..5, or null when not answered. */
        val sure: Int? = null,
        val background: Background = Background.NONE,
        /** Photos shared under [LICENSE]. When false only the answers are sent. */
        val sharePhotos: Boolean = true,
        /** [submitterHash] of this install's random id, or "" to send none. */
        val submitter: String = "",
        /** When the plant was seen (see [ObservationDate]); null sends no date. */
        val observed: ObservationDate.Seen? = null,
        /** Random id made once per send, so a retry of the same send is never filed twice. */
        val clientId: String = "",
    )

    /**
     * Ask "Help improve OpenWild?" by itself once an online identification has finished with the existing
     * high-confidence flag (independent sources agree). Once per finished search; never while sources are
     * still working, and never when the inbox is not available.
     */
    fun shouldPromptAfterOnline(finished: Boolean, highConfidence: Boolean, hasResult: Boolean, inboxEnabled: Boolean, alreadyPrompted: Boolean): Boolean =
        finished && highConfidence && hasResult && inboxEnabled && !alreadyPrompted

    /** The quick prompt does not require "Is it right?". No answer is sent as unsure, never as a confirmation. */
    fun verdictForSend(chosen: Verdict?, quick: Boolean): Verdict? = chosen ?: if (quick) Verdict.UNSURE else null

    /** About 11 km. Kept for older callers; the photo inbox now gets the precise fix. */
    fun roundCoord(v: Double): Double = round(v * 10.0) / 10.0

    /** One-way hash of the app's random install id: the inbox can count a sender's record without the id. */
    fun submitterHash(installId: String): String =
        MessageDigest.getInstance("SHA-256").digest((SUBMITTER_SALT + installId).toByteArray())
            .joinToString("") { "%02x".format(it) }

    /** The plant the folder is named after: the confirmed online answer, or what the person typed. */
    fun plantFor(p: Payload): String = when (p.verdict) {
        Verdict.CORRECT -> p.onlineTop
        else -> p.actual.trim()
    }

    private fun validCoords(p: Payload): Boolean =
        p.lat != null && p.lon != null && p.lat.isFinite() && p.lon.isFinite() &&
            p.lat in -90.0..90.0 && p.lon in -180.0..180.0

    /** Report fields, all plain values. No device ID and no EXIF (photos are re-encoded). */
    fun fields(p: Payload): Map<String, Any> {
        val actual = p.actual.trim().take(120)
        val withLocation = validCoords(p)
        val out = linkedMapOf<String, Any>(
            "kind" to KIND,
            "verdict" to p.verdict.name.lowercase(),
            "predicted" to (p.deviceTop.firstOrNull()?.first ?: ""),
            "online_top" to p.onlineTop.take(160),
            "chosen" to if (p.verdict == Verdict.CORRECT) p.onlineTop.take(160) else "",
            "guess" to actual,
            "suggested" to if (p.verdict == Verdict.CORRECT) p.onlineTop.take(160) else actual,
            "note" to p.note.trim().take(500),
            "top_matches" to p.deviceTop.take(5).joinToString("; ") { "${it.first} ${(it.second * 100).roundToInt()}%" },
            "online_matches" to p.online.take(10).joinToString("; ") { "${it.first}: ${it.second} ${(it.third * 100).roundToInt()}%" },
            "high_confidence" to p.highConfidence,
            "background" to p.background.key,
            "credit" to p.credit.trim().take(60).ifBlank { "Anonymous" },
            "license" to if (p.sharePhotos) LICENSE else "",
            "consent" to p.sharePhotos,
            "share_location" to withLocation,
        )
        p.sure?.takeIf { it in SURE_STEPS }?.let { out["how_sure"] = it }
        if (withLocation) {
            // Precise: private inbox only. Public files get at most a 0.2-degree cell (pipeline geoprivacy.py).
            out["lat"] = round(p.lat!! * 1e6) / 1e6
            out["lon"] = round(p.lon!! * 1e6) / 1e6
            out["location_precision"] = "precise"
            p.accuracyM?.takeIf { it.isFinite() && it >= 0 }?.let { out["location_accuracy_m"] = it.roundToInt() }
        }
        if (Regex("[0-9a-f]{64}").matches(p.submitter)) out["submitter"] = p.submitter
        if (Regex("[0-9a-f]{32}").matches(p.clientId)) out["client_id"] = p.clientId
        p.observed?.let {
            out["observed_on"] = it.date.toString()
            it.hour?.let { h -> out["observed_hour"] = h }
            out["observed_source"] = it.source
        }
        return out
    }
}
