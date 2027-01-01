package org.openwild.app.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import kotlinx.coroutines.delay
import org.json.JSONObject
import org.openwild.app.core.Abort
import org.openwild.app.core.OnlineBudget
import org.openwild.app.core.OnlineException
import org.openwild.app.core.OnlineFailure
import org.openwild.app.core.blockingOnline

/**
 * OpenWild deep check, one source of "Identify online": a slower, more careful identification in the cloud.
 * The photos go to OpenWild's private inbox only after the person agreed once, are compared there against
 * thousands of real, community-confirmed photos, and are deleted after the check unless the person chose to
 * share them. The upload and the wait each have a hard limit; the screen never waits on this source alone.
 */
class OnlineCheck(private val app: Context, private val tokenProvider: () -> String? = { null }) {
    private val prefs get() = app.getSharedPreferences("contribute", Context.MODE_PRIVATE)

    val available: Boolean get() = PhotoInbox.enabled
    val unlocked: Boolean get() = tokenProvider() != null
    val optedIn: Boolean get() = prefs.getBoolean("online_ok", false)
    val share: Boolean get() = prefs.getBoolean("online_share", false)

    fun optIn(share: Boolean) = prefs.edit().putBoolean("online_ok", true).putBoolean("online_share", share).apply()
    fun optOut() = prefs.edit().putBoolean("online_ok", false).putBoolean("online_share", false).apply()

    /** Uploads the photos; returns the scan id. Throws on failure or after [OnlineBudget.DEEP_UPLOAD_MS]. */
    suspend fun upload(regionId: String, photos: List<Photo>, offlineTop: String, progress: (Int, Int) -> Unit): String {
        val unlockToken = tokenProvider() ?: throw OnlineException(OnlineFailure.PAYMENT_REQUIRED, "Unlock required")
        val pairs = org.openwild.app.core.OnlineConfirm.pickForUpload(photos, 6) { it.part.name }
            .map { it.bitmap to it.part.name.lowercase() }
        val shareNow = share
        return blockingOnline(OnlineBudget.DEEP_UPLOAD_MS) { abort ->
            PhotoInbox.sendScan(regionId, pairs, offlineTop, shareNow, abort, unlockToken, progress)
        }
    }

    /**
     * Waits for the answer to scan [id]. Short polls, each with its own limit; a few failed polls in a row
     * or [OnlineBudget.DEEP_WAIT_MS] without an answer end the wait with a clear reason.
     */
    suspend fun await(id: String): JSONObject {
        val since = System.currentTimeMillis()
        delay(OnlineBudget.DEEP_FIRST_POLL_MS)
        var failures = 0
        var last: OnlineFailure = OnlineFailure.TIMED_OUT
        while (System.currentTimeMillis() - since < OnlineBudget.DEEP_WAIT_MS) {
            val unlockToken = tokenProvider() ?: throw OnlineException(OnlineFailure.PAYMENT_REQUIRED, "Unlock required")
            val r = runCatching { blockingOnline(OnlineBudget.DEEP_POLL_CALL_MS) { a: Abort -> PhotoInbox.scanResult(id, a, unlockToken) } }
            r.exceptionOrNull()?.let { e ->
                if (e is kotlinx.coroutines.CancellationException && e !is kotlinx.coroutines.TimeoutCancellationException) throw e
                failures++
                last = OnlineFailure.fromThrowable(e)
                if (failures >= OnlineBudget.DEEP_POLL_FAILURES) throw OnlineException(last)
            }
            r.getOrNull()?.let { json ->
                if (json.optString("status") == "done") return json
                throw OnlineException(OnlineFailure.FAILED, json.optString("error"))
            }
            if (r.isSuccess) failures = 0
            delay(OnlineBudget.DEEP_POLL_MS)
        }
        throw OnlineException(OnlineFailure.TIMED_OUT)
    }

    companion object {
        /** The deep check's ranked candidates. */
        fun candidates(j: JSONObject): List<Candidate> {
            val arr = j.optJSONArray("candidates") ?: return emptyList()
            return buildList {
                for (k in 0 until minOf(5, arr.length())) {
                    val c = arr.optJSONObject(k) ?: continue
                    val sci = c.optString("scientific_name")
                    if (sci.isBlank()) continue
                    add(
                        Candidate(
                            scientific = sci,
                            common = c.optString("common_name").takeIf { it.isNotBlank() },
                            score = c.optDouble("probability", c.optDouble("score", 0.0)),
                            exampleJpegB64 = c.optString("example_photo_jpeg_b64").takeIf { it.isNotBlank() },
                            exampleCredit = c.optString("example_credit").takeIf { it.isNotBlank() },
                            exampleIsGarden = c.optBoolean("example_is_garden"),
                        ),
                    )
                }
            }
        }
    }

    data class Candidate(
        val scientific: String, val common: String?, val score: Double,
        val exampleJpegB64: String?, val exampleCredit: String?, val exampleIsGarden: Boolean,
    )
}

internal fun decodeThumb(b64: String?): Bitmap? = b64?.takeIf { it.isNotBlank() }?.let {
    runCatching { Base64.decode(it, Base64.DEFAULT).let { b -> BitmapFactory.decodeByteArray(b, 0, b.size) } }.getOrNull()
}
