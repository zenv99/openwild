package org.openwild.app.core

import kotlin.math.round
import kotlin.math.roundToInt

/**
 * What "Send these photos to improve OpenWild" sends, besides the photos. Pure, so it is unit-tested.
 *
 * Where it goes is set in one place: the OpenWild relay (relay/wrangler.jsonc INBOX_REPO), which files each
 * one as reports/<region>/<plant>/<id>/ in the inbox repository. The weekly inbox job turns it into a
 * candidate label; a maintainer approves before any photo joins the public library under CC BY 4.0.
 */
object IdSubmission {
    /** The report kind the inbox job sees. */
    const val KIND = "online_id"
    const val LICENSE = "CC BY 4.0"
    /** Shared-preferences flag: the person agreed once to publish their photos under [LICENSE]. */
    const val CONSENT_PREF = "submit_cc_by_ok"

    enum class Verdict { CORRECT, WRONG, UNSURE }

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
    )

    /** About 11 km; never an exact spot. */
    fun roundCoord(v: Double): Double = round(v * 10.0) / 10.0

    /** The plant the folder is named after: the confirmed online answer, or what the person typed. */
    fun plantFor(p: Payload): String = when (p.verdict) {
        Verdict.CORRECT -> p.onlineTop
        else -> p.actual.trim()
    }

    /** Report fields, all plain values. No device ID, no exact location, no EXIF (photos are re-encoded). */
    fun fields(p: Payload): Map<String, Any> {
        val actual = p.actual.trim().take(120)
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
            "credit" to p.credit.trim().take(60).ifBlank { "Anonymous" },
            "license" to LICENSE,
            "consent" to true,
            "share_location" to (p.lat != null && p.lon != null),
        )
        if (p.lat != null && p.lon != null) {
            out["lat"] = roundCoord(p.lat)
            out["lon"] = roundCoord(p.lon)
        }
        return out
    }
}
