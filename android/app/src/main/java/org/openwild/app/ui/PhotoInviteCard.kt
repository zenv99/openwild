package org.openwild.app.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.openwild.app.R
import org.openwild.app.core.PhotoInvite
import org.openwild.app.pack.RegionPack
import org.openwild.app.ui.theme.Leaf

/** Which plants the person dismissed the invitation for, or already sent something for. Stays on the phone. */
object PhotoInvitePrefs {
    private fun prefs(c: Context) = c.getSharedPreferences("photo_invite", Context.MODE_PRIVATE)
    private fun set(c: Context, name: String) = prefs(c).getStringSet(name, emptySet()).orEmpty()
    fun dismissed(c: Context, key: String) = key in set(c, "dismissed")
    fun sent(c: Context, key: String) = key in set(c, "sent")
    fun dismiss(c: Context, key: String) = prefs(c).edit().putStringSet("dismissed", set(c, "dismissed") + key).apply()
    fun markSent(c: Context, key: String) = prefs(c).edit().putStringSet("sent", set(c, "sent") + key).apply()
}

/**
 * A warm, dismissible card on a plant page that has no photo of its own, or is rare or protected.
 * One tap opens the existing send screen, set to this plant. Nothing is sent unless the person taps Send.
 */
@Composable
fun PhotoInviteCard(pack: RegionPack, index: Int) {
    val context = LocalContext.current
    val scientific = pack.species.scientificNames[index]
    val display = pack.species.commonNames[index] ?: scientific
    val key = remember(pack.regionId, scientific) { PhotoInvite.key(pack.regionId, scientific) }
    val reason by produceState(PhotoInvite.Reason.NONE, pack, index) {
        value = withContext(Dispatchers.IO) {
            val shown = if (pack.hasPhotos) runCatching { pack.photos(index).size }.getOrDefault(0) else 0
            PhotoInvite.reason(pack.photoCount(index), shown, scientific)
        }
    }
    var dismissed by remember(key) { mutableStateOf(PhotoInvitePrefs.dismissed(context, key)) }
    var sentBefore by remember(key) { mutableStateOf(PhotoInvitePrefs.sent(context, key)) }
    var thankedNow by remember(key) { mutableStateOf(false) }
    var thanksName by remember(key) { mutableStateOf("Anonymous") }
    var sending by remember(key) { mutableStateOf(false) }
    var queued by remember(key) { mutableStateOf(false) }

    when (PhotoInvite.shown(reason, PhotoInbox.enabled, dismissed, sentBefore, thankedNow)) {
        PhotoInvite.Shown.HIDDEN -> return
        PhotoInvite.Shown.THANKS -> {
            InviteContainer {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    InviteIcon(Icons.Filled.Favorite)
                    Spacer(Modifier.width(10.dp))
                    Text(stringResource(R.string.invite_thanks_title, thanksName), fontWeight = FontWeight.Bold)
                }
                Text(stringResource(R.string.invite_thanks_body), style = MaterialTheme.typography.bodyMedium)
                if (queued) Text(
                    stringResource(R.string.invite_thanks_queued), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            return
        }
        PhotoInvite.Shown.INVITE -> Unit
    }

    val rare = PhotoInvite.isRareReason(reason)
    InviteContainer {
        Row(verticalAlignment = Alignment.CenterVertically) {
            InviteIcon(Icons.Filled.AddAPhoto)
            Spacer(Modifier.width(10.dp))
            Text(
                stringResource(if (rare) R.string.invite_title_rare else R.string.invite_title_photo),
                style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
            )
        }
        Text(
            when (reason) {
                PhotoInvite.Reason.NEEDS_PHOTO_AND_RARE -> stringResource(R.string.invite_body_photo_rare, display)
                PhotoInvite.Reason.RARE -> stringResource(R.string.invite_body_rare, display)
                else -> stringResource(R.string.invite_body_photo, display)
            },
            style = MaterialTheme.typography.bodyMedium,
        )
        if (rare) {
            Text(stringResource(R.string.invite_rare_private), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
            Text(stringResource(R.string.invite_rare_gentle), style = MaterialTheme.typography.bodySmall)
        }
        Text(
            stringResource(R.string.invite_optional), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { PhotoInvitePrefs.dismiss(context, key); dismissed = true }) {
                Text(stringResource(R.string.invite_dismiss))
            }
            Spacer(Modifier.width(8.dp))
            Button(onClick = { sending = true }) { Text(stringResource(R.string.invite_share)) }
        }
    }

    if (sending) {
        IdSubmitDialog(
            regionId = pack.regionId,
            photos = emptyList(),
            deviceTop = emptyList(),
            online = emptyList(),
            onlineTop = "",
            highConfidence = false,
            forPlant = scientific,
            onSent = { sent, credit ->
                    PhotoInvitePrefs.markSent(context, key)
                    thanksName = PhotoInvite.thanksName(credit)
                    queued = !sent
                    thankedNow = true
            },
        ) { sending = false }
    }
}

@Composable
private fun InviteContainer(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

@Composable
private fun InviteIcon(icon: androidx.compose.ui.graphics.vector.ImageVector) {
    Box(
        Modifier.size(32.dp).clip(RoundedCornerShape(10.dp)).background(Leaf.copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, contentDescription = null, tint = Leaf, modifier = Modifier.size(18.dp)) }
}
