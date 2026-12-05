package org.openwild.app.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.openwild.app.R
import org.openwild.app.core.Notice
import org.openwild.app.core.Tier
import org.openwild.app.pack.ByteSize
import org.openwild.app.pack.RegionPack
import org.openwild.app.pack.TransferProgress
import org.openwild.app.ui.theme.Caution
import org.openwild.app.ui.theme.CautionBg
import org.openwild.app.ui.theme.Danger
import org.openwild.app.ui.theme.DangerBg
import org.openwild.app.ui.theme.OnDangerBg
import org.openwild.app.ui.theme.OnCautionBg
import org.openwild.app.ui.theme.Psychedelic
import org.openwild.app.ui.theme.PsychedelicBg
import org.openwild.app.ui.theme.Safe

@Composable
fun ScrollColumn(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        content = content,
    )
}

@Composable
fun WarningBox(text: String, danger: Boolean = true) {
    Row(
        Modifier.fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .background(if (danger) DangerBg else CautionBg)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Warning, contentDescription = null, tint = if (danger) Danger else Caution)
        Spacer(Modifier.width(12.dp))
        Text(text, color = if (danger) OnDangerBg else OnCautionBg, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun Pill(
    text: String,
    fg: Color,
    bg: Color,
    icon: ImageVector? = null,
    contentDescription: String? = null,
    singleLine: Boolean = false,
) {
    val description = if (contentDescription != null) {
        Modifier.clearAndSetSemantics { this.contentDescription = contentDescription }
    } else {
        Modifier
    }
    Row(
        Modifier.clip(CircleShape).background(bg).then(description).padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(4.dp))
        }
        Text(
            text,
            color = fg,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            maxLines = if (singleLine) 1 else Int.MAX_VALUE,
            softWrap = !singleLine,
            overflow = if (singleLine) TextOverflow.Ellipsis else TextOverflow.Clip,
        )
    }
}

/**
 * Safety badge for lists and photos. A reported food use is not a verdict that the plant is safe to eat,
 * and mushrooms never get that badge. The on-photo word is "Food"; the spoken description stays the full phrase.
 */
@Composable
fun DangerBadge(flags: RegionPack.SafetyFlags?, fungus: Boolean = false) {
    when {
        flags == null -> Unit
        flags.isDeadly -> Pill(stringResource(R.string.badge_deadly), Color.White, Danger)
        flags.psychoactive -> Pill(stringResource(R.string.badge_psychoactive), Psychedelic, PsychedelicBg)
        flags.toxicity == "serious" -> Pill(stringResource(R.string.badge_toxic), Danger, DangerBg)
        flags.toxicity == "mild" -> Pill(stringResource(R.string.badge_caution), Caution, CautionBg)
        !fungus && flags.edibility.startsWith("edible") -> Pill(
            stringResource(R.string.badge_food_reported),
            MaterialTheme.colorScheme.onSurface,
            MaterialTheme.colorScheme.surfaceVariant,
            contentDescription = stringResource(R.string.badge_food_reported_cd),
            singleLine = true,
        )
        else -> Unit
    }
}

@Composable
fun tierColor(t: Tier) = when (t) {
    Tier.HIGH -> Safe
    Tier.MEDIUM -> Caution
    else -> Danger
}

@Composable
fun tierLabel(t: Tier) = stringResource(
    when (t) {
        Tier.HIGH -> R.string.tier_high
        Tier.MEDIUM -> R.string.tier_medium
        Tier.LOW -> R.string.tier_low
        Tier.UNKNOWN -> R.string.tier_unknown
    },
)

/** Animated circular confidence gauge. */
@Composable
fun ConfidenceRing(percent: Int, color: Color, size: Dp = 88.dp, stroke: Dp = 9.dp) {
    val target = (percent.coerceIn(0, 100)) / 100f
    val progress by animateFloatAsState(targetValue = target, animationSpec = tween(900), label = "confidence")
    val track = MaterialTheme.colorScheme.surfaceVariant
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val s = Stroke(width = stroke.toPx(), cap = StrokeCap.Round)
            drawArc(track, startAngle = -90f, sweepAngle = 360f, useCenter = false, style = s)
            drawArc(color, startAngle = -90f, sweepAngle = 360f * progress, useCenter = false, style = s)
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("$percent%", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, color = color)
        }
    }
}

/** Card with a coloured title row, used for Harms / Benefits / Feeling / Survival sections. */
@Composable
fun SectionCard(title: String, icon: ImageVector, tint: Color, content: @Composable ColumnScope.() -> Unit) {
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(32.dp).clip(RoundedCornerShape(10.dp)).background(tint.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) { Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp)) }
                Spacer(Modifier.width(10.dp))
                Text(title, style = MaterialTheme.typography.titleMedium, color = tint)
            }
            content()
        }
    }
}

@Composable
fun Field(label: String, value: String?) {
    if (value.isNullOrBlank()) return
    Column {
        Text(label.uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(2.dp))
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
fun noticeText(n: Notice): String = stringResource(
    when (n) {
        Notice.NOT_CONFIDENT_EATING -> R.string.notice_not_confident_eating
        Notice.NOT_CONFIDENT_DO_NOT_EAT -> R.string.notice_not_confident
        Notice.NOT_IN_LIBRARY -> R.string.notice_not_in_library
        Notice.NO_SAFETY_DATA -> R.string.notice_no_safety_data
        Notice.NEED_UNDERSIDE_PHOTO -> R.string.notice_need_underside
        Notice.MUSHROOM_POOR_SURVIVAL_FOOD -> R.string.notice_mushroom_survival
        Notice.LEGAL_WARNING -> R.string.legal_warning
        Notice.NOT_EXPERT_REVIEWED -> R.string.notice_not_reviewed
        Notice.GROUP_LEVEL_ONLY -> R.string.notice_group_level
    },
)

fun isDangerNotice(n: Notice) = n != Notice.MUSHROOM_POOR_SURVIVAL_FOOD && n != Notice.NOT_EXPERT_REVIEWED

@Composable
fun Footer() {
    Text(
        stringResource(R.string.footer),
        style = MaterialTheme.typography.labelLarge,
        color = Danger,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
    )
}

@Composable
fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
}



/** Label for a transfer: "Downloading 42% · 120 of 290 MB", or bytes only when the size is unknown. */
@Composable
fun transferProgressLabel(progress: TransferProgress): String {
    val amount = if (progress.known) ByteSize.formatRange(progress.bytesDone, progress.bytesTotal) else ByteSize.format(progress.bytesDone)
    return when {
        progress.installing && progress.known -> stringResource(R.string.status_installing_bytes, progress.percent ?: 0, amount)
        progress.installing -> stringResource(R.string.status_installing_bytes_unknown, amount)
        progress.known -> stringResource(R.string.status_downloading_bytes, progress.percent ?: 0, amount)
        else -> stringResource(R.string.status_downloading_bytes_unknown, amount)
    }
}

/**
 * Real transfer progress: a spinning indicator while work is in progress, a determinate
 * bar and percentage when the size is known, and bytes so far (no fake percent) when it is not.
 */
@Composable
fun TransferProgressBar(progress: TransferProgress, modifier: Modifier = Modifier) {
    val label = transferProgressLabel(progress)
    val fraction = progress.fraction
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (fraction != null) {
            LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
        } else {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
    }
}

/**
 * Optional: suggest the user's region from the phone's approximate location. Nothing is asked until the
 * user taps this, and the location never leaves the phone.
 */
@Composable
fun UseLocationButton(vm: AppViewModel) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val launcher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) { granted -> if (granted) vm.detectRegion() }
    androidx.compose.material3.OutlinedButton(
        onClick = {
            val ok = androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.ACCESS_COARSE_LOCATION) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED
            if (ok) vm.detectRegion() else launcher.launch(android.Manifest.permission.ACCESS_COARSE_LOCATION)
        },
        modifier = Modifier.fillMaxWidth(),
    ) {
        Icon(androidx.compose.material.icons.Icons.Filled.Place, null, Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(stringResource(R.string.use_my_location))
    }
}
