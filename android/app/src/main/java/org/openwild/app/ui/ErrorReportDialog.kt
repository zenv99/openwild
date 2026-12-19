package org.openwild.app.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.openwild.app.BuildConfig
import org.openwild.app.R
import org.openwild.app.core.ErrorReport
import org.openwild.app.pack.Location
import kotlin.math.round

/**
 * "Report error": a clear way to tell OpenWild that something went wrong (a wrong match, a missing
 * reference photo, a failed online search, a bug). Opened only by tapping "Report error"; it never
 * pops up by itself. Sending is explicit. If the inbox cannot be reached, the report waits on the
 * phone and sends later, and "Copy report" lets the person keep or email it themselves.
 *
 * It goes to the same relay "report" upload as wrong-ID reports (reports/<region>/<name>/<id>/), with
 * kind "error_report", so the relay needs no change.
 */
class ErrorReporter internal constructor(private val openSheet: () -> Unit) {
    fun open() = openSheet()
}

@Composable
fun rememberErrorReporter(state: UiState, vm: AppViewModel, screen: ErrorReport.Screen): ErrorReporter {
    val context = LocalContext.current
    var open by remember { mutableStateOf(false) }
    val reporter = remember { ErrorReporter { open = true } }
    if (open) {
        ErrorReportDialog(state, vm, screen, context) { open = false }
    }
    return reporter
}

private fun reasonLabel(r: ErrorReport.Reason): Int = when (r) {
    ErrorReport.Reason.WRONG_MATCH -> R.string.err_reason_wrong
    ErrorReport.Reason.MISSING_PHOTO -> R.string.err_reason_photo
    ErrorReport.Reason.ONLINE_FAILED -> R.string.err_reason_online
    ErrorReport.Reason.APP_BUG -> R.string.err_reason_bug
    ErrorReport.Reason.OTHER -> R.string.err_reason_other
}

private fun OnlineId.Src.code(): String = when (this) {
    is OnlineId.Src.Off -> "off"
    is OnlineId.Src.Working -> "working"
    is OnlineId.Src.Answered -> "answered"
    is OnlineId.Src.Unavailable -> why.name
    is OnlineId.Src.Stopped -> "stopped"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ErrorReportDialog(state: UiState, vm: AppViewModel, screen: ErrorReport.Screen, context: Context, onClose: () -> Unit) {
    val pack = vm.pack
    val res = if (screen == ErrorReport.Screen.RESULTS) state.result else null
    val photos = if (res != null) state.photos else emptyList()
    val online by vm.onlineId.state.collectAsState()

    var reason by remember { mutableStateOf<ErrorReport.Reason?>(null) }
    var note by remember { mutableStateOf("") }
    var withPhotos by remember { mutableStateOf(false) }
    var shareLocation by remember { mutableStateOf(false) }
    var sending by remember { mutableStateOf(false) }

    fun diagnostics(): ErrorReport.Diagnostics {
        val top = res?.candidates?.firstOrNull()
        return ErrorReport.Diagnostics(
            screen = screen,
            appVersion = BuildConfig.VERSION_NAME,
            regionId = pack?.regionId,
            packVersion = pack?.version,
            modelId = if (res != null) state.modelId else null,
            topMatch = top?.let { pack?.species?.scientificNames?.getOrNull(it.index) },
            topScore = res?.result?.score,
            tier = res?.result?.tier?.name,
            photoCount = res?.photoCount,
            onlineStatus = if (res != null) ErrorReport.onlineStatus(online.started, online.plantNet.code(), online.deep.code()) else null,
        )
    }

    fun buildFields(): JSONObject {
        val o = JSONObject()
        ErrorReport.fields(reason, note, diagnostics()).forEach { (k, v) -> o.put(k, v) }
        o.put("android_sdk", Build.VERSION.SDK_INT)
        o.put("share_location", shareLocation)
        if (shareLocation && ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            Location.lastKnown(context)?.let { (lon, lat) -> o.put("lon", round(lon * 10.0) / 10.0).put("lat", round(lat * 10.0) / 10.0) }
        }
        return o
    }

    fun attached() = if (withPhotos) photos.take(ErrorReport.MAX_PHOTOS).map { it.bitmap to it.part.name.lowercase() } else emptyList()

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.err_title)) },
        text = {
            Column(
                Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(stringResource(R.string.err_intro), style = MaterialTheme.typography.bodySmall)
                Text(stringResource(R.string.err_reason_label), style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ErrorReport.Reason.entries.forEach { r ->
                        FilterChip(selected = reason == r, onClick = { reason = if (reason == r) null else r }, label = { Text(stringResource(reasonLabel(r))) })
                    }
                }
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it.take(ErrorReport.MAX_NOTE) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.err_note)) },
                    minLines = 2,
                )
                if (photos.isNotEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = withPhotos, onCheckedChange = { withPhotos = it })
                        Text(stringResource(R.string.err_with_photos, minOf(photos.size, ErrorReport.MAX_PHOTOS)), style = MaterialTheme.typography.bodySmall)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = shareLocation, onCheckedChange = { shareLocation = it })
                    Text(stringResource(R.string.err_location_opt_in), style = MaterialTheme.typography.bodySmall)
                }
                val top = res?.candidates?.firstOrNull()
                val topName = top?.let { pack?.species?.scientificNames?.getOrNull(it.index) }
                val summary = buildList {
                    add(stringResource(R.string.about_version, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE))
                    pack?.let { add(it.regionId) }
                    if (topName != null) add("$topName ${res!!.result.score}%")
                }.joinToString(" · ")
                Text(stringResource(R.string.err_diagnostics, summary), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(stringResource(R.string.err_privacy), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {
            Button(
                enabled = !sending && ErrorReport.canSend(reason, note),
                onClick = {
                    sending = true
                    val fields = buildFields()
                    val pics = attached()
                    val region = pack?.regionId ?: "XX"
                    val name = ErrorReport.inboxName(reason)
                    onClose()
                    CoroutineScope(Dispatchers.Main).launch {
                        val sent = withContext(Dispatchers.IO) {
                            val delivered = PhotoInbox.enabled && runCatching {
                                PhotoInbox.sendReport(region, name, fields, pics) { _, _ -> }
                            }.isSuccess
                            if (!delivered) ReportOutbox.enqueue(context, region, name, fields, pics)
                            delivered
                        }
                        Toast.makeText(context, context.getString(if (sent) R.string.err_sent else R.string.err_queued), Toast.LENGTH_LONG).show()
                    }
                },
            ) { Text(stringResource(R.string.err_send)) }
        },
        dismissButton = {
            Row {
                TextButton(onClick = {
                    val pairs = ErrorReport.fields(reason, note, diagnostics())
                    val text = ErrorReport.copyText(pairs, attached().size)
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("OpenWild error report", text))
                    Toast.makeText(context, context.getString(R.string.err_copied), Toast.LENGTH_SHORT).show()
                }) { Text(stringResource(R.string.err_copy)) }
                TextButton(onClick = onClose) { Text(stringResource(R.string.cancel)) }
            }
        },
    )
}
