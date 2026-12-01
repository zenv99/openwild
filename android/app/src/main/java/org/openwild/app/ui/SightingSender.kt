package org.openwild.app.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.openwild.app.R
import org.openwild.app.pack.Location
import java.util.UUID
import kotlin.math.round
import kotlin.math.roundToInt

/**
 * "Report a sighting" when nothing matches. Photos go only to the OpenWild inbox, after an
 * explicit send. If the inbox cannot be reached, the sighting waits on the phone.
 */
class SightingSender internal constructor(private val ask: (Request) -> Unit) {
    data class Request(
        val regionId: String,
        val fields: JSONObject,
        val photos: List<Photo>,
    )

    val enabled: Boolean get() = PhotoInbox.enabled

    fun send(r: Request) = ask(r)
}

@Composable
fun rememberSightingSender(onSent: () -> Unit = {}): SightingSender {
    val context = LocalContext.current
    var pending by remember { mutableStateOf<SightingSender.Request?>(null) }
    val sender = remember { SightingSender { pending = it } }
    pending?.let { p ->
        val prefs = context.getSharedPreferences("contribute", Context.MODE_PRIVATE)
        var note by remember(p) { mutableStateOf("") }
        var credit by remember(p) { mutableStateOf(prefs.getString("credit", "") ?: "") }
        var rememberCredit by remember(p) { mutableStateOf(prefs.getBoolean("remember_credit", credit.isNotBlank())) }
        var shareLocation by remember(p) { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text(stringResource(R.string.sighting_title)) },
            text = {
                Column(
                    Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(stringResource(R.string.sighting_body, p.photos.size), style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it.take(500) },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(stringResource(R.string.report_note)) },
                        minLines = 2,
                    )
                    OutlinedTextField(
                        value = credit,
                        onValueChange = { credit = it.take(60) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(stringResource(R.string.report_credit)) },
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = rememberCredit, onCheckedChange = { rememberCredit = it })
                        Text(stringResource(R.string.sighting_remember), style = MaterialTheme.typography.bodySmall)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = shareLocation, onCheckedChange = { shareLocation = it })
                        Text(stringResource(R.string.report_location_opt_in), style = MaterialTheme.typography.bodySmall)
                    }
                    Text(stringResource(R.string.sighting_consent), style = MaterialTheme.typography.bodySmall)
                    Text(stringResource(R.string.sighting_not_sent), style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                Button(onClick = {
                    val req = p
                    val noteNow = note.trim()
                    val creditNow = credit.trim()
                    val rememberNow = rememberCredit
                    val locOn = shareLocation
                    pending = null
                    prefs.edit()
                        .putBoolean("remember_credit", rememberNow)
                        .apply {
                            if (rememberNow) putString("credit", creditNow) else remove("credit")
                        }
                        .apply()
                    val fields = JSONObject(req.fields.toString())
                        .put("kind", "sighting")
                        .put("note", noteNow)
                        .put("credit", creditNow.ifBlank { "Anonymous" })
                        .put("share_location", locOn)
                        .put("timestamp", java.time.Instant.now().toString())
                    if (locOn && ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                        Location.lastKnown(context)?.let { (lon, lat) ->
                            fields.put("lon", round(lon * 10.0) / 10.0).put("lat", round(lat * 10.0) / 10.0)
                        }
                    }
                    val photos = PhotoIdentifyOrder.photos(req.photos).map { it.bitmap to it.part.name.lowercase() }
                    CoroutineScope(Dispatchers.Main).launch {
                        val sent = withContext(Dispatchers.IO) {
                            val delivered = PhotoInbox.enabled && runCatching {
                                PhotoInbox.sendReport(req.regionId, "", fields, photos) { _, _ -> }
                            }.isSuccess
                            if (!delivered) ReportOutbox.enqueue(context, req.regionId, "", fields, photos)
                            delivered
                        }
                        val msg = if (sent) R.string.sighting_sent else R.string.report_queued
                        Toast.makeText(context, context.getString(msg), Toast.LENGTH_LONG).show()
                        onSent()
                    }
                }) { Text(stringResource(R.string.sighting_send)) }
            },
            dismissButton = { TextButton(onClick = { pending = null }) { Text(stringResource(R.string.inbox_ask_no)) } },
        )
    }
    return sender
}

/** What a sighting report carries besides the person's note. Coarse location is added only if they opt in. */
fun sightingFields(res: IdResult, names: Array<String>, packVersion: Int, modelId: String): JSONObject {
    val guesses = JSONArray()
    for (c in res.candidates.take(10)) {
        guesses.put(
            JSONObject()
                .put("name", names[c.index])
                .put("score", (c.prob * 1000.0).roundToInt() / 1000.0),
        )
    }
    val top = res.candidates.take(10).joinToString("; ") { c ->
        "${names[c.index]} ${(c.prob * 100).roundToInt()}%"
    }
    return JSONObject()
        .put("kind", "sighting")
        .put("sighting_id", UUID.randomUUID().toString())
        .put("score", res.result.score)
        .put("tier", res.result.tier.name)
        .put("top_guesses", guesses)
        .put("top_matches", top)
        .put("pack_version", packVersion)
        .put("model", modelId)
        .put("brain", res.brain)
        .put("brain_requested", res.brainRequested)
        .put("scan_detail", res.scanDetail)
}
