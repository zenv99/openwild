package org.openwild.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import org.openwild.app.R
import org.openwild.app.core.Lookalike
import org.openwild.app.core.OnlineConfirm
import org.openwild.app.core.Tier
import org.openwild.app.pack.RegionPack
import org.openwild.app.ui.theme.Leaf

internal fun angleLabel(a: OnlineConfirm.Angle): Int = when (a) {
    OnlineConfirm.Angle.WHOLE -> R.string.angle_whole
    OnlineConfirm.Angle.LEAF -> R.string.angle_leaf
    OnlineConfirm.Angle.LEAF_UNDERSIDE -> R.string.angle_leaf_underside
    OnlineConfirm.Angle.FLOWER -> R.string.angle_flower
    OnlineConfirm.Angle.FRUIT -> R.string.angle_fruit
    OnlineConfirm.Angle.BARK -> R.string.angle_bark
    OnlineConfirm.Angle.CAP -> R.string.angle_cap
    OnlineConfirm.Angle.GILLS -> R.string.angle_gills
    OnlineConfirm.Angle.STEM_BASE -> R.string.angle_stem
    OnlineConfirm.Angle.SPORE_PRINT -> R.string.angle_spore
    OnlineConfirm.Angle.HABITAT -> R.string.angle_habitat
}

internal fun anglePart(a: OnlineConfirm.Angle): PhotoPart = when (a) {
    OnlineConfirm.Angle.WHOLE -> PhotoPart.WHOLE
    OnlineConfirm.Angle.LEAF -> PhotoPart.LEAF
    OnlineConfirm.Angle.LEAF_UNDERSIDE -> PhotoPart.LEAF_UNDERSIDE
    OnlineConfirm.Angle.FLOWER -> PhotoPart.FLOWER_FRUIT
    OnlineConfirm.Angle.FRUIT -> PhotoPart.FRUIT
    OnlineConfirm.Angle.BARK -> PhotoPart.BARK
    OnlineConfirm.Angle.CAP -> PhotoPart.CAP
    OnlineConfirm.Angle.GILLS -> PhotoPart.UNDERSIDE
    OnlineConfirm.Angle.STEM_BASE -> PhotoPart.STEM_BASE
    OnlineConfirm.Angle.SPORE_PRINT -> PhotoPart.SPORE_PRINT
    OnlineConfirm.Angle.HABITAT -> PhotoPart.HABITAT
}

internal fun anglesTaken(photos: List<Photo>): Set<OnlineConfirm.Angle> =
    OnlineConfirm.anglesOf(photos.map { it.part.name })

/** Guided multi-photo capture: the key angles for a confirmed match, each with its own photo. */
@Composable
fun AngleGuide(photos: List<Photo>, fungus: Boolean, vm: AppViewModel) {
    val taken = anglesTaken(photos)
    val angles = if (fungus) OnlineConfirm.FUNGUS_ANGLES else OnlineConfirm.PLANT_ANGLES
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(R.string.angles_title), style = MaterialTheme.typography.titleSmall)
        Text(
            stringResource(if (fungus) R.string.angles_hint_fungi else R.string.angles_hint_plants),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        angles.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { a ->
                    val have = a in taken
                    Row(
                        Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                            .background(if (have) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer)
                            .clickable(enabled = !have) { vm.addAnglePhoto(anglePart(a)) }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            if (have) Icons.Filled.CheckCircle else Icons.Filled.AddAPhoto,
                            contentDescription = null,
                            tint = if (have) Leaf else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            stringResource(angleLabel(a)),
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(start = 6.dp),
                        )
                    }
                }
                if (row.size == 1) Box(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun reasonText(r: OnlineConfirm.Reason, missingAngleNames: String): String = when (r) {
    OnlineConfirm.Reason.PLANTNET_MISSING -> stringResource(R.string.why_plantnet_missing)
    OnlineConfirm.Reason.DEEP_MISSING -> stringResource(R.string.why_deep_missing)
    OnlineConfirm.Reason.OFFLINE_MISSING -> stringResource(R.string.why_offline_missing)
    OnlineConfirm.Reason.PLANTNET_DISAGREES -> stringResource(R.string.why_plantnet_disagrees)
    OnlineConfirm.Reason.DEEP_DISAGREES -> stringResource(R.string.why_deep_disagrees)
    OnlineConfirm.Reason.OFFLINE_DISAGREES -> stringResource(R.string.why_offline_disagrees)
    OnlineConfirm.Reason.SCORE_BELOW_CONFIRMED -> stringResource(R.string.why_score_confirmed, (OnlineConfirm.CONFIRMED_SCORE * 100).toInt())
    OnlineConfirm.Reason.SCORE_BELOW_LIKELY -> stringResource(R.string.why_score_likely, (OnlineConfirm.LIKELY_SCORE * 100).toInt())
    OnlineConfirm.Reason.MARGIN_SMALL -> stringResource(R.string.why_margin)
    OnlineConfirm.Reason.ANGLES_MISSING -> stringResource(R.string.why_angles, missingAngleNames.ifEmpty { "-" })
    OnlineConfirm.Reason.FLOWER_OR_FRUIT_MISSING -> stringResource(R.string.why_flower_fruit)
    OnlineConfirm.Reason.SPORE_PRINT_MISSING -> stringResource(R.string.why_spore_missing)
    OnlineConfirm.Reason.FEATURES_UNCHECKED -> stringResource(R.string.why_features_unchecked)
    OnlineConfirm.Reason.FEATURES_DIFFER -> stringResource(R.string.why_features_differ)
    OnlineConfirm.Reason.NOT_VERIFIED -> stringResource(R.string.why_not_verified)
    OnlineConfirm.Reason.USER_SAYS_DIFFERENT -> stringResource(R.string.why_user_different)
    OnlineConfirm.Reason.USER_SAYS_LOOKALIKE -> stringResource(R.string.why_user_lookalike)
}

@Composable
private fun sourceLabel(s: OnlineConfirm.Source): String = stringResource(
    when (s) {
        OnlineConfirm.Source.PLANTNET -> R.string.oid_src_plantnet
        OnlineConfirm.Source.DEEP -> R.string.oid_src_deep
        OnlineConfirm.Source.OFFLINE -> R.string.oid_src_device
    },
)

/** The confirmation tier, the real scores of each check, and why it is not confirmed. */
@Composable
fun ConfirmTierBlock(
    o: OnlineConfirm.Outcome,
    answers: Map<OnlineConfirm.Source, OnlineConfirm.Answer>,
    commonName: String?,
    onVerify: () -> Unit,
) {
    val species = o.species ?: return
    val (label, color) = when (o.tier) {
        OnlineConfirm.Tier.CONFIRMED -> R.string.tier_confirmed to MaterialTheme.colorScheme.primary
        OnlineConfirm.Tier.LIKELY -> R.string.tier_likely to MaterialTheme.colorScheme.tertiary
        OnlineConfirm.Tier.NOT_CONFIRMED -> R.string.tier_not_confirmed to MaterialTheme.colorScheme.error
    }
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(label), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = color)
            Text(commonName ?: species, style = MaterialTheme.typography.titleSmall)
            if (commonName != null) Text(species, fontStyle = FontStyle.Italic, style = MaterialTheme.typography.bodySmall)
            o.sources.forEach { s ->
                val a = answers[s]
                val line = if (a == null || !a.answered) stringResource(R.string.tier_source_none, sourceLabel(s))
                else stringResource(R.string.tier_source_line, sourceLabel(s), a.top ?: "", OnlineConfirm.displayPercent(a.topScore))
                Text(line, style = MaterialTheme.typography.bodySmall)
            }
            val missingNames = o.missingAngles.map { stringResource(angleLabel(it)) }.joinToString(", ")
            if (o.tier != OnlineConfirm.Tier.CONFIRMED && o.reasons.isNotEmpty()) {
                Text(stringResource(R.string.tier_why), style = MaterialTheme.typography.labelLarge)
                o.reasons.forEach { r ->
                    Text("• " + reasonText(r, missingNames), style = MaterialTheme.typography.bodySmall)
                }
            }
            if (o.checksTier == OnlineConfirm.Tier.CONFIRMED && o.tier != OnlineConfirm.Tier.CONFIRMED || o.needsVerification) {
                Button(onClick = onVerify, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.verify_button))
                }
            } else {
                OutlinedButton(onClick = onVerify, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.verify_open))
                }
            }
        }
    }
}

/** Fungi: spore print colour and key features, checked by the person against the reference. */
@Composable
fun FungusFeatureChecklist(
    sporePrint: OnlineConfirm.FeatureAnswer,
    keyFeatures: OnlineConfirm.FeatureAnswer,
    onSporePrint: (OnlineConfirm.FeatureAnswer) -> Unit,
    onKeyFeatures: (OnlineConfirm.FeatureAnswer) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(R.string.fungi_checklist_title), style = MaterialTheme.typography.titleSmall)
        FeatureRow(stringResource(R.string.fungi_spore_q), sporePrint, onSporePrint)
        FeatureRow(stringResource(R.string.fungi_features_q), keyFeatures, onKeyFeatures)
    }
}

@Composable
private fun FeatureRow(q: String, value: OnlineConfirm.FeatureAnswer, onChange: (OnlineConfirm.FeatureAnswer) -> Unit) {
    Column {
        Text(q, style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = value == OnlineConfirm.FeatureAnswer.MATCHES,
                onClick = { onChange(if (value == OnlineConfirm.FeatureAnswer.MATCHES) OnlineConfirm.FeatureAnswer.UNCHECKED else OnlineConfirm.FeatureAnswer.MATCHES) },
                label = { Text(stringResource(R.string.fungi_matches)) },
            )
            FilterChip(
                selected = value == OnlineConfirm.FeatureAnswer.DIFFERS,
                onClick = { onChange(if (value == OnlineConfirm.FeatureAnswer.DIFFERS) OnlineConfirm.FeatureAnswer.UNCHECKED else OnlineConfirm.FeatureAnswer.DIFFERS) },
                label = { Text(stringResource(R.string.fungi_differs)) },
            )
        }
    }
}

private fun excerpt(text: String?, max: Int = 280): String? {
    val t = text?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    if (t.length <= max) return t
    val cut = t.substring(0, max)
    val end = cut.lastIndexOf(". ")
    return if (end > 80) cut.substring(0, end + 1) else cut.trimEnd() + "…"
}

/**
 * Mandatory side-by-side verification before "Confirmed match": the person's photos next to the match's
 * reference photos (swipeable, tap to zoom), and the pack's lookalikes with how to tell them apart.
 */
@Composable
fun VerifyMatchDialog(
    suggestion: OnlineSuggestion,
    photos: List<Photo>,
    vm: AppViewModel,
    onVerdict: (OnlineConfirm.Verdict) -> Unit,
    onDismiss: () -> Unit,
) {
    val pack = vm.pack
    val name = suggestion.common?.takeIf { it.isNotBlank() }
        ?: suggestion.packIndex?.let { pack?.species?.commonNames?.get(it) }
        ?: suggestion.scientific
    val packRefs = rememberPackZoomItems(pack, suggestion.packIndex, name)
    val userItems = rememberUserZoomItems(photos)
    var zoom by remember { mutableStateOf<Pair<Boolean, Int>?>(null) }
    val idx = suggestion.packIndex
    val lookalikes: List<Lookalike> = remember(idx, pack) {
        if (idx != null && pack != null) pack.lookalikes(idx) else emptyList()
    }
    val matchDescription = remember(idx, pack) { if (idx != null && pack != null) excerpt(pack.description(idx).first) else null }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        BackHandler(onBack = onDismiss)
        Column(
            Modifier.fillMaxSize().padding(8.dp).clip(MaterialTheme.shapes.large)
                .background(MaterialTheme.colorScheme.surface).padding(14.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.verify_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(name, style = MaterialTheme.typography.titleSmall)
                    if (name != suggestion.scientific) Text(suggestion.scientific, fontStyle = FontStyle.Italic, style = MaterialTheme.typography.bodySmall)
                }
                IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.compare_close)) }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) {
                    UserPhotoPager(photos, height = 240.dp, onPhotoClick = { i -> zoom = true to i })
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(R.string.compare_reference), style = MaterialTheme.typography.titleSmall)
                    SimplePager(packRefs, name) { i -> zoom = false to i }
                }
            }
            matchDescription?.let {
                Text(stringResource(R.string.verify_match_description), style = MaterialTheme.typography.labelLarge)
                Text(it, style = MaterialTheme.typography.bodySmall)
            }
            Text(stringResource(R.string.verify_lookalikes), style = MaterialTheme.typography.titleSmall)
            if (lookalikes.isEmpty()) {
                Text(stringResource(R.string.verify_no_lookalikes), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            lookalikes.take(4).forEach { lk ->
                LookalikeCard(lk, pack) { li -> zoom = null; vm.go(Screen.Species(li, Tier.LOW)); onDismiss() }
            }
            Text(stringResource(R.string.verify_question), style = MaterialTheme.typography.titleSmall)
            Button(onClick = { onVerdict(OnlineConfirm.Verdict.MATCHES); onDismiss() }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.verify_matches))
            }
            OutlinedButton(onClick = { onVerdict(OnlineConfirm.Verdict.LOOKALIKE); onDismiss() }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.verify_lookalike))
            }
            OutlinedButton(onClick = { onVerdict(OnlineConfirm.Verdict.DIFFERENT); onDismiss() }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.verify_different))
            }
        }
    }

    zoom?.let { (user, i) ->
        ZoomablePhotoDialog(
            referencePhotos = packRefs,
            initialReferenceIndex = if (user) 0 else i,
            userPhotos = userItems,
            initialUserIndex = if (user) i else 0,
            startOnUserPhoto = user,
            onClose = { zoom = null },
        )
    }
}

@Composable
private fun SimplePager(items: List<ZoomablePhotoItem>, name: String, onClick: (Int) -> Unit) {
    if (items.isEmpty()) {
        Box(
            Modifier.fillMaxWidth().height(240.dp).clip(MaterialTheme.shapes.large)
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) { Text(stringResource(R.string.verify_no_reference), style = MaterialTheme.typography.bodySmall) }
        return
    }
    val pager = rememberPagerState { items.size }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        HorizontalPager(pager, Modifier.fillMaxWidth().height(240.dp).clip(MaterialTheme.shapes.large)) { i ->
            Box(Modifier.fillMaxSize().clickable { onClick(i) }) {
                Image(items[i].bitmap, contentDescription = stringResource(R.string.photo_of, name),
                    contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                ZoomHintBadge(Modifier.align(Alignment.BottomEnd).padding(8.dp), compact = true)
            }
        }
        Text(stringResource(R.string.verify_photo_n, pager.currentPage + 1, items.size), style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun LookalikeCard(lk: Lookalike, pack: RegionPack?, onOpen: (Int) -> Unit) {
    val li = lk.speciesId?.let { pack?.indexOfSpeciesId(it) }
    val desc = remember(li, pack) { if (li != null && pack != null) excerpt(pack.description(li).first) else null }
    val photos = rememberPackZoomItems(pack, li, lk.name)
    var zoomAt by remember { mutableStateOf<Int?>(null) }
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (li != null && pack != null) {
                    SpeciesThumb(pack, li, if (pack.safety[li]?.isDeadly == true) org.openwild.app.ui.theme.Danger else Leaf, size = 48.dp)
                }
                Column(Modifier.padding(start = 8.dp).weight(1f)) {
                    Text(lk.name, fontStyle = FontStyle.Italic, style = MaterialTheme.typography.titleSmall)
                    li?.let { pack?.species?.commonNames?.get(it) }?.takeIf { it.isNotBlank() }?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall)
                    }
                    Text(lk.danger.uppercase(), style = MaterialTheme.typography.labelSmall,
                        color = if (lk.danger == "deadly" || lk.danger == "toxic") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (photos.isNotEmpty()) SimplePager(photos, lk.name) { i -> zoomAt = i }
            Text(
                desc ?: stringResource(R.string.verify_lookalike_no_description),
                style = MaterialTheme.typography.bodySmall,
            )
            if (li != null) TextButton(onClick = { onOpen(li) }) { Text(stringResource(R.string.plantnet_in_pack)) }
        }
    }
    zoomAt?.let { i ->
        ZoomablePhotoDialog(referencePhotos = photos, initialReferenceIndex = i, onClose = { zoomAt = null })
    }
}
