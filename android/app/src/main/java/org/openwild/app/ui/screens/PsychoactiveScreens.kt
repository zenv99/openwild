package org.openwild.app.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.Eco
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Forest
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.openwild.app.R
import org.openwild.app.core.PsychoactiveCollection
import org.openwild.app.core.StudyText
import org.openwild.app.core.Tier
import org.openwild.app.pack.PhotoOrder
import org.openwild.app.pack.RegionPack
import org.openwild.app.ui.AppViewModel
import org.openwild.app.ui.DangerBadge
import org.openwild.app.ui.Footer
import org.openwild.app.ui.Pill
import org.openwild.app.ui.RelatedBanner
import org.openwild.app.ui.Screen
import org.openwild.app.ui.SectionCard
import org.openwild.app.ui.SpeciesCover
import org.openwild.app.ui.UiState
import org.openwild.app.ui.ZoomHintBadge
import org.openwild.app.ui.ZoomablePhotoDialog
import org.openwild.app.ui.isBorrowedStage
import org.openwild.app.ui.rememberBundledCover
import org.openwild.app.ui.rememberLookalikePhotos
import org.openwild.app.ui.rememberPsychoactiveAssets
import org.openwild.app.ui.rememberStudyPhotos
import org.openwild.app.ui.stageLabel
import org.openwild.app.ui.theme.Danger
import org.openwild.app.ui.theme.Psychedelic
import org.openwild.app.ui.theme.PsychedelicBg

private val HeroGradient = Brush.linearGradient(listOf(Color(0xFF3B1E54), Color(0xFF6A1B9A), Color(0xFF1E4D3A)))
private val Scrim = Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.25f), Color.Black.copy(alpha = 0.85f)))
private val Lavender = Color(0xFFE6C8FA)

@Composable
private fun rememberCollection(pack: RegionPack): List<PsychoactiveCollection.Entry>? {
    val entries by produceState<List<PsychoactiveCollection.Entry>?>(null, pack) {
        value = withContext(Dispatchers.IO) { runCatching { pack.psychoactiveCollection() }.getOrDefault(emptyList()) }
    }
    return entries
}

private fun RegionPack.displayName(i: Int): String = species.commonNames[i] ?: species.scientificNames[i]

/** Explore entry point: a hero card with a photo from the collection. Hidden when the pack has none. */
@Composable
fun PsychoactiveCollectionCard(pack: RegionPack, vm: AppViewModel) {
    val members = rememberCollection(pack) ?: return
    if (members.isEmpty()) return
    val hero = members.firstOrNull { it.photoCount > 0 }?.index
    val photos = members.sumOf { it.photoCount }
    Box(
        Modifier.fillMaxWidth().height(168.dp).clip(MaterialTheme.shapes.extraLarge)
            .background(HeroGradient)
            .clickable { vm.go(Screen.Psychoactive) },
    ) {
        if (hero != null) SpeciesCover(pack, hero, Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Scrim))
        Box(
            Modifier.fillMaxSize().background(
                Brush.horizontalGradient(listOf(Color(0xCC2A1240), Color(0x662A1240), Color.Transparent)),
            ),
        )
        Column(
            Modifier.align(Alignment.BottomStart).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Filled.Psychology, null, tint = Lavender, modifier = Modifier.size(18.dp))
                Text(
                    stringResource(R.string.psycho_collection_kicker).uppercase(),
                    color = Lavender, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold,
                )
            }
            Text(
                stringResource(R.string.psycho_collection_title),
                color = Color.White, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
            )
            Text(
                stringResource(R.string.psycho_collection_counts, members.size, photos),
                color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.bodySmall,
            )
        }
        Row(
            Modifier.align(Alignment.TopEnd).padding(12.dp).clip(RoundedCornerShape(50))
                .background(Color.White.copy(alpha = 0.2f)).padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.psycho_collection_open), color = Color.White, style = MaterialTheme.typography.labelMedium)
            Icon(Icons.AutoMirrored.Filled.ArrowForward, null, tint = Color.White, modifier = Modifier.size(16.dp))
        }
    }
}

/** The collection: hero, All / Plants / Fungi chips, and a photo grid of every flagged species. */
@Composable
fun PsychoactiveCollectionScreen(vm: AppViewModel) {
    val pack = vm.pack ?: return
    val members = rememberCollection(pack)
    val assets = rememberPsychoactiveAssets()
    var kind by rememberSaveable(pack.regionId) { mutableStateOf(PsychoactiveCollection.ALL) }
    val shown = remember(members, kind) { PsychoactiveCollection.filter(members ?: emptyList(), kind) }
    val hero = members?.firstOrNull { it.photoCount > 0 }?.index

    LazyVerticalGrid(
        columns = GridCells.Adaptive(160.dp),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Box(Modifier.fillMaxWidth().height(230.dp).clip(MaterialTheme.shapes.extraLarge).background(HeroGradient)) {
                if (hero != null) SpeciesCover(pack, hero, Modifier.fillMaxSize())
                Box(Modifier.fillMaxSize().background(Scrim))
                Column(Modifier.align(Alignment.BottomStart).padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        stringResource(R.string.psycho_collection_title),
                        color = Color.White, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold,
                    )
                    Text(
                        stringResource(R.string.psycho_collection_sub, pack.regionName),
                        color = Color.White.copy(alpha = 0.88f), style = MaterialTheme.typography.bodyMedium,
                    )
                    if (members != null) {
                        Text(
                            stringResource(R.string.psycho_collection_counts, members.size, members.sumOf { it.photoCount }),
                            color = Lavender, style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            val all = members ?: emptyList()
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val chips = listOf(
                    PsychoactiveCollection.ALL to R.string.filter_all,
                    PsychoactiveCollection.PLANTS to R.string.kind_plant,
                    PsychoactiveCollection.FUNGI to R.string.kind_fungus,
                ).filter { (k, _) -> k == PsychoactiveCollection.ALL || PsychoactiveCollection.filter(all, k).isNotEmpty() }
                items(chips) { (k, label) ->
                    FilterChip(
                        selected = kind == k,
                        onClick = { kind = k },
                        label = { Text(stringResource(label) + " · " + PsychoactiveCollection.filter(all, k).size) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = PsychedelicBg, selectedLabelColor = Psychedelic,
                        ),
                    )
                }
            }
        }
        if (members == null) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(stringResource(R.string.explore_loading), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else if (shown.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) { Text(stringResource(R.string.psycho_collection_empty)) }
        }
        gridItems(shown, key = { it.index }) { e ->
            CollectionTile(pack, e, assets) { vm.go(Screen.PsychoactiveDetail(e.index)) }
        }
        item(span = { GridItemSpan(maxLineSpan) }) { Footer() }
    }
}

@Composable
private fun CollectionTile(pack: RegionPack, e: PsychoactiveCollection.Entry, assets: org.openwild.app.ui.PsychoactiveAssets.Data?, onClick: () -> Unit) {
    val i = e.index
    val sci = pack.species.scientificNames[i]
    val wrongCover = remember(pack, i) {
        pack.hasPhotos && pack.photos(i).firstOrNull()?.let { org.openwild.app.core.PsychoactiveLibrary.isWrongPhoto(sci, it.url) } == true
    }
    val bundledCover = rememberBundledCover(sci, assets, wrongCover || !pack.hasPhotos || e.photoCount == 0)
    val bundledCount = assets?.photos?.get(org.openwild.app.core.PsychoactiveLibrary.key(sci))?.size ?: 0
    Box(
        Modifier.fillMaxWidth().aspectRatio(0.78f).clip(MaterialTheme.shapes.large)
            .background(Psychedelic.copy(alpha = 0.16f)).clickable(onClick = onClick),
    ) {
        if (bundledCover != null) Image(bundledCover, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        else if (pack.hasPhotos) SpeciesCover(pack, i, Modifier.fillMaxSize())
        if (e.photoCount == 0 && bundledCover == null) {
            Icon(Icons.Filled.Eco, null, tint = Psychedelic, modifier = Modifier.align(Alignment.Center).size(40.dp))
        }
        Box(Modifier.fillMaxSize().background(Scrim))
        Column(Modifier.align(Alignment.BottomStart).padding(12.dp)) {
            Text(
                pack.displayName(i), color = Color.White, style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            if (pack.species.commonNames[i] != null) {
                Text(
                    pack.species.scientificNames[i], color = Color.White.copy(alpha = 0.78f), fontStyle = FontStyle.Italic,
                    style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Row(
            Modifier.align(Alignment.TopStart).padding(8.dp).clip(RoundedCornerShape(50))
                .background(Color.Black.copy(alpha = 0.5f)).padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(Icons.Filled.PhotoLibrary, null, tint = Color.White, modifier = Modifier.size(12.dp))
            Text(maxOf(e.photoCount, bundledCount).toString(), color = Color.White, style = MaterialTheme.typography.labelSmall)
        }
        Box(Modifier.align(Alignment.TopEnd).padding(8.dp)) {
            Pill(
                stringResource(if (e.fungus) R.string.kind_fungus else R.string.kind_plant),
                Color.White, Psychedelic.copy(alpha = 0.85f),
            )
        }
    }
}

private data class LookalikeCard(val name: String, val danger: String?, val target: Int?)

/** Study view for one species in the collection: swipeable gallery, ID, habitat, lookalikes, reviews. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PsychoactiveDetailScreen(index: Int, state: UiState, vm: AppViewModel) {
    val pack = vm.pack ?: return
    if (index !in pack.species.ids.indices) return
    val sp = pack.species
    val members = rememberCollection(pack)
    val order = remember(members) { members?.map { it.index } ?: emptyList() }
    val content = remember(index) { pack.content(index) }
    val lookalikes = remember(index) { pack.lookalikes(index) }
    val description = remember(index) { pack.description(index).first }
    val sections = remember(description) { StudyText.split(description) }
    val assets = rememberPsychoactiveAssets()
    val studyPhotos = rememberStudyPhotos(pack, index, sp.scientificNames[index], assets)
    val photos = remember(studyPhotos) { studyPhotos.map { it.item } }
    val article = assets?.articles?.get(org.openwild.app.core.PsychoactiveLibrary.key(sp.scientificNames[index]))
    val fungus = sp.isFungus[index]

    val cards = remember(index, lookalikes, sections.lookalikes, assets) {
        val out = mutableListOf<LookalikeCard>()
        fun add(name: String, danger: String?, target: Int?) {
            if (out.none { it.name.equals(name, ignoreCase = true) }) out += LookalikeCard(name, danger, target)
        }
        lookalikes.forEach { lk -> add(lk.name, lk.danger, lk.speciesId?.let { pack.indexOfSpeciesId(it) }) }
        StudyText.namesIn(sections.lookalikes).forEach { n ->
            val t = pack.indexOfScientificName(n)
            add(n, t?.let { pack.safety[it]?.let { f -> if (f.isDeadly) "deadly" else f.toxicity } }, t)
        }
        assets?.lookalikeRefs?.get(org.openwild.app.core.PsychoactiveLibrary.key(sp.scientificNames[index])).orEmpty().forEach { n ->
            val t = pack.indexOfScientificName(n)
            add(n, assets?.lookalikes?.get(org.openwild.app.core.PsychoactiveLibrary.key(n))?.danger, t)
        }
        out
    }

    var viewerAt by remember(index) { mutableStateOf<Int?>(null) }
    var refName by remember(index) { mutableStateOf<String?>(null) }
    val pager = rememberPagerState { photos.size.coerceAtLeast(1) }
    val scope = rememberCoroutineScope()

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        // Full-width swipeable gallery.
        Box(Modifier.fillMaxWidth().height(380.dp).background(Color.Black)) {
            if (photos.isEmpty()) {
                Box(Modifier.fillMaxSize().background(HeroGradient), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Eco, null, tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(64.dp))
                }
            } else {
                HorizontalPager(pager, Modifier.fillMaxSize()) { page ->
                    val item = photos[page]
                    Box(Modifier.fillMaxSize().clickable { viewerAt = page }) {
                        Image(
                            item.bitmap,
                            contentDescription = stringResource(R.string.photo_of, pack.displayName(index)),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                        val rp = item.regionPhoto
                        if (rp != null && rp.stage.isBorrowedStage()) RelatedBanner(rp, Modifier.align(Alignment.TopStart).padding(top = 8.dp))
                    }
                }
                Box(Modifier.fillMaxWidth().height(120.dp).align(Alignment.BottomCenter).background(Scrim))
                val rp = photos.getOrNull(pager.currentPage)?.regionPhoto
                if (rp != null && PhotoOrder.isLabeled(rp.stage) && !rp.stage.isBorrowedStage()) {
                    Text(
                        stageLabel(rp.stage, fungus), color = Color.White, style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.align(Alignment.BottomStart).padding(start = 16.dp, bottom = 16.dp)
                            .clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.55f))
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
                Text(
                    (pager.currentPage + 1).toString() + " / " + photos.size, color = Color.White, style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = 16.dp)
                        .clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.55f))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                )
                if (photos.size > 1) GalleryDots(photos.size, pager.currentPage, Modifier.align(Alignment.BottomCenter).padding(bottom = 22.dp))
                ZoomHintBadge(Modifier.align(Alignment.TopEnd).padding(12.dp))
            }
        }
        // Credit for the photo on screen, as its licence requires.
        photos.getOrNull(pager.currentPage)?.regionPhoto?.let { rp ->
            Text(
                stringResource(
                    R.string.photo_credit,
                    rp.observer?.takeIf { it.isNotBlank() } ?: stringResource(R.string.photo_credit_unknown),
                    rp.license.uppercase().replace('-', ' '),
                ),
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            )
        }
        // Thumbnail filmstrip: jump straight to any photo.
        if (photos.size > 1) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(photos.size) { k ->
                    val selected = k == pager.currentPage
                    Image(
                        photos[k].bitmap, contentDescription = stringResource(R.string.psycho_photo_n, k + 1),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(64.dp).clip(RoundedCornerShape(12.dp))
                            .then(if (selected) Modifier.background(Psychedelic).padding(3.dp).clip(RoundedCornerShape(10.dp)) else Modifier)
                            .clickable { scope.launch { pager.animateScrollToPage(k) } },
                    )
                }
            }
        }

        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(pack.displayName(index), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                if (sp.commonNames[index] != null) {
                    Text(sp.scientificNames[index], fontStyle = FontStyle.Italic, style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                val aka = remember(index) { pack.alsoCalled(index, localLanguages(pack.regionId)) }
                if (aka.isNotEmpty()) {
                    Text(
                        stringResource(R.string.also_called, aka.take(8).joinToString(" · ") { pair -> pair.second + " (" + languageName(pair.first) + ")" }),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 6.dp)) {
                    Pill(stringResource(if (fungus) R.string.kind_fungus else R.string.kind_plant), Psychedelic, PsychedelicBg)
                    Pill(stringResource(R.string.badge_psychoactive), Color.White, Psychedelic)
                    if (content != null && content.hasSafetyData) DangerBadge(pack.safety[index], fungus = fungus)
                }
            }

            SectionCard(stringResource(R.string.psycho_identification), Icons.Filled.Search, Psychedelic) {
                Text(
                    sections.identification ?: stringResource(R.string.psycho_no_identification),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            sections.habitat?.let { h ->
                SectionCard(stringResource(R.string.psycho_habitat), Icons.Filled.Forest, MaterialTheme.colorScheme.primary) {
                    Text(h, style = MaterialTheme.typography.bodyMedium)
                }
            }

            // Side-by-side lookalikes: swipe across, tap to open.
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Filled.Warning, null, tint = Danger, modifier = Modifier.size(20.dp))
                    Text(stringResource(R.string.lookalikes), style = MaterialTheme.typography.titleMedium, color = Danger, fontWeight = FontWeight.Bold)
                }
                if (cards.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(cards) { c ->
                            LookalikeTile(pack, c, order, assets, onReference = { refName = it }) { t ->
                                if (t in order) vm.go(Screen.PsychoactiveDetail(t)) else vm.go(Screen.Species(t, Tier.LOW))
                            }
                        }
                    }
                }
                sections.lookalikes?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                if (cards.isEmpty() && sections.lookalikes == null) {
                    Text(stringResource(R.string.psycho_no_lookalikes), style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            sections.notes.forEach { n ->
                SectionCard(stringResource(R.string.psycho_note), Icons.Filled.Info, MaterialTheme.colorScheme.onSurfaceVariant) {
                    Text(n, style = MaterialTheme.typography.bodyMedium)
                }
            }
            article?.let { ArticleSections(it) }

            if (article == null && !content?.sources.isNullOrEmpty()) {
                SectionCard(stringResource(R.string.about), Icons.Filled.Info, MaterialTheme.colorScheme.onSurfaceVariant) {
                    content?.sources?.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
                }
            }

            // Previous / next: flip through the whole collection.
            val at = PsychoactiveCollection.positionOf(order, index)
            if (at >= 0 && order.size > 1) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    val prev = PsychoactiveCollection.neighbour(order, index, -1)
                    val next = PsychoactiveCollection.neighbour(order, index, 1)
                    OutlinedButton(enabled = prev != null, onClick = { prev?.let { vm.replaceTop(Screen.PsychoactiveDetail(it)) } }) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, null)
                        Text(stringResource(R.string.psycho_previous))
                    }
                    Text(
                        stringResource(R.string.psycho_position, at + 1, order.size),
                        modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelLarge,
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedButton(enabled = next != null, onClick = { next?.let { vm.replaceTop(Screen.PsychoactiveDetail(it)) } }) {
                        Text(stringResource(R.string.psycho_next))
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
                    }
                }
            }

            TextButton(onClick = { vm.go(Screen.Species(index, Tier.LOW)) }) {
                Icon(Icons.Filled.Collections, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.psycho_full_page))
            }

            ReviewCard(pack.regionId, sp.scientificNames[index], vm)
            Footer()
        }
    }
    viewerAt?.let { start ->
        ZoomablePhotoDialog(referencePhotos = photos, initialReferenceIndex = start, onClose = { viewerAt = null })
    }
    refName?.let { n ->
        LookalikeReferenceDialog(n, assets, onClose = { refName = null })
    }
}

@Composable
private fun LookalikeTile(
    pack: RegionPack,
    c: LookalikeCard,
    order: List<Int>,
    assets: org.openwild.app.ui.PsychoactiveAssets.Data?,
    onReference: (String) -> Unit,
    onOpen: (Int) -> Unit,
) {
    val t = c.target
    val ref = assets?.lookalikePhotos?.get(org.openwild.app.core.PsychoactiveLibrary.key(c.name))?.firstOrNull()
    val refCover = rememberBundledFile(ref?.file)
    Column(
        Modifier.width(132.dp).clip(MaterialTheme.shapes.large).background(MaterialTheme.colorScheme.surfaceContainer)
            .let { m ->
                when {
                    t != null -> m.clickable { onOpen(t) }
                    ref != null -> m.clickable { onReference(c.name) }
                    else -> m
                }
            },
    ) {
        Box(Modifier.fillMaxWidth().height(110.dp).background(Danger.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
            if (t != null && pack.hasPhotos) SpeciesCover(pack, t, Modifier.fillMaxSize())
            else if (refCover != null) Image(refCover, contentDescription = c.name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            else Icon(Icons.Filled.Eco, null, tint = Danger.copy(alpha = 0.6f), modifier = Modifier.size(36.dp))
        }
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(c.name, fontStyle = FontStyle.Italic, style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            c.danger?.takeIf { it.isNotBlank() && it != "unknown" }?.let {
                Text(it.replace('_', ' ').uppercase(), style = MaterialTheme.typography.labelSmall,
                    color = if (it == "deadly" || it == "toxic" || it == "serious") Danger else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.Bold)
            }
            if (t == null) Text(
                stringResource(if (ref != null) R.string.psycho_reference_only else R.string.psycho_not_in_pack),
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            else if (t in order) Text(stringResource(R.string.psycho_in_collection), style = MaterialTheme.typography.labelSmall, color = Psychedelic)
        }
    }
}

@Composable
private fun GalleryDots(count: Int, current: Int, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        val window = 9
        val start = (current - window / 2).coerceIn(0, (count - window).coerceAtLeast(0))
        val end = (start + window).coerceAtMost(count)
        for (k in start until end) {
            Box(
                Modifier.size(if (k == current) 9.dp else 6.dp).clip(CircleShape)
                    .background(Color.White.copy(alpha = if (k == current) 1f else 0.5f)),
            )
        }
    }
}

@Composable
private fun rememberBundledFile(file: String?): androidx.compose.ui.graphics.ImageBitmap? {
    val context = androidx.compose.ui.platform.LocalContext.current
    val bmp by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, file) {
        value = if (file == null) null else withContext(Dispatchers.IO) { org.openwild.app.ui.PsychoactiveAssets.decode(context, file) }
    }
    return bmp
}

private fun sectionTitle(id: String): Int = when (id) {
    "overview" -> R.string.psycho_overview
    "identification" -> R.string.psycho_identification
    "history" -> R.string.psycho_history
    "stories" -> R.string.psycho_stories
    "chemistry" -> R.string.psycho_chemistry
    "reported_effects" -> R.string.psycho_reported
    else -> R.string.psycho_risks
}

private fun sectionIcon(id: String): androidx.compose.ui.graphics.vector.ImageVector = when (id) {
    "identification" -> Icons.Filled.Search
    "history" -> Icons.Filled.Collections
    "risks" -> Icons.Filled.Warning
    "overview" -> Icons.Filled.Eco
    else -> Icons.Filled.Info
}

/** Long-form reading: collapsible sections, the overview open first, then a list of source links. */
@Composable
private fun ArticleSections(article: org.openwild.app.core.PsychoactiveLibrary.Article) {
    val uri = androidx.compose.ui.platform.LocalUriHandler.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            stringResource(R.string.psycho_read), style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold, color = Psychedelic,
        )
        article.sections.forEach { (id, paras) ->
            var open by rememberSaveable(id) { mutableStateOf(id == "overview") }
            Column(
                Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large)
                    .background(MaterialTheme.colorScheme.surfaceContainer),
            ) {
                Row(
                    Modifier.fillMaxWidth().clickable { open = !open }.padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(sectionIcon(id), null, tint = if (id == "risks") Danger else Psychedelic, modifier = Modifier.size(20.dp))
                    Text(
                        stringResource(sectionTitle(id)), modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                    )
                    Icon(
                        if (open) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = stringResource(if (open) R.string.psycho_collapse else R.string.psycho_expand),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (open) {
                    Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        paras.forEach { p ->
                            Text(
                                p,
                                style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 25.sp),
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }
        }
        if (article.sources.isNotEmpty()) {
            var open by rememberSaveable("sources") { mutableStateOf(false) }
            Column(
                Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large)
                    .background(MaterialTheme.colorScheme.surfaceContainer),
            ) {
                Row(
                    Modifier.fillMaxWidth().clickable { open = !open }.padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, null, tint = Psychedelic, modifier = Modifier.size(20.dp))
                    Text(
                        stringResource(R.string.psycho_sources) + " · " + article.sources.size, modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                    )
                    Icon(
                        if (open) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (open) {
                    Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        article.sources.forEach { link ->
                            Text(
                                link.removePrefix("https://").removePrefix("http://"),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary,
                                textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline,
                                modifier = Modifier.fillMaxWidth().clickable { runCatching { uri.openUri(link) } }.padding(vertical = 6.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Reference-only lookalike: its bundled photos in a zoomable gallery, with a short note. */
@Composable
private fun LookalikeReferenceDialog(name: String, assets: org.openwild.app.ui.PsychoactiveAssets.Data?, onClose: () -> Unit) {
    val photos = rememberLookalikePhotos(name, assets)
    val ref = assets?.lookalikes?.get(org.openwild.app.core.PsychoactiveLibrary.key(name))
    var zoomAt by remember(name) { mutableStateOf<Int?>(null) }
    androidx.compose.ui.window.Dialog(onDismissRequest = onClose, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(name, style = MaterialTheme.typography.headlineSmall, fontStyle = FontStyle.Italic, fontWeight = FontWeight.Bold)
                    Text(stringResource(R.string.psycho_reference_only), style = MaterialTheme.typography.labelMedium, color = Danger)
                }
                TextButton(onClick = onClose) { Text(stringResource(R.string.psycho_close)) }
            }
            ref?.note?.let { Text(it, style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 25.sp)) }
            if (photos.isNotEmpty()) {
                Text(
                    stringResource(R.string.psycho_lookalike_photos, photos.size),
                    style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                photos.chunked(2).forEachIndexed { row, pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        pair.forEachIndexed { col, item ->
                            val k = row * 2 + col
                            Box(
                                Modifier.weight(1f).aspectRatio(1f).clip(RoundedCornerShape(14.dp))
                                    .clickable { zoomAt = k },
                            ) {
                                Image(item.bitmap, contentDescription = name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                item.regionPhoto?.let { rp ->
                                    if (org.openwild.app.pack.PhotoOrder.isLabeled(rp.stage)) {
                                        Text(
                                            stageLabel(rp.stage, true), color = Color.White, style = MaterialTheme.typography.labelSmall,
                                            modifier = Modifier.align(Alignment.BottomStart).padding(6.dp)
                                                .clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.55f))
                                                .padding(horizontal = 8.dp, vertical = 3.dp),
                                        )
                                    }
                                }
                            }
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
                photos.firstOrNull()?.regionPhoto?.let { }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    photos.mapNotNull { it.regionPhoto }.distinctBy { (it.observer ?: "") + it.license }.forEach { rp ->
                        Text(
                            stringResource(
                                R.string.photo_credit,
                                rp.observer?.takeIf { it.isNotBlank() } ?: stringResource(R.string.photo_credit_unknown),
                                rp.license.uppercase().replace('-', ' '),
                            ),
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            ref?.source?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            Footer()
        }
    }
    zoomAt?.let { start ->
        ZoomablePhotoDialog(referencePhotos = photos, initialReferenceIndex = start, onClose = { zoomAt = null })
    }
}
