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
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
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
import org.json.JSONObject
import org.openwild.app.R
import org.openwild.app.core.IdSubmission
import org.openwild.app.pack.Location

/**
 * "Send these photos to improve OpenWild": the photos, the on-device top results, the online answer and the
 * person's verdict, in one tap after a one-time CC BY 4.0 agreement. Goes through the OpenWild relay (the app
 * holds no key); waits on the phone when offline. Photos are re-encoded JPEG (no EXIF); no device ID; location
 * only if ticked, rounded to about 0.1 degree.
 */
@Composable
fun IdSubmitDialog(
    regionId: String,
    photos: List<Photo>,
    deviceTop: List<Pair<String, Double>>,
    online: List<Triple<String, String, Double>>,
    onlineTop: String,
    highConfidence: Boolean,
    onDone: () -> Unit,
) {
    val context = LocalContext.current
    val prefs = context.getSharedPreferences("contribute", Context.MODE_PRIVATE)
    var agreed by remember { mutableStateOf(prefs.getBoolean(IdSubmission.CONSENT_PREF, false)) }
    var tick by remember { mutableStateOf(false) }
    var credit by remember { mutableStateOf(prefs.getString("credit", "") ?: "") }
    var verdict by remember { mutableStateOf<IdSubmission.Verdict?>(null) }
    var actual by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var withLocation by remember { mutableStateOf(false) }

    if (!agreed) {
        AlertDialog(
            onDismissRequest = onDone,
            title = { Text(stringResource(R.string.sub_consent_title)) },
            text = {
                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.sub_consent_body))
                    Text(stringResource(R.string.sub_privacy), style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(value = credit, onValueChange = { credit = it.take(60) }, singleLine = true,
                        modifier = Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.report_credit)) })
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = tick, onCheckedChange = { tick = it })
                        Text(stringResource(R.string.sub_consent_check), style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                Button(enabled = tick, onClick = {
                    prefs.edit().putBoolean(IdSubmission.CONSENT_PREF, true).putString("credit", credit.trim()).apply()
                    agreed = true
                }) { Text(stringResource(R.string.sub_consent_yes)) }
            },
            dismissButton = { TextButton(onClick = onDone) { Text(stringResource(R.string.not_now)) } },
        )
        return
    }

    AlertDialog(
        onDismissRequest = onDone,
        title = { Text(stringResource(R.string.sub_title)) },
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.sub_online_said, onlineTop), style = MaterialTheme.typography.bodySmall)
                Text(stringResource(R.string.sub_question))
                IdSubmission.Verdict.entries.forEach { v ->
                    Row(Modifier.fillMaxWidth().selectable(selected = verdict == v, onClick = { verdict = v }),
                        verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = verdict == v, onClick = { verdict = v })
                        Text(stringResource(when (v) {
                            IdSubmission.Verdict.CORRECT -> R.string.sub_correct
                            IdSubmission.Verdict.WRONG -> R.string.sub_wrong
                            IdSubmission.Verdict.UNSURE -> R.string.sub_unsure
                        }))
                    }
                }
                if (verdict != null && verdict != IdSubmission.Verdict.CORRECT) {
                    OutlinedTextField(value = actual, onValueChange = { actual = it.take(120) }, singleLine = true,
                        modifier = Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.sub_actual)) })
                }
                OutlinedTextField(value = note, onValueChange = { note = it.take(500) }, minLines = 2,
                    modifier = Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.report_note)) })
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = withLocation, onCheckedChange = { withLocation = it })
                    Text(stringResource(R.string.sub_location), style = MaterialTheme.typography.bodySmall)
                }
                Text(stringResource(R.string.sub_privacy), style = MaterialTheme.typography.bodySmall)
                Text(stringResource(R.string.sub_never_eat), style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {
            Button(enabled = verdict != null && photos.isNotEmpty(), onClick = {
                val v = verdict ?: return@Button
                var lat: Double? = null
                var lon: Double? = null
                if (withLocation && ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                    Location.lastKnown(context)?.let { (x, y) -> lon = x; lat = y }
                }
                val payload = IdSubmission.Payload(
                    verdict = v, deviceTop = deviceTop, online = online, onlineTop = onlineTop,
                    highConfidence = highConfidence, actual = actual, note = note,
                    credit = prefs.getString("credit", "") ?: "", lat = lat, lon = lon,
                )
                val fields = JSONObject()
                IdSubmission.fields(payload).forEach { (k, value) -> fields.put(k, value) }
                val plant = IdSubmission.plantFor(payload)
                val pairs = photos.map { it.bitmap to it.part.name.lowercase() }
                val app = context.applicationContext
                onDone()
                CoroutineScope(Dispatchers.Main).launch {
                    val sent = withContext(Dispatchers.IO) {
                        val ok = PhotoInbox.enabled && runCatching { PhotoInbox.sendReport(regionId, plant, fields, pairs) { _, _ -> } }.isSuccess
                        if (!ok) ReportOutbox.enqueue(app, regionId, plant, fields, pairs)
                        ok
                    }
                    Toast.makeText(app, app.getString(if (sent) R.string.sub_sent else R.string.sub_queued), Toast.LENGTH_LONG).show()
                }
            }) { Text(stringResource(R.string.sub_send)) }
        },
        dismissButton = { TextButton(onClick = onDone) { Text(stringResource(R.string.not_now)) } },
    )
}
