package org.openwild.app.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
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
    fun setCredit(c: Context, v: String) = prefs(c).edit().putString("credit", v.trim()).apply()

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
private fun SwitchRow(
    label: String,
    checked: Boolean,
    subtitle: String? = null,
    onChange: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            if (!subtitle.isNullOrBlank()) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun PrivacyDetailsRow(sharePhotos: Boolean, withLocation: Boolean) {
    var expanded by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .clickable { expanded = !expanded }
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.sub_privacy_toggle),
                Modifier.weight(1f),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            Icon(
                if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
        }
        if (expanded) {
            Column(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    stringResource(R.string.sub_privacy),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (withLocation) {
                    Text(
                        stringResource(R.string.sub_location_notice),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (sharePhotos) {
                    Text(
                        stringResource(R.string.sub_share_notice),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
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
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SwitchRow(
            label = stringResource(R.string.sub_share_photos),
            checked = share,
            subtitle = stringResource(if (share) R.string.sub_share_short else R.string.sub_share_off_notice),
        ) { share = it; SubmitPrefs.setSharePhotos(context, it) }
        SwitchRow(
            label = stringResource(R.string.sub_location),
            checked = precise,
            subtitle = if (precise) stringResource(R.string.sub_location_short) else null,
        ) { precise = it; SubmitPrefs.setPreciseLocation(context, it) }
        HorizontalDivider()
        BackgroundPicker(bg) { bg = it; SubmitPrefs.setBackground(context, it) }
        PrivacyDetailsRow(sharePhotos = share, withLocation = precise)
        if (waiting > 0) {
            HorizontalDivider()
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
 * location are on by default with concise 1-line descriptions and expandable privacy details; the choices are
 * remembered and also in About. Goes through the OpenWild relay (the app holds no key); waits on the phone when
 * offline. Photos are re-encoded JPEG (no EXIF); no device ID, only a hash of the app's own random id.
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
    /** Set when opened from a plant page's invitation: the plant is already known, so photos can be added here. */
    forPlant: String? = null,
    /** Called after Send, once the send went through (true) or was saved to send later (false). */
    onSent: ((Boolean, String) -> Unit)? = null,
    onDone: () -> Unit,
) {
    val plantMode = forPlant != null
    val context = LocalContext.current
    val clientId = remember { java.util.UUID.randomUUID().toString().replace("-", "") }
    var credit by remember { mutableStateOf(SubmitPrefs.credit(context)) }
    var verdict by remember { mutableStateOf<IdSubmission.Verdict?>(null) }
    var sure by remember { mutableStateOf<Int?>(null) }
    var background by remember { mutableStateOf(SubmitPrefs.background(context)) }
    // Photos added on the send screen itself (plant-page invitation).
    var actual by remember { mutableStateOf(forPlant ?: "") }
    val picked = remember { mutableStateListOf<Photo>() }
    val allPhotos = if (plantMode) photos + picked else photos
    var pendingCamera by remember { mutableStateOf<Uri?>(null) }
    val pickPhotos = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(6)) { uris ->
        uris.take(6 - picked.size).forEach { u ->
            Contribute.decodeUpright(context, u, 1600)?.let { picked += Photo(it, PhotoPart.WHOLE) }
        }
    }
    val takePhoto = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val u = pendingCamera
        if (ok && u != null && picked.size < 6) Contribute.decodeUpright(context, u, 1600)?.let { picked += Photo(it, PhotoPart.WHOLE) }
        pendingCamera = null
    }
    fun shoot() {
        val u = Contribute.newCameraFile(context)
        pendingCamera = u
        takePhoto.launch(u)
    }
    val askCamera = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> if (granted) shoot() }
    var note by remember { mutableStateOf("") }
    var share by remember { mutableStateOf(SubmitPrefs.sharePhotos(context)) }
    var withLocation by remember { mutableStateOf(SubmitPrefs.preciseLocation(context)) }
    var hasPermission by remember { mutableStateOf(SubmitPrefs.hasLocationPermission(context)) }
    val askLocation = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        hasPermission = SubmitPrefs.hasLocationPermission(context)
    }

    AlertDialog(
        onDismissRequest = onDone,
        title = { Text(stringResource(if (plantMode) R.string.invite_send_title else if (quick) R.string.sub_help_title else R.string.sub_title)) },
        text = {
            Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (plantMode) {
                    Text(stringResource(R.string.invite_send_for, forPlant ?: ""), fontWeight = FontWeight.SemiBold)
                    Text(stringResource(R.string.invite_send_body), style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(enabled = picked.size < 6, onClick = {
                            if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) shoot()
                            else askCamera.launch(Manifest.permission.CAMERA)
                        }) { Text(stringResource(R.string.contrib_take)) }
                        OutlinedButton(enabled = picked.size < 6, onClick = {
                            pickPhotos.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        }) { Text(stringResource(R.string.contrib_gallery)) }
                    }
                    if (picked.isNotEmpty()) {
                        Text(stringResource(R.string.invite_photos_added, picked.size), style = MaterialTheme.typography.bodySmall)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            picked.forEachIndexed { k, p ->
                                Box {
                                    Image(
                                        p.bitmap.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop,
                                        modifier = Modifier.size(64.dp).clip(RoundedCornerShape(8.dp)),
                                    )
                                    IconButton(onClick = { picked.removeAt(k) }, modifier = Modifier.align(Alignment.TopEnd).size(24.dp)) {
                                        Icon(Icons.Filled.Close, stringResource(R.string.contrib_remove), tint = Color.White,
                                            modifier = Modifier.background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(50)))
                                    }
                                }
                            }
                        }
                    }
                } else {
                    Text(stringResource(R.string.sub_online_said, onlineTop), style = MaterialTheme.typography.bodySmall)
                }
                if (quick) Text(stringResource(R.string.sub_help_body), style = MaterialTheme.typography.bodySmall)
                if (!plantMode) Text(stringResource(R.string.sub_question))
                if (!plantMode) IdSubmission.Verdict.entries.forEach { v ->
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
                HorizontalDivider()
                SwitchRow(
                    label = stringResource(R.string.sub_share_photos),
                    checked = share,
                    subtitle = stringResource(if (share) R.string.sub_share_short else R.string.sub_share_off_notice),
                ) { share = it }
                SwitchRow(
                    label = stringResource(R.string.sub_location),
                    checked = withLocation,
                    subtitle = if (withLocation) stringResource(R.string.sub_location_short) else null,
                ) { withLocation = it }
                if (withLocation && !hasPermission) {
                    OutlinedButton(
                        onClick = {
                            askLocation.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(stringResource(R.string.sub_location_allow)) }
                }
                PrivacyDetailsRow(sharePhotos = share, withLocation = withLocation)
                Text(
                    stringResource(R.string.sub_never_eat),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            val canSend = if (plantMode) (share && allPhotos.isNotEmpty()) || withLocation
            else IdSubmission.verdictForSend(verdict, quick) != null && photos.isNotEmpty()
            Button(enabled = canSend, onClick = {
                val v = if (plantMode) IdSubmission.Verdict.UNSURE else IdSubmission.verdictForSend(verdict, quick) ?: return@Button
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
                val pairs = if (share) allPhotos.map { it.bitmap to it.part.name.lowercase() } else emptyList()
                val creditUsed = credit
                val app = context.applicationContext
                onDone()
                CoroutineScope(Dispatchers.Main).launch {
                    val sent = withContext(Dispatchers.IO) {
                        val ok = PhotoInbox.enabled && runCatching { PhotoInbox.sendReport(regionId, plant, fields, pairs) { _, _ -> } }.isSuccess
                        if (!ok) ReportOutbox.enqueue(app, regionId, plant, fields, pairs)
                        ok
                    }
                    onSent?.invoke(sent, creditUsed)
                    Toast.makeText(app, app.getString(if (sent) R.string.sub_sent else R.string.sub_queued), Toast.LENGTH_LONG).show()
                }
            }) { Text(stringResource(R.string.sub_send)) }
        },
        dismissButton = { TextButton(onClick = onDone) { Text(stringResource(R.string.not_now)) } },
    )
}
