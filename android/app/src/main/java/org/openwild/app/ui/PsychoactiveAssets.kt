package org.openwild.app.ui

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.openwild.app.core.PsychoactiveLibrary
import org.openwild.app.pack.RegionPack

/** Loads the bundled psychoactive-collection photos and articles from app assets, once per process. */
object PsychoactiveAssets {
    class Data(
        val photos: Map<String, List<PsychoactiveLibrary.BundledPhoto>>,
        val lookalikePhotos: Map<String, List<PsychoactiveLibrary.BundledPhoto>>,
        val articles: Map<String, PsychoactiveLibrary.Article>,
        val lookalikes: Map<String, PsychoactiveLibrary.LookalikeRef>,
        val lookalikeRefs: Map<String, List<String>>,
    )

    @Volatile private var cached: Data? = null

    fun load(context: Context): Data {
        cached?.let { return it }
        val app = context.applicationContext
        fun text(path: String): String = runCatching {
            app.assets.open(path).bufferedReader().use { it.readText() }
        }.getOrDefault("{}")
        val (photos, looks) = runCatching { PsychoactiveLibrary.parsePhotos(text("psychoactive/manifest.json")) }
            .getOrDefault(emptyMap<String, List<PsychoactiveLibrary.BundledPhoto>>() to emptyMap())
        val (articles, lookRefs, refs) = runCatching { PsychoactiveLibrary.parseArticles(text("psychoactive/articles.json")) }
            .getOrDefault(Triple(emptyMap(), emptyMap(), emptyMap()))
        return Data(photos, looks, articles, lookRefs, refs).also { cached = it }
    }

    fun decode(context: Context, file: String): ImageBitmap? = runCatching {
        context.applicationContext.assets.open(file).use { BitmapFactory.decodeStream(it) }?.asImageBitmap()
    }.getOrNull()
}

@Composable
fun rememberPsychoactiveAssets(): PsychoactiveAssets.Data? {
    val context = LocalContext.current
    val data by produceState<PsychoactiveAssets.Data?>(null) {
        value = withContext(Dispatchers.IO) { PsychoactiveAssets.load(context) }
    }
    return data
}

/** One photo in the study gallery: from the region pack or from the bundled collection assets. */
class StudyPhoto(val item: ZoomablePhotoItem, val bundled: Boolean)

/**
 * Study gallery photos: the pack's photos for [index] plus the bundled collection photos for the same
 * species, de-duplicated, with known wrong pack photos removed.
 */
@Composable
fun rememberStudyPhotos(pack: RegionPack, index: Int, name: String, assets: PsychoactiveAssets.Data?): List<StudyPhoto> {
    val context = LocalContext.current
    val scientific = pack.species.scientificNames[index]
    val photos by produceState<List<StudyPhoto>>(emptyList(), pack, index, assets) {
        value = withContext(Dispatchers.IO) {
            val fromPack = if (pack.hasPhotos) pack.photos(index).mapNotNull { p ->
                decodeBytes(p.bytes)?.let { StudyPhoto(ZoomablePhotoItem(bitmap = it, title = name, regionPhoto = p), bundled = false) }
            } else emptyList()
            val extra = assets?.photos?.get(PsychoactiveLibrary.key(scientific)).orEmpty().mapNotNull { b ->
                PsychoactiveAssets.decode(context, b.file)?.let { bmp ->
                    val rp = RegionPack.Photo(ByteArray(0), b.observer.ifBlank { null }, b.license, b.page.ifBlank { b.image }, b.stage)
                    StudyPhoto(ZoomablePhotoItem(bitmap = bmp, title = name, regionPhoto = rp), bundled = true)
                }
            }
            PsychoactiveLibrary.merge(scientific, fromPack, extra) { it.item.regionPhoto?.url }
        }
    }
    return photos
}

/** Bundled reference photos of a lookalike species, decoded on demand. */
@Composable
fun rememberLookalikePhotos(species: String, assets: PsychoactiveAssets.Data?): List<ZoomablePhotoItem> {
    val context = LocalContext.current
    val photos by produceState<List<ZoomablePhotoItem>>(emptyList(), species, assets) {
        value = withContext(Dispatchers.IO) {
            assets?.lookalikePhotos?.get(PsychoactiveLibrary.key(species)).orEmpty().mapNotNull { b ->
                PsychoactiveAssets.decode(context, b.file)?.let { bmp ->
                    ZoomablePhotoItem(
                        bitmap = bmp, title = species,
                        regionPhoto = RegionPack.Photo(ByteArray(0), b.observer.ifBlank { null }, b.license, b.page.ifBlank { b.image }, b.stage),
                    )
                }
            }
        }
    }
    return photos
}

/** First bundled photo of a species, for collection tiles whose pack cover is missing or wrong. */
@Composable
fun rememberBundledCover(scientific: String, assets: PsychoactiveAssets.Data?, enabled: Boolean): ImageBitmap? {
    val context = LocalContext.current
    val bmp by produceState<ImageBitmap?>(null, scientific, assets, enabled) {
        value = if (!enabled || assets == null) null else withContext(Dispatchers.IO) {
            assets.photos[PsychoactiveLibrary.key(scientific)]?.firstOrNull()?.let { PsychoactiveAssets.decode(context, it.file) }
        }
    }
    return bmp
}

private fun decodeBytes(bytes: ByteArray?): ImageBitmap? =
    if (bytes == null || bytes.isEmpty()) null else runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }.getOrNull()
