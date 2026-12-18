package org.openwild.app.ui.screens

import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyRow
import org.openwild.app.ui.theme.Leaf
import org.openwild.app.ui.SpeciesThumb
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.openwild.app.R
import org.openwild.app.core.SurvivalGenres
import org.openwild.app.core.Tier
import org.openwild.app.pack.RegionPack
import org.openwild.app.ui.AppViewModel
import org.openwild.app.ui.DangerBadge
import org.openwild.app.ui.Screen
import org.openwild.app.ui.WarningBox
import org.openwild.app.ui.theme.Danger

/** "Know before you go": the region's deadliest species and its high-value survival plants. */
@Composable
fun SurvivalScreen(vm: AppViewModel) {
    val pack = vm.pack ?: return
    var lists by remember { mutableStateOf<Pair<List<Int>, List<Int>>?>(null) }
    LaunchedEffect(pack.regionId) { lists = withContext(Dispatchers.IO) { pack.survivalGuide() } }
    val (valuable, deadly) = lists ?: return

    // Genre picked from the chips; null = All. Kept across rotation. Works offline: uses come from the pack.
    var genre by rememberSaveable(pack.regionId) { mutableStateOf<String?>(null) }
    val uses: (Int) -> List<String> = { i -> pack.safety[i]?.survivalUses ?: emptyList() }
    val genres = remember(valuable) { SurvivalGenres.available(valuable.map(uses)) }
    val shown = remember(valuable, genre) { SurvivalGenres.filter(valuable, genre, uses) }

    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { WarningBox(stringResource(R.string.survival_rules), danger = false) }
        if (valuable.isEmpty() && deadly.isEmpty()) item { Text(stringResource(R.string.survival_empty)) }
        if (deadly.isNotEmpty()) {
            item { Header(stringResource(R.string.survival_deadly), danger = true) }
            items(deadly) { SpeciesRow(vm, pack, it) }
        }
        if (valuable.isNotEmpty()) {
            item { Header(stringResource(R.string.survival_valuable), danger = false) }
            if (genres.size > 1) {
                item { GenreChips(genres, genre) { genre = it } }
                item {
                    Text(
                        stringResource(R.string.survival_genre_count, shown.size, valuable.size),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (shown.isEmpty()) item { Text(stringResource(R.string.survival_genre_none)) }
            items(shown) { SpeciesRow(vm, pack, it, showGenres = true) }
        }
    }
}

/** Material 3 filter chips: All, then each genre present in this pack's survival plants. */
@Composable
private fun GenreChips(genres: List<String>, selected: String?, onSelect: (String?) -> Unit) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(vertical = 2.dp),
    ) {
        item {
            FilterChip(
                selected = selected == null,
                onClick = { onSelect(null) },
                label = { Text(stringResource(R.string.filter_all)) },
            )
        }
        items(genres) { g ->
            FilterChip(
                selected = selected == g,
                onClick = { onSelect(if (selected == g) null else g) },
                label = { Text(stringResource(genreLabel(g))) },
                leadingIcon = {
                    Icon(
                        ImageVector.vectorResource(genreIcon(g)),
                        contentDescription = null,
                        modifier = Modifier.size(FilterChipDefaults.IconSize),
                    )
                },
            )
        }
    }
}

internal fun genreLabel(g: String): Int = when (g) {
    SurvivalGenres.FOOD -> R.string.genre_food
    SurvivalGenres.WATER -> R.string.genre_water
    SurvivalGenres.FIRE -> R.string.genre_fire
    SurvivalGenres.SHELTER -> R.string.genre_shelter
    SurvivalGenres.CORDAGE -> R.string.genre_cordage
    SurvivalGenres.MEDICINAL -> R.string.genre_medicinal
    else -> R.string.genre_other
}

internal fun genreIcon(g: String): Int = when (g) {
    SurvivalGenres.FOOD -> R.drawable.ic_genre_food
    SurvivalGenres.WATER -> R.drawable.ic_genre_water
    SurvivalGenres.FIRE -> R.drawable.ic_genre_fire
    SurvivalGenres.SHELTER -> R.drawable.ic_genre_shelter
    SurvivalGenres.CORDAGE -> R.drawable.ic_genre_cordage
    SurvivalGenres.MEDICINAL -> R.drawable.ic_genre_medicinal
    else -> R.drawable.ic_genre_other
}

@Composable
private fun Header(text: String, danger: Boolean) {
    Row(
        Modifier.padding(top = 12.dp, bottom = 4.dp).semantics { heading() },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            ImageVector.vectorResource(if (danger) R.drawable.ic_deadly else R.drawable.ic_survival),
            contentDescription = null,
            tint = if (danger) Danger else MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(24.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = if (danger) Danger else MaterialTheme.colorScheme.primary,
        )
    }
}

@Composable
private fun SpeciesRow(vm: AppViewModel, pack: RegionPack, i: Int, showGenres: Boolean = false) {
    val sp = pack.species
    // Browsing (not a photo ID): opened as LOW tier so eating details stay hidden.
    Row(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable { vm.go(Screen.Species(i, Tier.LOW)) }
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SpeciesThumb(pack, i, if (pack.safety[i]?.isDeadly == true) Danger else Leaf)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(sp.commonNames[i] ?: sp.scientificNames[i], style = MaterialTheme.typography.titleSmall)
            if (sp.commonNames[i] != null) Text(sp.scientificNames[i], fontStyle = FontStyle.Italic, style = MaterialTheme.typography.bodySmall)
            if (showGenres) GenreIcons(SurvivalGenres.genresOf(pack.safety[i]?.survivalUses ?: emptyList()))
        }
        DangerBadge(pack.safety[i], fungus = sp.isFungus[i])
    }
}

/** Small genre icons under a survival plant's name, so "All" still shows what each plant is listed for. */
@Composable
private fun GenreIcons(genres: List<String>) {
    Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        genres.forEach { g ->
            Icon(
                ImageVector.vectorResource(genreIcon(g)),
                contentDescription = stringResource(genreLabel(g)),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}
