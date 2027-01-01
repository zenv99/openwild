package org.openwild.app.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Eco
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.openwild.app.R
import org.openwild.app.core.Tier
import org.openwild.app.pack.RegionPack
import org.openwild.app.ui.theme.Leaf
import kotlin.math.roundToInt

/** One ranked suggestion from an online identification check. */
data class OnlineSuggestion(
    val scientific: String,
    val common: String?,
    val score: Double,
    val packIndex: Int?,
    val exampleBitmap: Bitmap? = null,
    val exampleUrls: List<String> = emptyList(),
    val exampleCredit: String? = null,
    val exampleIsGarden: Boolean = false,
)

private object RemoteImageCache {
    val cache = object : LruCache<String, ImageBitmap>(8 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
    }
}

/** The user's own photos, swipeable, so an online result never leads with a service image. */
@Composable
fun UserPhotoPager(
    photos: List<Photo>,
    modifier: Modifier = Modifier,
    height: Dp = 200.dp,
    onPhotoClick: ((Int) -> Unit)? = null,
) {
    if (photos.isEmpty()) return
    val pager = rememberPagerState { photos.size }
    var standaloneZoomAt by remember { mutableStateOf<Int?>(null) }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(R.string.your_photos), style = MaterialTheme.typography.titleSmall)
        HorizontalPager(
            pager,
            Modifier.fillMaxWidth().height(height).clip(MaterialTheme.shapes.large),
        ) { i ->
            val photo = photos[i]
            Box(
                Modifier.fillMaxSize()
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .clickable { if (onPhotoClick != null) onPhotoClick(i) else standaloneZoomAt = i },
            ) {
                Image(
                    photo.bitmap.asImageBitmap(),
                    contentDescription = stringResource(R.string.your_photo),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                Text(
                    stringResource(photo.part.label),
                    color = androidx.compose.ui.graphics.Color.White,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.align(Alignment.TopStart).padding(10.dp)
                        .clip(RoundedCornerShape(50))
                        .background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.55f))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                )
                ZoomHintBadge(Modifier.align(Alignment.BottomEnd).padding(8.dp), compact = true)
            }
        }
        if (photos.size > 1) PagerDots(pager.currentPage, photos.size)
    }
    standaloneZoomAt?.let { start ->
        val userItems = rememberUserZoomItems(photos)
        ZoomablePhotoDialog(
            referencePhotos = emptyList(),
            userPhotos = userItems,
            initialUserIndex = start,
            startOnUserPhoto = true,
            onClose = { standaloneZoomAt = null },
        )
    }
}

@Composable
private fun PagerDots(current: Int, total: Int) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(total) { i ->
            Box(
                Modifier.padding(horizontal = 3.dp).size(if (i == current) 8.dp else 6.dp).clip(CircleShape)
                    .background(
                        if (i == current) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.25f),
                    ),
            )
        }
    }
}

@Composable
fun OnlineSuggestionList(
    suggestions: List<OnlineSuggestion>,
    vm: AppViewModel,
    photos: List<Photo>,
    onCompare: (OnlineSuggestion) -> Unit,
) {
    if (suggestions.isEmpty()) return
    Text(stringResource(R.string.online_suggestions), style = MaterialTheme.typography.titleSmall)
    suggestions.forEachIndexed { i, s ->
        OnlineSuggestionRow(s, vm, highlight = i == 0, onClick = { onCompare(s) })
    }
    TextButton(onClick = { ReportSightingHook.openIfPresent(photos) }, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.none_of_these_match))
    }
}

@Composable
private fun OnlineSuggestionRow(
    s: OnlineSuggestion,
    vm: AppViewModel,
    highlight: Boolean,
    onClick: () -> Unit,
) {
    val pack = vm.pack
    val common = s.common?.takeIf { it.isNotBlank() } ?: s.packIndex?.let { pack?.species?.commonNames?.get(it) }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
            .background(if (highlight) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer)
            .clickable(onClick = onClick)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SuggestionThumb(s, pack, size = 56.dp)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(common ?: s.scientific, style = MaterialTheme.typography.titleSmall)
            if (common != null) Text(s.scientific, fontStyle = FontStyle.Italic, style = MaterialTheme.typography.bodySmall)
            val idx = s.packIndex
            if (idx != null && pack != null) DangerBadge(pack.safety[idx], fungus = pack.species.isFungus[idx])
            else Text(stringResource(R.string.online_not_in_pack), style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            s.exampleCredit?.takeIf { it.isNotBlank() }?.let {
                Text(
                    stringResource(if (s.exampleIsGarden) R.string.online_example_garden else R.string.online_example, it),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Text("${org.openwild.app.core.OnlineConfirm.displayPercent(s.score)}%", fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun SuggestionThumb(s: OnlineSuggestion, pack: RegionPack?, size: Dp) {
    val idx = s.packIndex
    if (idx != null && pack != null) {
        val tint = if (pack.safety[idx]?.isDeadly == true) org.openwild.app.ui.theme.Danger else Leaf
        SpeciesThumb(pack, idx, tint, size = size)
        return
    }
    val local = s.exampleBitmap?.asImageBitmap()
    val url = s.exampleUrls.firstOrNull()
    val remote by produceState(url?.let { RemoteImageCache.cache.get(it) }, url) {
        if (value == null && url != null) {
            value = withContext(Dispatchers.IO) { fetchRemoteImage(url) }?.also { RemoteImageCache.cache.put(url, it) }
        }
    }
    val bmp = local ?: remote
    Box(
        Modifier.size(size).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        if (bmp != null) {
            Image(bmp, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Icon(Icons.Filled.Eco, null, tint = Leaf)
        }
    }
}

/** Side-by-side: the user's photos and this species' photos (pack photos when the species is on the phone). */
@Composable
fun OnlineCompareDialog(
    suggestion: OnlineSuggestion,
    photos: List<Photo>,
    vm: AppViewModel,
    onDismiss: () -> Unit,
) {
    val pack = vm.pack
    val name = suggestion.common?.takeIf { it.isNotBlank() }
        ?: suggestion.packIndex?.let { pack?.species?.commonNames?.get(it) }
        ?: suggestion.scientific
    val creditLabel = suggestion.exampleCredit?.takeIf { it.isNotBlank() }?.let {
        stringResource(if (suggestion.exampleIsGarden) R.string.online_example_garden else R.string.online_example, it)
    }
    val refItems = rememberReferenceZoomItems(suggestion, pack, name, creditLabel)
    val userItems = rememberUserZoomItems(photos)
    var zoomStart by remember { mutableStateOf<Pair<Boolean, Int>?>(null) }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        BackHandler(onBack = onDismiss)
        Column(
            Modifier.fillMaxWidth().padding(12.dp).clip(MaterialTheme.shapes.large)
                .background(MaterialTheme.colorScheme.surface).padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(name, style = MaterialTheme.typography.titleMedium)
                    if (name != suggestion.scientific) {
                        Text(suggestion.scientific, fontStyle = FontStyle.Italic, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(
                        "${org.openwild.app.core.OnlineConfirm.displayPercent(suggestion.score)}%",
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.compare_close))
                }
            }
            Text(
                stringResource(R.string.online_never_eat),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            suggestion.packIndex?.let { idx ->
                pack?.let { DangerBadge(it.safety[idx], fungus = it.species.isFungus[idx]) }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    UserPhotoPager(photos, height = 220.dp, onPhotoClick = { i -> zoomStart = true to i })
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(R.string.compare_reference), style = MaterialTheme.typography.titleSmall)
                    ReferencePager(
                        items = refItems,
                        name = name,
                        creditLabel = creditLabel.takeIf { refItems.none { item -> item.regionPhoto != null } },
                        onPhotoClick = { i -> zoomStart = false to i },
                    )
                }
            }
            val idx = suggestion.packIndex
            if (idx != null) {
                TextButton(onClick = {
                    vm.go(Screen.Species(idx, Tier.LOW))
                    onDismiss()
                }) { Text(stringResource(R.string.plantnet_in_pack)) }
            }
        }
    }

    zoomStart?.let { (startUser, idx) ->
        ZoomablePhotoDialog(
            referencePhotos = refItems,
            initialReferenceIndex = if (startUser) 0 else idx,
            userPhotos = userItems,
            initialUserIndex = if (startUser) idx else 0,
            startOnUserPhoto = startUser,
            onClose = { zoomStart = null },
        )
    }
}

@Composable
private fun rememberReferenceZoomItems(
    suggestion: OnlineSuggestion,
    pack: RegionPack?,
    name: String,
    creditLabel: String?,
): List<ZoomablePhotoItem> {
    val idx = suggestion.packIndex
    val packItems by produceState<List<ZoomablePhotoItem>>(emptyList(), pack, idx, name) {
        if (idx != null && pack != null) {
            value = withContext(Dispatchers.IO) {
                pack.photos(idx).mapNotNull { p ->
                    runCatching { BitmapFactory.decodeByteArray(p.bytes, 0, p.bytes.size)?.asImageBitmap() }
                        .getOrNull()
                        ?.let { bmp -> ZoomablePhotoItem(bitmap = bmp, title = name, regionPhoto = p) }
                }
            }
        }
    }
    val remote by produceState<List<ImageBitmap>>(emptyList(), suggestion.exampleUrls) {
        if (packItems.isEmpty() && suggestion.exampleUrls.isNotEmpty()) {
            value = withContext(Dispatchers.IO) {
                suggestion.exampleUrls.take(6).mapNotNull { url ->
                    RemoteImageCache.cache.get(url) ?: fetchRemoteImage(url)?.also { RemoteImageCache.cache.put(url, it) }
                }
            }
        }
    }
    val localExample = remember(suggestion.exampleBitmap) { suggestion.exampleBitmap?.asImageBitmap() }
    return remember(packItems, localExample, remote, name, creditLabel) {
        when {
            packItems.isNotEmpty() -> packItems
            localExample != null -> {
                val imgs = listOf(localExample) + remote.filter { it !== localExample }
                imgs.map { ZoomablePhotoItem(bitmap = it, title = name, credit = creditLabel) }
            }
            else -> remote.map { ZoomablePhotoItem(bitmap = it, title = name, credit = creditLabel) }
        }
    }
}

@Composable
private fun ReferencePager(
    items: List<ZoomablePhotoItem>,
    name: String,
    creditLabel: String?,
    onPhotoClick: (Int) -> Unit,
) {
    if (items.isEmpty()) {
        Box(
            Modifier.fillMaxWidth().height(220.dp).clip(MaterialTheme.shapes.large)
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Filled.Eco, contentDescription = null, tint = Leaf, modifier = Modifier.size(40.dp)) }
        return
    }
    val pager = rememberPagerState { items.size }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        HorizontalPager(
            pager,
            Modifier.fillMaxWidth().height(220.dp).clip(MaterialTheme.shapes.large),
        ) { i ->
            Box(Modifier.fillMaxSize().clickable { onPhotoClick(i) }) {
                Image(
                    items[i].bitmap,
                    contentDescription = stringResource(R.string.photo_of, name),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                ZoomHintBadge(Modifier.align(Alignment.BottomEnd).padding(8.dp), compact = true)
            }
        }
        if (items.size > 1) PagerDots(pager.currentPage, items.size)
        creditLabel?.takeIf { it.isNotBlank() }?.let {
            Text(
                it,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
