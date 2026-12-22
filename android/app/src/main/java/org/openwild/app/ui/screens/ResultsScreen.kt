package org.openwild.app.ui.screens

import androidx.compose.material.icons.filled.ViewCarousel
import androidx.compose.material3.Button
import org.openwild.app.ui.theme.Leaf
import org.openwild.app.ui.SpeciesThumb
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.CircleShape
import org.openwild.app.ui.SpeciesCover
import org.openwild.app.ui.CaptureIdentify
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ReportProblem
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import org.openwild.app.ui.ZoomHintBadge
import org.openwild.app.ui.ZoomablePhotoDialog
import org.openwild.app.ui.rememberPackZoomItems
import org.openwild.app.ui.rememberUserZoomItems
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.openwild.app.R
import org.openwild.app.ui.ReportSender
import org.openwild.app.ui.rememberReportSender
import org.openwild.app.core.Tier
import org.openwild.app.ui.AppViewModel
import org.openwild.app.ui.Candidate
import org.openwild.app.ui.ConfidenceRing
import org.openwild.app.ui.rememberSightingSender
import org.openwild.app.ui.sightingFields
import org.openwild.app.ui.DangerBadge
import org.openwild.app.ui.Footer
import org.openwild.app.ui.Pill
import org.openwild.app.ui.Screen
import org.openwild.app.ui.ScrollColumn
import org.openwild.app.ui.SectionTitle
import org.openwild.app.ui.UiState
import org.openwild.app.ui.WarningBox
import org.openwild.app.ui.theme.Danger
import org.openwild.app.ui.theme.DangerBg
import org.openwild.app.ui.tierColor
import org.openwild.app.ui.tierLabel
import kotlin.math.roundToInt

@Composable
fun ResultsScreen(state: UiState, vm: AppViewModel) {
    val res = state.result ?: return
    val pack = vm.pack ?: return
    val tier = res.result.tier
    val top = res.candidates.first()
    val sp = pack.species
    var zoomStartOnUser by remember { mutableStateOf<Boolean?>(null) }

    ScrollColumn {
        // Red banner for any plausible deadly candidate (SAFETY.md §3), above everything else.
        res.deadly.forEach { WarningBox(stringResource(R.string.deadly_banner, displayName(vm, it))) }
        if (tier == Tier.UNKNOWN) WarningBox(stringResource(R.string.notice_not_in_library))

        val leadOnline = org.openwild.app.ui.ResultsLayout.leadWithOnlineCheck(tier)
        if (leadOnline) {
            YourPhotoStrip(state, tier, onClick = { zoomStartOnUser = true })
            Text(
                stringResource(R.string.check_online_first),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            // One "Identify online" button: every online source at once, merged with the on-device answer.
            org.openwild.app.ui.OnlineIdCard(state, vm)
            Text(
                stringResource(R.string.results_safety_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (tier == Tier.LOW) WarningBox(stringResource(R.string.notice_not_confident))
            SectionTitle(stringResource(R.string.unconfirmed_guesses))
            res.candidates.take(5).forEachIndexed { k, c ->
                CandidateRow(vm, c) { vm.go(Screen.Matches(k)) }
            }
        } else {
            Card(
                Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.extraLarge,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
            ) {
                Column {
                    Box(Modifier.fillMaxWidth().clickable { zoomStartOnUser = false }) {
                        SpeciesCover(pack, top.index, Modifier.fillMaxWidth().height(260.dp))
                        Box(Modifier.align(Alignment.TopStart).padding(12.dp)) {
                            Pill(tierLabel(tier), Color.White, tierColor(tier))
                        }
                        state.photos.firstOrNull()?.let { p ->
                            Column(
                                Modifier.align(Alignment.TopEnd).padding(12.dp).clickable { zoomStartOnUser = true },
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Image(
                                    bitmap = p.bitmap.asImageBitmap(),
                                    contentDescription = stringResource(R.string.your_photo),
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(64.dp).clip(MaterialTheme.shapes.medium)
                                        .border(2.dp, Color.White, MaterialTheme.shapes.medium),
                                )
                                Text(
                                    stringResource(R.string.your_photo),
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(top = 4.dp).clip(CircleShape)
                                        .background(Color.Black.copy(alpha = 0.55f)).padding(horizontal = 8.dp, vertical = 2.dp),
                                )
                            }
                        }
                        ZoomHintBadge(Modifier.align(Alignment.BottomEnd).padding(12.dp))
                    }
                    Row(
                        Modifier.fillMaxWidth().clickable { vm.go(Screen.Species(top.index, tier)) }.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(sp.commonNames[top.index] ?: sp.scientificNames[top.index], style = MaterialTheme.typography.headlineSmall)
                            if (sp.commonNames[top.index] != null) Text(sp.scientificNames[top.index], fontStyle = FontStyle.Italic, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            DangerBadge(pack.safety[top.index], fungus = sp.isFungus[top.index])
                            Text(
                                stringResource(R.string.based_on_photos, res.photoCount),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            ConfidenceRing(res.result.score, tierColor(tier))
                            Text(
                                stringResource(R.string.match_confidence_label),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            Text(
                stringResource(R.string.results_safety_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            // One "Identify online" button: every online source at once, merged with the on-device answer.
            org.openwild.app.ui.OnlineIdCard(state, vm)
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (tier != Tier.HIGH && CaptureIdentify.canAddPhoto(state.photos.size)) {
                OutlinedButton(onClick = vm::addMorePhotos, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Filled.AddAPhoto, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.add_photo))
                }
            }
            OutlinedButton(onClick = { vm.back(); vm.back(); vm.startCapture() }, modifier = Modifier.weight(1f)) {
                Icon(Icons.Filled.Refresh, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.new_search))
            }
        }

        // Wrong plant? Browse every likely match, most likely first, and pick the right one.
        Button(onClick = { vm.go(Screen.Matches(0)) }, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Filled.ViewCarousel, null, Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.matches_browse, res.candidates.size))
        }

        if (!leadOnline && res.candidates.size > 1) {
            SectionTitle(stringResource(R.string.other_candidates))
            res.candidates.drop(1).take(4).forEachIndexed { k, c ->
                // Opens the match browser at this candidate; species pages from there stay LOW tier.
                CandidateRow(vm, c) { vm.go(Screen.Matches(k + 1)) }
            }
        }

        val reports = rememberReportSender(suggestions = vm::suggestNames)
        val sightings = rememberSightingSender()
        fun sendSighting() {
            sightings.send(
                org.openwild.app.ui.SightingSender.Request(
                    regionId = pack.regionId,
                    fields = sightingFields(res, pack.species.scientificNames, pack.version, state.modelId),
                    photos = state.photos,
                )
            )
        }
        // "None of these match" on online results starts the same inbox-only sighting flow.
        val openSighting = androidx.compose.runtime.rememberUpdatedState<(List<org.openwild.app.ui.Photo>) -> Unit> { photos ->
            sightings.send(
                org.openwild.app.ui.SightingSender.Request(
                    regionId = pack.regionId,
                    fields = sightingFields(res, pack.species.scientificNames, pack.version, state.modelId),
                    photos = photos.ifEmpty { state.photos },
                )
            )
        }
        androidx.compose.runtime.DisposableEffect(Unit) {
            val handler: (List<org.openwild.app.ui.Photo>) -> Unit = { openSighting.value(it) }
            org.openwild.app.ui.ReportSightingHook.open = handler
            onDispose {
                if (org.openwild.app.ui.ReportSightingHook.open === handler) org.openwild.app.ui.ReportSightingHook.open = null
            }
        }
        if (tier == Tier.LOW || tier == Tier.UNKNOWN) {
            Button(onClick = { sendSighting() }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.Flag, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.sighting_title))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(onClick = { sendSighting() }) {
                Text(stringResource(R.string.sighting_none_match))
            }
            TextButton(onClick = {
                reports.send(ReportSender.Request(
                    regionId = pack.regionId,
                    predicted = pack.species.scientificNames[res.result.top],
                    chosen = null,
                    fields = org.openwild.app.ui.wrongIdFields(res, pack.species.scientificNames, pack.version, state.modelId, "wrong"),
                    photos = state.photos,
                ))
            }) {
                Icon(Icons.Filled.Flag, null, Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.report_wrong))
            }
        }
        // Report error: wrong match, missing reference photo, failed online search or a bug. Always shown, offline too.
        val errors = org.openwild.app.ui.rememberErrorReporter(state, vm, org.openwild.app.core.ErrorReport.Screen.RESULTS)
        OutlinedButton(onClick = { errors.open() }, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Filled.ReportProblem, null, Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.err_button))
        }
        Footer()
    }

    zoomStartOnUser?.let { startUser ->
        val topName = sp.commonNames[top.index] ?: sp.scientificNames[top.index]
        val refItems = if (org.openwild.app.ui.ResultsLayout.leadWithOnlineCheck(tier)) emptyList()
        else rememberPackZoomItems(pack, top.index, topName)
        val userItems = rememberUserZoomItems(state.photos)
        ZoomablePhotoDialog(
            referencePhotos = refItems,
            userPhotos = userItems,
            startOnUserPhoto = startUser,
            onClose = { zoomStartOnUser = null },
        )
    }
}

fun displayName(vm: AppViewModel, i: Int): String {
    val sp = vm.pack?.species ?: return ""
    return sp.commonNames[i]?.let { "$it (${sp.scientificNames[i]})" } ?: sp.scientificNames[i]
}

@Composable
private fun CandidateRow(vm: AppViewModel, c: Candidate, onClick: () -> Unit) {
    val pack = vm.pack ?: return
    val sp = pack.species
    val ink = if (c.isDeadly) org.openwild.app.ui.theme.OnDangerBg else MaterialTheme.colorScheme.onSurface
    Row(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium)
            .background(if (c.isDeadly) DangerBg else MaterialTheme.colorScheme.surfaceContainer)
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SpeciesThumb(pack, c.index, if (c.isDeadly) Danger else Leaf, size = 84.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(sp.commonNames[c.index] ?: sp.scientificNames[c.index], style = MaterialTheme.typography.titleSmall, color = ink)
            if (sp.commonNames[c.index] != null) Text(sp.scientificNames[c.index], fontStyle = FontStyle.Italic, style = MaterialTheme.typography.bodySmall, color = ink)
            if (remember(pack, c.index) { pack.hasPhotos && c.index in pack.withPhoto && pack.photoCount(c.index) == 0 }) {
                Text(
                    stringResource(R.string.borrowed_photo_chip),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            LinearProgressIndicator(
                progress = { c.prob.toFloat() },
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                color = if (c.isDeadly) Danger else MaterialTheme.colorScheme.primary,
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("${(c.prob * 100).roundToInt()}%", fontWeight = FontWeight.Bold, color = if (c.isDeadly) Danger else ink)
            DangerBadge(pack.safety[c.index], fungus = sp.isFungus[c.index])
        }
    }
}

/** Your photo with the confidence label, shown at the top when the on-device match is not sure. */
@Composable
private fun YourPhotoStrip(state: UiState, tier: Tier, onClick: () -> Unit) {
    val p = state.photos.firstOrNull() ?: return
    Box(Modifier.fillMaxWidth().height(180.dp).clip(MaterialTheme.shapes.extraLarge).clickable(onClick = onClick)) {
        Image(
            bitmap = p.bitmap.asImageBitmap(),
            contentDescription = stringResource(R.string.your_photo),
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        Box(Modifier.align(Alignment.TopStart).padding(12.dp)) {
            Pill(tierLabel(tier), Color.White, tierColor(tier))
        }
        ZoomHintBadge(Modifier.align(Alignment.BottomStart).padding(12.dp), compact = true)
        if (state.photos.size > 1) {
            Text(
                "+" + (state.photos.size - 1),
                color = Color.White,
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.align(Alignment.BottomEnd).padding(12.dp).clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.55f)).padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
    }
}
