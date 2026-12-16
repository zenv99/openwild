package org.openwild.app.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.openwild.app.R
import org.openwild.app.core.IdSubmission
import org.openwild.app.core.IdSubmission.Background
import org.openwild.app.pack.Location

/** The person's sending choices, kept on the phone (shared by the send screen and About). */
object SubmitPrefs {
    private fun prefs(c: Context) = c.getSharedPreferences("contribute", Context.MODE_PRIVATE)
    fun sharePhotos(c: Context) = prefs(c).getBoolean(IdSubmission.SHARE_PHOTOS_PREF, true)
    fun setSharePhotos(c: Context, on: Boolean) = prefs(c).edit().putBoolean(IdSubmission.SHARE_PHOTOS_PREF, on).apply()
    fun preciseLocation(c: Context) = prefs(c).getBoolean(IdSubmission.PRECISE_LOCATION_PREF, true)
    fun setPreciseLocation(c: Context, on: Boolean) = prefs(c).edit().putBoolean(IdSubmission.PRECISE_LOCATION_PREF, on).apply()
    fun background(c: Context) = Background.of(prefs(c).getString(IdSubmission.BACKGROUND_PREF, null))
    fun setBackground(c: Context, b: Background) = prefs(c).edit().putString(IdSubmission.BACKGROUND_PREF, b.key).apply()
    fun credit(c: Context) = prefs(c).getString("credit", "") ?: ""
    fun setCredit(c: Context, s: String) = prefs(c).edit().putString("credit", s.trim().take(60)).apply()

    fun hasLocationPermission(c: Context) =
        ContextCompat.checkSelfPermission(c, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(c, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
}

private fun backgroundLabel(b: Background) = when (b) {
    Background.NONE -> R.string.bg_none
    Background.HOBBYIST -> R.string.bg_hobbyist
    Background.GARDENER -> R.string.bg_gardener
    Background.FORAGER -> R.string.bg_forager
    Background.LOCAL -> R.string.bg_local
    Background.BOTANIST -> R.string.bg_botanist
    Background.OTHER -> R.string.bg_other
}

private val SURE_LABELS = listOf(R.string.sub_sure_1, R.string.sub_sure_2, R.string.sub_sure_3, R.string.sub_sure_4, R.string.sub_sure_5)

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BackgroundPicker(selected: Background, onPick: (Background) -> Unit) {
    Text(stringResource(R.string.sub_background), style = MaterialTheme.typography.bodySmall)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Background.entries.forEach { b ->
            FilterChip(selected = selected == b, onClick = { onPick(b) }, label = { Text(stringResource(backgroundLabel(b))) })
        }
    }
}

/** Photo sharing, precise location and background: the same switches as the send screen, in About. */
@Composable
fun SubmitSettings() {
    val context = LocalContext.current
    var share by remember { mutableStateOf(SubmitPrefs.sharePhotos(context)) }
    var precise by remember { mutableStateOf(SubmitPrefs.preciseLocation(context)) }
    var bg by remember { mutableStateOf(SubmitPrefs.background(context)) }
    var waiting by remember { mutableStateOf(0) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    androidx.compose.runtime.LaunchedEffect(Unit) { waiting = withContext(Dispatchers.IO) { ReportOutbox.pending(context) } }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(R.string.sub_settings_body), style = MaterialTheme.typography.bodySmall)
        SwitchRow(stringResource(R.string.sub_share_photos), share) { share = it; SubmitPrefs.setSharePhotos(context, it) }
        Text(stringResource(if (share) R.string.sub_share_notice else R.string.sub_share_off_notice), style = MaterialTheme.typography.bodySmall)
        SwitchRow(stringResource(R.string.sub_location), precise) { precise = it; SubmitPrefs.setPreciseLocation(context, it) }
        Text(stringResource(R.string.sub_location_notice), style = MaterialTheme.typography.bodySmall)
        BackgroundPicker(bg) { bg = it; SubmitPrefs.setBackground(context, it) }
        if (waiting > 0) {
            Text(stringResource(R.string.sub_waiting, waiting), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            TextButton(onClick = {
                scope.launch {
                    val r = withContext(Dispatchers.IO) { ReportOutbox.flush(context.applicationContext, manual = true) }
                    waiting = withContext(Dispatchers.IO) { ReportOutbox.pending(context) }
                    if (r.retryLater + r.parked > 0) runCatching { OutboxScheduler.schedule(context.applicationContext) }
                    Toast.makeText(context, context.getString(if (r.sent > 0) R.string.sub_sent else R.string.sub_still_waiting), Toast.LENGTH_LONG).show()
                }
            }) { Text(stringResource(R.string.sub_send_now)) }
        }
    }
}

/**
 * "Send these photos to improve OpenWild": the photos, the on-device top results, the online answer and the
 * person's verdict, how sure they are and their background, in one tap. Photo sharing (CC BY 4.0) and precise
 * location are on by default with a visible notice and a switch for each; the choices are remembered and also
 * in About. Goes through the OpenWild relay (the app holds no key); waits on the phone when offline. Photos are
 * re-encoded JPEG (no EXIF); no device ID, only a hash of the app's own random id.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun IdSubmitDialog(
    regionId: String,
    photos: List<Photo>,
    deviceTop: List<Pair<String, Double>>,
    online: List<Triple<String, String, Double>>,
    onlineTop: String,
    highConfidence: Boolean,
    /** True when shown by itself after a confident online result: one-tap Send, "Is it right?" optional. */
    quick: Boolean = false,
    onDone: () -> Unit,
) {
    val context = LocalContext.current
    val clientId = remember { java.util.UUID.randomUUID().toString().replace("-", "") }
    var credit by remember { mutableStateOf(SubmitPrefs.credit(context)) }
    var verdict by remember { mutableStateOf<IdSubmission.Verdict?>(null) }
    var sure by remember { mutableStateOf<Int?>(null) }
    var background by remember { mutableStateOf(SubmitPrefs.background(context)) }
    var actual by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var share by remember { mutableStateOf(SubmitPrefs.sharePhotos(context)) }
    var withLocation by remember { mutableStateOf(SubmitPrefs.preciseLocation(context)) }
    var hasPermission by remember { mutableStateOf(SubmitPrefs.hasLocationPermission(context)) }
    val askLocation = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        hasPermission = SubmitPrefs.hasLocationPermission(context)
    }

    AlertDialog(
        onDismissRequest = onDone,
        title = { Text(stringResource(if (quick) R.string.sub_help_title else R.string.sub_title)) },
        text = {
            Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.sub_online_said, onlineTop), style = MaterialTheme.typography.bodySmall)
                if (quick) Text(stringResource(R.string.sub_help_body), style = MaterialTheme.typography.bodySmall)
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
                Text(stringResource(R.string.sub_sure))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    IdSubmission.SURE_STEPS.forEach { n ->
                        FilterChip(selected = sure == n, onClick = { sure = if (sure == n) null else n },
                            label = { Text("$n ${stringResource(SURE_LABELS[n - 1])}") })
                    }
                }
                BackgroundPicker(background) { background = it }
                OutlinedTextField(value = note, onValueChange = { note = it.take(500) }, minLines = 2,
                    modifier = Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.report_note)) })
                OutlinedTextField(value = credit, onValueChange = { credit = it.take(60) }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.report_credit)) })
                SwitchRow(stringResource(R.string.sub_share_photos), share) { share = it }
                SwitchRow(stringResource(R.string.sub_location), withLocation) { withLocation = it }
                if (withLocation && !hasPermission) {
                    TextButton(onClick = {
                        askLocation.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                    }) { Text(stringResource(R.string.sub_location_allow)) }
                }
                if (withLocation) Text(stringResource(R.string.sub_location_notice), style = MaterialTheme.typography.bodySmall)
                Text(stringResource(R.string.sub_privacy), style = MaterialTheme.typography.bodySmall)
                Text(stringResource(R.string.sub_never_eat), style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                // The one-line licence notice sits right above Send, so it is the last thing read before sending.
                Text(stringResource(if (share) R.string.sub_share_notice else R.string.sub_share_off_notice),
                    style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
            }
        },
        confirmButton = {
            Button(enabled = IdSubmission.verdictForSend(verdict, quick) != null && photos.isNotEmpty(), onClick = {
                val v = IdSubmission.verdictForSend(verdict, quick) ?: return@Button
                SubmitPrefs.setCredit(context, credit)
                SubmitPrefs.setBackground(context, background)
                SubmitPrefs.setSharePhotos(context, share)
                SubmitPrefs.setPreciseLocation(context, withLocation)
                val fix = if (withLocation && SubmitPrefs.hasLocationPermission(context)) Location.lastKnownFix(context) else null
                val payload = IdSubmission.Payload(
                    verdict = v, deviceTop = deviceTop, online = online, onlineTop = onlineTop,
                    highConfidence = highConfidence, actual = actual, note = note,
                    credit = credit, lat = fix?.lat, lon = fix?.lon, accuracyM = fix?.accuracyM,
                    sure = sure, background = background, sharePhotos = share,
                    submitter = IdSubmission.submitterHash(InstallId.get(context)),
                    observed = org.openwild.app.core.ObservationDate.pick(photos.map { it.seen }, java.time.LocalDateTime.now()),
                    clientId = clientId,
                )
                val fields = JSONObject()
                IdSubmission.fields(payload).forEach { (k, value) -> fields.put(k, value) }
                // Not confirmed by the person: file it under the online answer, not "unknown".
                val plant = IdSubmission.plantFor(payload).ifBlank { if (quick && actual.isBlank()) onlineTop else "" }
                val pairs = if (share) photos.map { it.bitmap to it.part.name.lowercase() } else emptyList()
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
