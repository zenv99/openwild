package org.openwild.app.ui

import android.content.Context
import android.graphics.Bitmap
import org.json.JSONArray
import org.json.JSONObject
import org.openwild.app.BuildConfig
import org.openwild.app.core.Abort
import org.openwild.app.core.OnlineBudget
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * Sends a user's plant photos to the OpenWild photo inbox (a private GitHub repository), only after the
 * user has agreed on the permission screen. A bot checks each submission and adds it to the library.
 *
 * The app holds no key. Everything goes through the OpenWild relay (relay/ in this repo), which checks each
 * upload, picks the file names itself and writes them to the inbox with its own short-lived credential.
 * Each upload is: begin (the relay picks the folder and returns a ticket), the photos one by one, then the
 * small JSON last, so the bot only ever picks up complete submissions.
 *
 * What is sent, and nothing else: the photos (re-encoded as plain JPEG, so no GPS position, time or camera
 * serial), the plant's name, the region, the growth stage of each photo, the name the user wants credited,
 * and the app version. No account, no device ID, no location.
 */
object PhotoInbox {
    /** True when this build may send photos (release builds; debug builds only with -PinboxDebug=true). */
    val enabled: Boolean get() = BuildConfig.INBOX_ENABLED && BuildConfig.ALLOW_NETWORK

    private const val RELAY = "https://openwild-relay.q-21f.workers.dev"
    private const val RELAY_HOST = "openwild-relay.q-21f.workers.dev"
    private const val MAX_SIDE = 1600
    private const val MAX_JPEG_BYTES = 4 * 1024 * 1024

    /**
     * Upload [photos]; calls [progress] with (done, total). Returns the number of photos sent.
     */
    fun send(
        context: Context,
        regionId: String,
        scientificName: String,
        credit: String,
        photos: List<Contribute.StagedPhoto>,
        progress: (Int, Int) -> Unit,
    ): Int {
        val (_, ticket) = begin("submission", regionId, scientificName)
        val sent = JSONArray()
        photos.forEachIndexed { k, p ->
            val bmp = Contribute.decodeUpright(context, p.uri, MAX_SIDE) ?: return@forEachIndexed
            val bytes = jpegBytes(bmp, 85)   // fresh JPEG: carries no EXIF at all
            bmp.recycle()
            putPhoto(ticket, k + 1, p.stage, bytes)
            sent.put(JSONObject().put("n", k + 1).put("tag", p.stage))
            progress(sent.length(), photos.size)
        }
        if (sent.length() == 0) return 0
        finish(JSONObject().put("ticket", ticket).put("photos", sent).put("credit", credit.take(60)))
        return sent.length()
    }

    /**
     * Small text feedback (a yes/no on a photo, a review, a correction), only after the user agreed.
     * Goes to feedback/<region>/<species>/<id>.json; the bot reads these once a week.
     */
    fun sendFeedback(regionId: String, scientificName: String, kind: String, fields: JSONObject) {
        val body = JSONObject().put("region", regionId).put("species", scientificName).put("kind", kind)
            .put("fields", JSONObject(fields.toString())).put("app_version", BuildConfig.VERSION_NAME)
        request("POST", "/v1/feedback", "application/json", body.toString().toByteArray())
    }

    /**
     * A wrong-ID report or a correction, with the photos that were identified (re-encoded: no GPS, time or
     * camera data). The bot checks it weekly; good photos of the named plant go into the library, which is
     * how the app learns from its mistakes. Goes to reports/<region>/<plant>/<id>/.
     */
    fun sendReport(regionId: String, plant: String, fields: JSONObject, photos: List<Pair<Bitmap, String>>, progress: (Int, Int) -> Unit): Int {
        val (_, ticket) = begin("report", regionId, plant)
        val sent = JSONArray()
        photos.forEachIndexed { k, (bmp, part) ->
            val bytes = jpegBytes(bmp, 85)
            putPhoto(ticket, k + 1, part, bytes)
            sent.put(JSONObject().put("n", k + 1).put("tag", part))
            progress(k + 1, photos.size)
        }
        finish(JSONObject().put("ticket", ticket).put("photos", sent).put("fields", JSONObject(fields.toString())))
        return sent.length()
    }

    /**
     * Online check (opt-in): uploads the photos being identified to scans/<id>/ and returns the scan id.
     * The cloud check answers in scans/<id>/result.json (read with [scanResult]); the photos are deleted
     * there once checked unless [share] is true (the user agreed OpenWild may keep them for the library).
     */
    fun sendScan(
        regionId: String, photos: List<Pair<Bitmap, String>>, offlineTop: String, share: Boolean,
        abort: Abort? = null, unlockToken: String? = null, progress: (Int, Int) -> Unit,
    ): String {
        val (id, ticket) = begin("scan", regionId, "", abort, unlockToken)
        val sent = JSONArray()
        photos.take(6).forEachIndexed { k, (bmp, part) ->
            if (abort?.fired == true) throw java.io.InterruptedIOException("cancelled")
            val bytes = jpegBytes(bmp, 85, OnlineBudget.UPLOAD_MAX_SIDE)
            putPhoto(ticket, k + 1, part, bytes, abort)
            sent.put(JSONObject().put("n", k + 1).put("tag", part))
            progress(k + 1, minOf(photos.size, 6))
        }
        finish(JSONObject().put("ticket", ticket).put("photos", sent).put("offline_top", offlineTop.take(200)).put("share", share), abort)
        return id
    }

    /** The answer for scan [id], or null while it is still being checked. */
    fun scanResult(id: String, abort: Abort? = null, unlockToken: String? = null): JSONObject? {
        require(Regex("[0-9a-f]{16}").matches(id))
        val (code, text) = call("GET", "/v1/scan/$id", null, null, abort, unlockToken)
        return when (code) {
            200 -> JSONObject(text)
            404 -> null
            else -> throw org.openwild.app.core.OnlineException(
                org.openwild.app.core.OnlineFailure.fromHttp(code) ?: org.openwild.app.core.OnlineFailure.FAILED, "Check failed ($code)",
            )
        }
    }

    private fun scaleDown(b: Bitmap, maxSide: Int = MAX_SIDE): Bitmap {
        val m = maxOf(b.width, b.height)
        if (m <= maxSide) return b
        val f = maxSide.toFloat() / m
        return Bitmap.createScaledBitmap(b, maxOf(1, (b.width * f).toInt()), maxOf(1, (b.height * f).toInt()), true)
    }

    /** Re-encoded JPEG with no EXIF, at most [MAX_JPEG_BYTES]. */
    internal fun jpegBytes(bmp: Bitmap, quality: Int, startSide: Int = MAX_SIDE): ByteArray {
        var src = scaleDown(bmp, startSide)
        var maxSide = startSide
        var q = quality
        var bytes: ByteArray
        try {
            while (true) {
                bytes = ByteArrayOutputStream().use { out ->
                    src.compress(Bitmap.CompressFormat.JPEG, q, out)
                    out.toByteArray()
                }
                if (bytes.size <= MAX_JPEG_BYTES) return bytes
                if (q > 50) {
                    q -= 10
                    continue
                }
                if (maxSide <= 640) return bytes
                maxSide = (maxSide * 3) / 4
                val next = scaleDown(bmp, maxSide)
                if (src !== bmp && src !== next) src.recycle()
                src = next
                q = quality
            }
        } finally {
            if (src !== bmp) src.recycle()
        }
    }

    /** Starts an upload; the relay picks the folder. Returns (id, ticket). */
    private fun begin(type: String, regionId: String, name: String, abort: Abort? = null, unlockToken: String? = null): Pair<String, String> {
        val body = JSONObject().put("type", type).put("region", regionId).put("name", name)
        val r = JSONObject(request("POST", "/v1/begin", "application/json", body.toString().toByteArray(), abort = abort, unlockToken = unlockToken))
        return r.getString("id") to r.getString("ticket")
    }

    private fun putPhoto(ticket: String, n: Int, tag: String, jpeg: ByteArray, abort: Abort? = null) {
        val safeTag = tag.lowercase().replace(Regex("[^a-z0-9_]"), "_").take(24)
        request("PUT", "/v1/photo?n=$n&tag=$safeTag", "image/jpeg", jpeg, ticket, abort)
    }

    private fun finish(body: JSONObject, abort: Abort? = null) {
        body.put("app_version", BuildConfig.VERSION_NAME)
        request("POST", "/v1/finish", "application/json", body.toString().toByteArray(), abort = abort)
    }

    /** One request that must succeed; returns the response body. */
    private fun request(method: String, path: String, type: String, body: ByteArray, ticket: String? = null, abort: Abort? = null, unlockToken: String? = null): String {
        val (code, text) = call(method, path, type to body, ticket, abort, unlockToken)
        if (code !in 200..299) throw org.openwild.app.core.OnlineException(
            org.openwild.app.core.OnlineFailure.fromHttp(code) ?: org.openwild.app.core.OnlineFailure.FAILED, "Upload failed ($code)",
        )
        return text
    }

    private fun call(method: String, path: String, body: Pair<String, ByteArray>?, ticket: String?, abort: Abort? = null, unlockToken: String? = null): Pair<Int, String> {
        val url = URL(RELAY + path)
        require(url.host == RELAY_HOST && url.protocol == "https")
        val conn = url.openConnection() as HttpURLConnection
        abort?.register { conn.disconnect() }
        try {
            conn.requestMethod = method
            conn.connectTimeout = OnlineBudget.CONNECT_MS
            conn.readTimeout = OnlineBudget.READ_MS
            conn.useCaches = false
            conn.setRequestProperty("Accept", "application/json")
            conn.setRequestProperty("User-Agent", "OpenWild/${BuildConfig.VERSION_NAME}")
            if (ticket != null) conn.setRequestProperty("X-Upload-Ticket", ticket)
            if (unlockToken != null) conn.setRequestProperty(org.openwild.app.core.OnlineUnlock.HEADER_NAME, unlockToken)
            if (body != null) {
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", body.first)
                conn.setFixedLengthStreamingMode(body.second.size)
                conn.outputStream.use { it.write(body.second) }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
            return code to text
        } finally {
            conn.disconnect()
        }
    }
}
