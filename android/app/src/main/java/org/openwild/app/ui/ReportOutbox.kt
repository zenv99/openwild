package org.openwild.app.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.work.BackoffPolicy
import androidx.work.CoroutineWorker
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import org.json.JSONArray
import org.json.JSONObject
import org.openwild.app.core.OnlineFailure
import org.openwild.app.core.OutboxPolicy
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Reports and submissions the phone could not send (no signal, server busy). Stored in the app's private
 * storage as plain JPEG plus a JSON file (no EXIF), so they survive closing the app and restarting the phone.
 * [OutboxScheduler] retries them as soon as the phone is online, even if the app is closed; [flush] sends them.
 * A queued item carries a client_id, so one that did reach the inbox but was not confirmed is not filed twice.
 * Nothing here opens a connection except through [PhotoInbox].
 */
object ReportOutbox {
    private const val DIR = "report_outbox"
    private const val ATTEMPTS = "outbox_attempts"
    private val lock = Any()

    /** Saves a report (photos first, the JSON last, so a half-written folder is never sent). */
    fun enqueue(context: Context, regionId: String, plant: String, fields: JSONObject, photos: List<Pair<Bitmap, String>>) {
        val id = UUID.randomUUID().toString().take(12)
        val folder = File(context.filesDir, "$DIR/$id").apply { mkdirs() }
        val sent = JSONArray()
        photos.forEachIndexed { i, (bmp, part) ->
            val safe = part.lowercase().replace(Regex("[^a-z0-9]+"), "_").ifBlank { "field" }
            val name = "${i + 1}_$safe.jpg"
            File(folder, name).outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 85, it) }
            sent.put(JSONObject().put("file", name).put("part", safe))
        }
        val body = JSONObject(fields.toString())
            .put("region", regionId)
            .put("plant", plant)
            .put("queued_photos", sent)
            .put(ATTEMPTS, 0)
        if (!body.has("client_id")) body.put("client_id", UUID.randomUUID().toString().replace("-", ""))
        File(folder, "report.json").writeText(body.toString())
        runCatching { OutboxScheduler.schedule(context.applicationContext) }
    }

    private fun queued(context: Context): List<File> =
        File(context.filesDir, DIR).listFiles()?.filter { it.isDirectory && File(it, "report.json").isFile }.orEmpty()

    /** How many are waiting, including ones that stopped retrying and wait for "Send now". */
    fun pending(context: Context): Int = queued(context).size

    data class Flushed(val sent: Int, val retryLater: Int, val parked: Int)

    /**
     * Sends every queued item once. [manual] (the "Send now" button) also retries parked ones.
     * One run at a time, so the worker and the button never send the same item together.
     */
    fun flush(context: Context, manual: Boolean = false): Flushed = synchronized(lock) {
        if (!PhotoInbox.enabled) return Flushed(0, 0, 0)
        var sent = 0
        var later = 0
        var parked = 0
        for (dir in queued(context)) {
            val file = File(dir, "report.json")
            val meta = runCatching { JSONObject(file.readText()) }.getOrNull() ?: continue
            val attempts = meta.optInt(ATTEMPTS, 0)
            if (!manual && attempts >= OutboxPolicy.MAX_ATTEMPTS) { parked++; continue }
            try {
                sendDir(dir, meta)
                dir.deleteRecursively()
                sent++
            } catch (e: Exception) {
                val failure = OnlineFailure.fromThrowable(e)
                val used = if (OutboxPolicy.countsAsAttempt(failure)) attempts + 1 else attempts
                val next = OutboxPolicy.next(failure, attempts)
                meta.put(ATTEMPTS, if (next == OutboxPolicy.Next.PARK) maxOf(used, OutboxPolicy.MAX_ATTEMPTS) else used)
                runCatching { file.writeText(meta.toString()) }
                if (next == OutboxPolicy.Next.RETRY) later++ else parked++
            }
        }
        Flushed(sent, later, parked)
    }

    private fun sendDir(dir: File, fields: JSONObject) {
        val region = fields.getString("region")
        val plant = fields.optString("plant")
        val arr = fields.optJSONArray("queued_photos") ?: JSONArray()
        val photos = ArrayList<Pair<Bitmap, String>>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val name = o.optString("file")
            if (!name.matches(Regex("[A-Za-z0-9_.-]+"))) continue
            val file = File(dir, name)
            if (!file.isFile) continue
            val bmp = BitmapFactory.decodeFile(file.absolutePath) ?: continue
            photos += bmp to o.optString("part", "field")
        }
        fields.remove("queued_photos")
        fields.remove("plant")
        fields.remove(ATTEMPTS)
        try {
            PhotoInbox.sendReport(region, plant, fields, photos) { _, _ -> }
        } finally {
            photos.forEach { (bmp, _) -> bmp.recycle() }
        }
    }
}

/** Runs the outbox whenever the phone has a network, even after the app was closed or the phone restarted. */
object OutboxScheduler {
    private const val NAME = "report_outbox"

    fun schedule(context: Context) {
        val req = OneTimeWorkRequestBuilder<OutboxWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
            .build()
        // Appends behind a run in progress, so an item saved during a send is not missed.
        WorkManager.getInstance(context).enqueueUniqueWork(NAME, ExistingWorkPolicy.APPEND_OR_REPLACE, req)
    }
}

class OutboxWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val r = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { ReportOutbox.flush(applicationContext) }
        return if (r.retryLater > 0) Result.retry() else Result.success()
    }
}
