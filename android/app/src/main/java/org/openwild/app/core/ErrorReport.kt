package org.openwild.app.core

/**
 * The in-app "Report error" form: what the person picks, and the short, safe summary of the app state
 * that goes with it. Pure, so it is unit-tested. Nothing here sends anything.
 *
 * A report carries only what helps fix the problem: the reason, the person's note, the app version,
 * the region pack and its version, the on-device top match and score, the confidence tier, how many
 * photos were used, and the online search status or error code if one ran. No account, no phone ID,
 * no location unless the person ticks the location box.
 */
object ErrorReport {
    /** Where the report was started. */
    enum class Screen(val id: String) { RESULTS("results"), ABOUT("about") }

    /** Quick reason chips, in the order they are shown. [id] is what the inbox stores. */
    enum class Reason(val id: String) {
        WRONG_MATCH("wrong_match"),
        MISSING_PHOTO("missing_photo"),
        ONLINE_FAILED("online_failed"),
        APP_BUG("app_bug"),
        OTHER("other"),
    }

    /** The relay accepts at most 12 photos per report; a report never needs more than a few. */
    const val MAX_PHOTOS = 5
    const val MAX_NOTE = 1000
    const val KIND = "error_report"

    /** Send needs a reason, or at least a note if no chip was picked. */
    fun canSend(reason: Reason?, note: String): Boolean = reason != null || note.isNotBlank()

    /** Safe facts about the app state when the report was made. All optional except the screen. */
    data class Diagnostics(
        val screen: Screen,
        val appVersion: String,
        val regionId: String?,
        val packVersion: Int?,
        val modelId: String?,
        val topMatch: String?,
        val topScore: Int?,
        val tier: String?,
        val photoCount: Int?,
        /** "not_used", "running", "answered", or the error code(s), e.g. "plantnet:NO_CONNECTION". */
        val onlineStatus: String?,
    )

    /** Ordered key/value pairs for the report. Blank or missing values are left out. */
    fun fields(reason: Reason?, note: String, d: Diagnostics): List<Pair<String, Any>> {
        val out = ArrayList<Pair<String, Any>>()
        out += "kind" to KIND
        out += "reason" to (reason ?: Reason.OTHER).id
        out += "screen" to d.screen.id
        note.trim().take(MAX_NOTE).takeIf { it.isNotEmpty() }?.let { out += "note" to it }
        out += "app_version" to d.appVersion
        d.regionId?.takeIf { it.isNotBlank() }?.let { out += "region" to it }
        d.packVersion?.let { out += "pack_version" to it }
        d.modelId?.takeIf { it.isNotBlank() }?.let { out += "model" to it }
        d.topMatch?.takeIf { it.isNotBlank() }?.let { out += "top_match" to it }
        d.topScore?.let { out += "top_score" to it }
        d.tier?.takeIf { it.isNotBlank() }?.let { out += "tier" to it }
        d.photoCount?.let { out += "photo_count" to it }
        d.onlineStatus?.takeIf { it.isNotBlank() }?.let { out += "online_status" to it }
        return out
    }

    /**
     * The online search state as one short code for the report.
     * [plantNet] and [deep] are one of: off, working, answered, stopped, or an error code such as NO_CONNECTION.
     */
    fun onlineStatus(started: Boolean, plantNet: String, deep: String): String {
        if (!started) return "not_used"
        if (plantNet == "working" || deep == "working") return "running"
        if (plantNet == "answered" || deep == "answered") {
            val failed = listOf("plantnet" to plantNet, "deep" to deep).filter { it.second.isError() }
            return if (failed.isEmpty()) "answered" else "answered; " + failed.joinToString(", ") { "${it.first}:${it.second}" }
        }
        val parts = listOf("plantnet" to plantNet, "deep" to deep).filter { it.second != "off" }
        return if (parts.isEmpty()) "not_used" else parts.joinToString(", ") { "${it.first}:${it.second}" }
    }

    private fun String.isError() = this != "off" && this != "working" && this != "answered" && this != "stopped"

    /** Plain text of the report, for "Copy report" when the phone is offline or sending is off. */
    fun copyText(fields: List<Pair<String, Any>>, photosAttached: Int): String = buildString {
        append("OpenWild error report\n")
        fields.forEach { (k, v) -> append(k).append(": ").append(v).append('\n') }
        append("photos_attached: ").append(photosAttached).append('\n')
    }.trimEnd()

    /** Folder name in the inbox for a report: "error report <reason>", so error reports group together. */
    fun inboxName(reason: Reason?): String = "error report " + (reason ?: Reason.OTHER).id.replace('_', ' ')
}
