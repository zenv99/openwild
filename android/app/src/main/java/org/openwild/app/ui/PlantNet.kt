package org.openwild.app.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.openwild.app.BuildConfig
import org.openwild.app.R
import org.openwild.app.core.KingdomFilter
import org.openwild.app.core.Abort
import org.openwild.app.core.OnlineBudget
import org.openwild.app.core.OnlineException
import org.openwild.app.core.OnlineFailure
import org.openwild.app.core.PlantNetRequest
import org.openwild.app.core.blockingOnline
import org.openwild.app.ui.theme.Leaf
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.roundToInt

/**
 * Pl@ntNet source for "Identify online", reached through the OpenWild relay so the app holds no key. A photo
 * leaves the phone only when the person taps Identify online and the switch is on. Plants only. Offline results stay on screen.
 * Every call has a hard time limit and can be cancelled; the connection is closed when it is.
 */
class PlantNet(private val app: Context, private val tokenProvider: () -> String? = { null }) {
    data class Hit(val scientific: String, val common: String?, val score: Double, val imageUrls: List<String> = emptyList(), val imageCredit: String? = null)
    data class Answer(val hits: List<Hit>, val remaining: Int?)

    private val prefs = app.getSharedPreferences("plantnet", Context.MODE_PRIVATE)
    private val _enabled = MutableStateFlow(prefs.getBoolean("on", true))
    val enabled = _enabled.asStateFlow()

    fun setEnabled(on: Boolean) {
        prefs.edit().putBoolean("on", on).apply()
        _enabled.value = on
    }

    /** A random id made once on this phone so the relay can rate-limit per install. Not a device ID. */
    private fun installId(): String = InstallId.get(app)

    /** Whether this source takes part, or why not. */
    fun readiness(): OnlineFailure? = when {
        !_enabled.value -> OnlineFailure.NOT_SET_UP
        tokenProvider() == null -> OnlineFailure.PAYMENT_REQUIRED
        else -> null
    }

    /** One identification. Throws [OnlineException] (or a timeout) on any failure. */
    suspend fun identify(photos: List<Photo>): Answer {
        if (photos.isEmpty()) throw OnlineException(OnlineFailure.NOT_RECOGNIZED)
        // Encode before the clock starts for the network part; at most 5 photos, 1280 px, JPEG.
        val parts = withContext(Dispatchers.Default) {
            org.openwild.app.core.OnlineConfirm.pickForUpload(photos, 5) { it.part.name }
                .map { jpeg(it.bitmap) to PlantNetRequest.organ(it.part.name) }
        }
        return blockingOnline(OnlineBudget.PLANTNET_TOTAL_MS) { abort -> post(parts, abort) }
    }

    private fun post(parts: List<Pair<ByteArray, String>>, abort: Abort): Answer {
        val unlockToken = tokenProvider() ?: throw OnlineException(OnlineFailure.PAYMENT_REQUIRED, "Unlock required")
        val boundary = "ow" + System.nanoTime().toString(16)
        val conn = (URL(ENDPOINT).openConnection() as HttpURLConnection)
        abort.register { conn.disconnect() }
        try {
            val body = ByteArrayOutputStream().also { raw ->
                parts.forEachIndexed { i, (bytes, organ) ->
                    writePart(raw, boundary, "images", bytes, "p$i.jpg")
                    writeField(raw, boundary, "organs", organ)
                }
                raw.write("--$boundary--\r\n".toByteArray())
            }.toByteArray()
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.useCaches = false
            conn.connectTimeout = OnlineBudget.CONNECT_MS
            conn.readTimeout = OnlineBudget.READ_MS
            conn.setRequestProperty("Accept", "application/json")
            conn.setRequestProperty("User-Agent", "OpenWild/" + BuildConfig.VERSION_NAME)
            conn.setRequestProperty("X-Install-Id", installId())
            conn.setRequestProperty(org.openwild.app.core.OnlineUnlock.HEADER_NAME, unlockToken)
            conn.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
            conn.setFixedLengthStreamingMode(body.size)
            conn.outputStream.use { it.write(body) }
            val code = conn.responseCode
            val text = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            OnlineFailure.fromHttp(code)?.let { throw OnlineException(it, "Pl@ntNet $code") }
            val parsed = PlantNetRequest.parseIdentify(text)
                ?: throw OnlineException(if (runCatching { JSONObject(text) }.getOrNull() == null) OnlineFailure.FAILED else OnlineFailure.NOT_RECOGNIZED)
            return Answer(parsed.hits.map { Hit(it.scientific, it.common, it.score, it.imageUrls, it.imageCredit) }, parsed.remaining)
        } finally {
            conn.disconnect()
        }
    }

    private fun writeField(out: java.io.OutputStream, boundary: String, name: String, value: String) {
        out.write("--$boundary\r\nContent-Disposition: form-data; name=\"$name\"\r\n\r\n$value\r\n".toByteArray())
    }

    private fun writePart(out: java.io.OutputStream, boundary: String, name: String, bytes: ByteArray, filename: String) {
        out.write("--$boundary\r\nContent-Disposition: form-data; name=\"$name\"; filename=\"$filename\"\r\nContent-Type: image/jpeg\r\n\r\n".toByteArray())
        out.write(bytes)
        out.write("\r\n".toByteArray())
    }

    private fun jpeg(bitmap: Bitmap): ByteArray {
        val max = OnlineBudget.UPLOAD_MAX_SIDE
        val scale = max.toFloat() / maxOf(bitmap.width, bitmap.height).coerceAtLeast(1)
        val src = if (scale < 1f) {
            Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width * scale).toInt().coerceAtLeast(1),
                (bitmap.height * scale).toInt().coerceAtLeast(1),
                true,
            )
        } else bitmap
        val bytes = ByteArrayOutputStream()
        src.compress(Bitmap.CompressFormat.JPEG, 85, bytes)
        if (src !== bitmap) src.recycle()
        return bytes.toByteArray()
    }

    companion object {
        /** The OpenWild relay forwards to Pl@ntNet with its own key; nothing is stored there. */
        private const val ENDPOINT = "https://openwild-relay.q-21f.workers.dev/v1/plantnet"
    }
}

@Composable
fun PlantNetToggle(plantNet: PlantNet) {
    val on by plantNet.enabled.collectAsState()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        HorizontalDivider()
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(R.string.plantnet_title), style = MaterialTheme.typography.titleSmall)
                Text(
                    stringResource(R.string.plantnet_privacy),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = on,
                onCheckedChange = plantNet::setEnabled,
                colors = SwitchDefaults.colors(checkedTrackColor = Leaf),
            )
        }
        if (on) {
            Text(
                stringResource(R.string.plantnet_credit),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Load a Pl@ntNet HTTPS thumbnail. Allowed hosts only; used by the online result list and compare view. */
internal fun fetchRemoteImage(url: String, hops: Int = 0): ImageBitmap? {
    if (hops > 1 || !PlantNetRequest.isAllowedImageUrl(url)) return null
    return runCatching {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = false
            connectTimeout = 10_000
            readTimeout = 15_000
            setRequestProperty("Accept", "image/*")
        }
        try {
            val code = conn.responseCode
            if (code in 301..308) {
                val loc = conn.getHeaderField("Location") ?: return@runCatching null
                return@runCatching fetchRemoteImage(loc, hops + 1)
            }
            if (code != 200) return@runCatching null
            val len = conn.contentLength
            if (len > 1_500_000) return@runCatching null
            val bytes = conn.inputStream.use { it.readBytes() }
            if (bytes.size > 1_500_000) return@runCatching null
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        } finally {
            conn.disconnect()
        }
    }.getOrNull()
}

