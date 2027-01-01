package org.openwild.app.pack

import android.database.sqlite.SQLiteDatabase
import org.openwild.app.core.ConfidenceParams
import org.openwild.app.core.Lookalike
import org.openwild.app.core.Projection
import org.openwild.app.core.PrototypeIndex
import org.openwild.app.core.SpeciesContent
import org.openwild.app.core.SpeciesTable
import org.openwild.app.data.ContentParser
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.File

/** A read-only region pack (docs/REGION_PACK_FORMAT.md) loaded into memory for matching. */
class RegionPack(file: File) : Closeable {

    private val db: SQLiteDatabase = SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY)
    private val dbLock = Any()

    val meta: Map<String, String> = buildMap {
        db.rawQuery("SELECT key, value FROM meta", null).use { c -> while (c.moveToNext()) put(c.getString(0), c.getString(1)) }
    }
    val regionId: String = meta["region_id"] ?: file.nameWithoutExtension
    val regionName: String = meta["region_name"] ?: regionId
    val version: Int = meta["pack_version"]?.toIntOrNull() ?: 0
    val modelId: String = meta["model_id"] ?: ""
    val dim: Int = meta["embedding_dim"]?.toIntOrNull() ?: 0
    val params: ConfidenceParams = ConfidenceParams.calibrated(ConfidenceParams.fromMeta(meta), meta["model_id"])

    /** Optional PCA projection (packs built with tens of thousands of species). */
    val projection: Projection? = runCatching {
        db.rawQuery("SELECT rows, cols, matrix, mean FROM projection WHERE id = 1", null).use { c ->
            if (!c.moveToFirst()) null else {
                val rows = c.getInt(0)
                val cols = c.getInt(1)
                Projection(rows, cols, floats(c.getBlob(2)), floats(c.getBlob(3)))
            }
        }
    }.getOrNull()

    val species: SpeciesTable
    private lateinit var akaJson: Array<String?>
    private lateinit var akaSearch: Array<String>
    private val idToIndex: Map<Long, Int>
    val index: PrototypeIndex

    init {
        val ids = ArrayList<Long>()
        val sci = ArrayList<String>()
        val common = ArrayList<String?>()
        val fungus = ArrayList<Boolean>()
        val counts = ArrayList<Int>()
        val monthRows = ArrayList<ByteArray?>()
        val akaRows = ArrayList<String?>()
        db.rawQuery("SELECT id, scientific_name, common_name, kingdom, obs_count, months, common_names FROM species ORDER BY id", null).use { c ->
            while (c.moveToNext()) {
                ids += c.getLong(0)
                sci += c.getString(1)
                common += if (c.isNull(2)) null else c.getString(2)
                fungus += c.getString(3) == "Fungi"
                counts += c.getInt(4)
                monthRows += if (c.isNull(5)) null else c.getBlob(5)
                akaRows += if (c.isNull(6)) null else c.getString(6)
            }
        }
        akaJson = akaRows.toTypedArray()
        // Lowercase text of every other name, for search ("biduri", "jaba", "crown flower" all find Calotropis).
        akaSearch = Array(akaRows.size) { i ->
            akaRows[i]?.let { j -> runCatching { org.json.JSONObject(j).let { o -> o.keys().asSequence().joinToString(" | ") { o.optString(it) } } }.getOrNull() }
                ?.lowercase() ?: ""
        }
        val n = ids.size
        val months = Array(12) { m -> IntArray(n) { i -> monthRows[i]?.getOrNull(m)?.toInt()?.and(0xFF) ?: 128 } }
        species = SpeciesTable(ids.toLongArray(), sci.toTypedArray(), common.toTypedArray(), fungus.toBooleanArray(), counts.toIntArray(), months)
        idToIndex = ids.withIndex().associate { (i, id) -> id to i }

        val vecs = ByteArrayOutputStream()
        val scales = ArrayList<Float>()
        val owner = ArrayList<Int>()
        val isText = ArrayList<Boolean>()
        db.rawQuery("SELECT species_id, vec, scale, kind FROM prototype ORDER BY id", null).use { c ->
            while (c.moveToNext()) {
                val sp = idToIndex[c.getLong(0)] ?: continue
                val blob = c.getBlob(1)
                if (blob.size != dim) continue
                vecs.write(blob)
                scales += c.getFloat(2)
                owner += sp
                isText += c.getString(3) == "text"
            }
        }
        index = PrototypeIndex(dim, vecs.toByteArray(), scales.toFloatArray(), owner.toIntArray(), isText.toBooleanArray(), n)
    }

    /**
     * Prototypes from a "Better recognition" boost file (BioCLIP 2 fingerprints of this pack's reference photos),
     * or null if the file doesn't belong to this exact pack version.
     */
    /** The boost file's name-match offset (BioCLIP 2 text prototypes onto the photo-match scale). */
    var boostTextOffset: Double = 0.0
        private set

    fun boostIndex(file: java.io.File): PrototypeIndex? = runCatching {
        android.database.sqlite.SQLiteDatabase.openDatabase(file.path, null, android.database.sqlite.SQLiteDatabase.OPEN_READONLY).use { b ->
            val bm = HashMap<String, String>()
            b.rawQuery("SELECT key, value FROM meta", null).use { c -> while (c.moveToNext()) bm[c.getString(0)] = c.getString(1) }
            if (bm["region_id"] != regionId || !boostFits(bm["pack_version"]?.toIntOrNull() ?: -1)) return@use null
            val bdim = bm["embedding_dim"]?.toIntOrNull() ?: return@use null
            val vecs = ByteArrayOutputStream()
            val scales = ArrayList<Float>()
            val owner = ArrayList<Int>()
            val text = ArrayList<Boolean>()
            b.rawQuery("SELECT species_id, vec, scale, kind FROM prototype ORDER BY id", null).use { c ->
                while (c.moveToNext()) {
                    val sp = idToIndex[c.getLong(0)] ?: continue
                    val blob = c.getBlob(1)
                    if (blob.size != bdim) continue
                    vecs.write(blob)
                    scales += c.getFloat(2)
                    owner += sp
                    text += c.getString(3) == "text"
                }
            }
            boostTextOffset = bm["text_offset"]?.toDoubleOrNull() ?: 0.0
            if (scales.isEmpty()) null
            else PrototypeIndex(bdim, vecs.toByteArray(), scales.toFloatArray(), owner.toIntArray(), text.toBooleanArray(), species.ids.size)
        }
    }.getOrNull()

    /** The built-in copy is cut from the full pack (same species, version one lower), so its boost fits too. */
    val isLight: Boolean = meta["light"] == "1"

    /** Plants with at least one real photo of their own (not a relative or museum specimen). */
    val photoSpeciesCount: Int by lazy {
        synchronized(dbLock) {
            db.rawQuery("SELECT COUNT(DISTINCT species_id) FROM photo WHERE stage NOT IN ('related','specimen','exact_specimen','example')", null)
                .use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }
        }
    }
    fun boostFits(boostVersion: Int): Boolean = boostVersion == version || (isLight && boostVersion == version + 1)

    /** Other names for this plant: (language code, name), local languages first, the shown name left out. */
    fun alsoCalled(i: Int, localFirst: List<String>): List<Pair<String, String>> {
        val j = akaJson.getOrNull(i) ?: return emptyList()
        val o = runCatching { org.json.JSONObject(j) }.getOrNull() ?: return emptyList()
        val shown = species.commonNames[i]?.lowercase()
        val seen = HashSet<String>()
        val out = ArrayList<Pair<String, String>>()
        val langs = o.keys().asSequence().toList().sortedBy { l -> localFirst.indexOf(l).let { if (it < 0) 99 else it } }
        for (lang in langs) {
            for (n in o.optString(lang).split(';', ',').map { it.trim() }.filter { it.isNotEmpty() }) {
                val k = n.lowercase()
                if (k == shown || k == species.scientificNames[i].lowercase() || !seen.add(k)) continue
                out += lang to n
            }
        }
        return out
    }

    private val contentCache = HashMap<Int, SpeciesContent?>()

    fun content(i: Int): SpeciesContent? = synchronized(dbLock) {
        contentCache.getOrPut(i) {
            db.rawQuery("SELECT json FROM content WHERE species_id = ?", arrayOf(species.ids[i].toString())).use { c ->
                if (c.moveToFirst()) ContentParser.parse(c.getString(0)) else null
            }
        }
    }

    fun lookalikes(i: Int): List<Lookalike> = synchronized(dbLock) {
        db.rawQuery(
            "SELECT lookalike_name, danger, lookalike_species_id FROM lookalike WHERE species_id = ?",
            arrayOf(species.ids[i].toString()),
        ).use { c ->
            buildList { while (c.moveToNext()) add(Lookalike(c.getString(0), c.getString(1), if (c.isNull(2)) null else c.getLong(2))) }
        }.sortedBy { dangerRank(it.danger) }
    }

    fun indexOfSpeciesId(id: Long): Int? = idToIndex[id]

    private val nameToIndex: Map<String, Int> by lazy {
        species.scientificNames.withIndex().associate { (i, n) -> n.lowercase() to i }
    }

    /** Species index by scientific name (case-insensitive), or null if this pack doesn't have it. */
    fun indexOfScientificName(name: String): Int? = nameToIndex[name.trim().lowercase()]

    /** (description, wikipedia url) */
    fun description(i: Int): Pair<String?, String?> = synchronized(dbLock) {
        db.rawQuery("SELECT description, wiki_url FROM species WHERE id = ?", arrayOf(species.ids[i].toString())).use { c ->
            if (c.moveToFirst()) (if (c.isNull(0)) null else c.getString(0)) to (if (c.isNull(1)) null else c.getString(1)) else null to null
        }
    }

    data class Credit(val species: String, val observer: String?, val license: String, val url: String)

    fun credits(limit: Int = 500, offset: Int = 0): List<Credit> = synchronized(dbLock) {
        db.rawQuery(
            "SELECT s.scientific_name, a.observer, a.license, a.url FROM attribution a JOIN species s ON s.id = a.species_id " +
                "ORDER BY s.scientific_name LIMIT ? OFFSET ?",
            arrayOf(limit.toString(), offset.toString()),
        ).use { c -> buildList { while (c.moveToNext()) add(Credit(c.getString(0), c.getString(1), c.getString(2), c.getString(3))) } }
    }

    fun creditCount(): Int = synchronized(dbLock) {
        db.rawQuery("SELECT count(*) FROM attribution", null).use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }
    }

    /** Compact per-species safety flags, parsed once on first use (for lists, filters and badges). */
    data class SafetyFlags(
        val toxicity: String,
        val edibility: String,
        val psychoactive: Boolean,
        val survival: String,
        /** survival.uses from the pack content: food | water | fire | shelter | cordage | medicinal. */
        val survivalUses: List<String> = emptyList(),
    ) {
        val isDeadly get() = toxicity == "deadly" || edibility == "deadly"
        val isDangerous get() = isDeadly || toxicity == "serious"
    }

    val safety: Array<SafetyFlags?> by lazy {
        synchronized(dbLock) {
            val out = arrayOfNulls<SafetyFlags>(species.size)
            db.rawQuery("SELECT species_id, json FROM content", null).use { c ->
                while (c.moveToNext()) {
                    val i = idToIndex[c.getLong(0)] ?: continue
                    val content = ContentParser.parse(c.getString(1)) ?: continue
                    contentCache.getOrPut(i) { content }
                    if (content.hasSafetyData) {
                        out[i] = SafetyFlags(
                            content.toxicity, content.edibility, content.psychoactive, content.survivalPriority,
                            content.survivalUses,
                        )
                    }
                }
            }
            out
        }
    }

    /** Home-screen rows, filled once off the main thread (see buildHomeGuide). */
    @Volatile var homeGuide: Pair<List<Int>, List<Int>>? = null
    @Volatile var homeWanted: List<Int>? = null

    /** Food and deadly rows for home: photo-first, 15 each. */
    fun buildHomeGuide(): Pair<List<Int>, List<Int>> {
        val (food, deadly) = survivalGuide()
        val photoFirst = compareByDescending<Int> { it in withPhoto }
        return (food.sortedWith(photoFirst).take(15) to deadly.sortedWith(photoFirst).take(15)).also { homeGuide = it }
    }

    /** Survival guide: (high-value species, deadly species) for this region, each sorted by how common they are. */
    fun survivalGuide(): Pair<List<Int>, List<Int>> {
        val flags = safety
        val byCount = compareByDescending<Int> { species.obsCounts[it] }
        val deadly = species.ids.indices.filter { flags[it]?.isDeadly == true }.sortedWith(byCount)
        val valuable = species.ids.indices.filter { flags[it]?.survival == "high_value" && flags[it]?.isDeadly != true }.sortedWith(byCount)
        return valuable to deadly
    }

    enum class ExploreFilter { ALL, PLANTS, FUNGI, DEADLY, SURVIVAL, PSYCHOACTIVE, PHOTOS_WANTED }

    /** Offline search over scientific and common names, most-observed first. */
    fun search(query: String, filter: ExploreFilter, limit: Int = 300): List<Int> {
        val q = query.trim().lowercase()
        val flags = if (filter in setOf(ExploreFilter.DEADLY, ExploreFilter.SURVIVAL, ExploreFilter.PSYCHOACTIVE)) safety else null
        return species.ids.indices.asSequence()
            .filter { i ->
                when (filter) {
                    ExploreFilter.ALL -> true
                    ExploreFilter.PLANTS -> !species.isFungus[i]
                    ExploreFilter.FUNGI -> species.isFungus[i]
                    ExploreFilter.DEADLY -> flags!![i]?.isDeadly == true
                    ExploreFilter.SURVIVAL -> flags!![i]?.survival == "high_value"
                    ExploreFilter.PSYCHOACTIVE -> flags!![i]?.psychoactive == true
                    ExploreFilter.PHOTOS_WANTED -> photosWanted(i)
                }
            }
            .filter { i ->
                q.isEmpty() || species.scientificNames[i].lowercase().contains(q) ||
                    (species.commonNames[i]?.lowercase()?.contains(q) == true) ||
                    akaSearch.getOrNull(i)?.contains(q) == true
            }
            .sortedByDescending { species.obsCounts[it] }
            .take(limit)
            .toList()
    }

    /** True when the pack carries display photos (packs built before v0.4 don't). */
    val hasPhotos: Boolean = runCatching {
        db.rawQuery("SELECT 1 FROM photo LIMIT 1", null).use { it.moveToFirst() }
    }.getOrDefault(false)

    /** Small square WebP thumbnail for lists, or null. */
    fun thumbnail(i: Int): ByteArray? = synchronized(dbLock) { thumbnailLocked(i) }

    private fun thumbnailLocked(i: Int): ByteArray? {
        val id = leadPhotoIdLocked(i) ?: return null
        return db.rawQuery("SELECT thumb FROM photo WHERE id = ?", arrayOf(id.toString())).use { c ->
            if (c.moveToFirst()) c.getBlob(0) else null
        }
    }

    /** Stage and credit of the cover photo, for the "Example:" caption on a genus or family warning. */
    fun coverHint(i: Int): CoverHint? = synchronized(dbLock) {
        if (!hasPhotos || i !in species.ids.indices || !hasStageColumn) return null
        val id = leadPhotoIdLocked(i) ?: return@synchronized null
        db.rawQuery("SELECT stage, observer FROM photo WHERE id = ?", arrayOf(id.toString())).use { c ->
            if (!c.moveToFirst()) null else CoverHint(c.getString(0) ?: "unspecified", if (c.isNull(1)) null else c.getString(1))
        }
    }

    data class CoverHint(val stage: String, val observer: String?)

    /** Cover photo (larger image) for grid tiles, or null. */
    fun coverImage(i: Int): ByteArray? = synchronized(dbLock) { coverLocked(i) }

    private fun coverLocked(i: Int): ByteArray? {
        val id = leadPhotoIdLocked(i) ?: return null
        return db.rawQuery("SELECT image FROM photo WHERE id = ?", arrayOf(id.toString())).use { c ->
            if (c.moveToFirst()) c.getBlob(0) else null
        }
    }

    /** Cover photo id: flower or close-up if one exists, otherwise the current rank-0 photo. */
    private fun leadPhotoIdLocked(i: Int): Long? {
        if (!hasPhotos || i !in species.ids.indices) return null
        val sql = if (hasStageColumn) {
            "SELECT id, stage, rank FROM photo WHERE species_id = ?$NOT_SHEET ORDER BY rank, id"
        } else {
            "SELECT id, 'unspecified', rank FROM photo WHERE species_id = ? ORDER BY rank, id"
        }
        data class Row(val id: Long, val stage: String)
        val rows = db.rawQuery(sql, arrayOf(species.ids[i].toString())).use { c ->
            buildList {
                while (c.moveToNext()) {
                    add(Row(c.getLong(0), if (c.isNull(1)) "unspecified" else c.getString(1)))
                }
            }
        }
        if (rows.isEmpty()) return null
        return PhotoOrder.sort(rows, species.isFungus[i]) { it.stage }.first().id
    }

    /** Indices of species that have a photo (for photo-first browsing). */
    val withPhoto: Set<Int> by lazy {
        synchronized(dbLock) {
            if (!hasPhotos) emptySet() else db.rawQuery("SELECT DISTINCT species_id FROM photo WHERE 1=1$NOT_SHEET", null).use { c ->
                buildSet { while (c.moveToNext()) idToIndex[c.getLong(0)]?.let { add(it) } }
            }
        }
    }

    /** A reference photo with the credit its licence requires. Stage is unspecified when the pack has no stage column. */
    class Photo(
        val bytes: ByteArray,
        val observer: String?,
        val license: String,
        val url: String,
        val stage: String = "unspecified",
    )

    private val hasStageColumn: Boolean by lazy {
        synchronized(dbLock) {
            if (!hasPhotos) return@synchronized false
            db.rawQuery("PRAGMA table_info(photo)", null).use { c ->
                while (c.moveToNext()) if (c.getString(1) == "stage") return@synchronized true
            }
            false
        }
    }

    /** Photo count per species and growth stage, read once (one small GROUP BY over the photo table). */
    private val stageCounts: Map<Int, Map<String, Int>> by lazy {
        synchronized(dbLock) {
            if (!hasPhotos) return@synchronized emptyMap()
            val sql = if (hasStageColumn) "SELECT species_id, stage, COUNT(*) FROM photo WHERE stage NOT IN ('specimen', 'related', 'exact_specimen', 'example') GROUP BY species_id, stage"
            else "SELECT species_id, 'unspecified', COUNT(*) FROM photo GROUP BY species_id"
            val out = HashMap<Int, HashMap<String, Int>>()
            db.rawQuery(sql, null).use { c ->
                while (c.moveToNext()) {
                    val i = idToIndex[c.getLong(0)] ?: continue
                    out.getOrPut(i) { HashMap() }[c.getString(1) ?: "unspecified"] = c.getInt(2)
                }
            }
            out
        }
    }

    fun photoCount(i: Int): Int = stageCounts[i]?.values?.sum() ?: 0

    /** Species in the "Psychoactive plants & fungi" collection, read from this pack's content flags. */
    fun psychoactiveCollection(): List<org.openwild.app.core.PsychoactiveCollection.Entry> {
        val flags = safety
        val entries = species.ids.indices.map { i ->
            val c = content(i)
            org.openwild.app.core.PsychoactiveCollection.Entry(
                index = i,
                psychoactive = flags[i]?.psychoactive == true || c?.psychoactive == true,
                edibility = c?.edibility ?: flags[i]?.edibility ?: "unknown",
                level = c?.level ?: "species",
                fungus = species.isFungus[i],
                photoCount = photoCount(i),
                obsCount = species.obsCounts[i],
                scientificName = species.scientificNames[i],
            )
        }
        return org.openwild.app.core.PsychoactiveCollection.members(entries)
    }


    /** Fewer than 3 photos in total: shown with a "Photos wanted" badge. */
    fun photosWanted(i: Int): Boolean = photoCount(i) < WANTED_MIN

    /** Growth stages that still need photos (fewer than 3), close-ups first. */
    fun photoGaps(i: Int): List<String> {
        val have = stageCounts[i].orEmpty()
        val wanted = if (i in species.ids.indices && species.isFungus[i]) PhotoOrder.WANTED_FUNGUS else PhotoOrder.WANTED_PLANT
        return wanted.filter { (have[it] ?: 0) < WANTED_MIN }
    }

    /** Species ranked for the "help wanted" list: most-seen plants with the fewest photos first. */
    fun mostWanted(limit: Int = 50): List<Int> = species.ids.indices
        .filter { photosWanted(it) }
        .sortedByDescending { species.obsCounts[it] }
        .take(limit)

    fun photos(i: Int): List<Photo> = synchronized(dbLock) {
        if (!hasPhotos || i !in species.ids.indices) return emptyList()
        val sql = if (hasStageColumn) {
            "SELECT image, observer, license, url, stage FROM photo WHERE species_id = ?$NOT_SHEET ORDER BY rank"
        } else {
            "SELECT image, observer, license, url FROM photo WHERE species_id = ? ORDER BY rank"
        }
        val raw = db.rawQuery(sql, arrayOf(species.ids[i].toString())).use { c ->
            buildList {
                while (c.moveToNext()) {
                    val stage = if (hasStageColumn && !c.isNull(4)) c.getString(4) else "unspecified"
                    add(Photo(c.getBlob(0), if (c.isNull(1)) null else c.getString(1), c.getString(2), c.getString(3), stage))
                }
            }
        }
        PhotoOrder.sort(raw, species.isFungus[i]) { it.stage }
    }

    override fun close() = db.close()

    /** Herbarium sheets (scanned specimens on white paper) are never shown. Older packs still contain some. */
    private val NOT_SHEET: String get() = if (hasStageColumn) " AND stage != 'specimen'" else ""

    companion object {
        const val WANTED_MIN = 3
        val WANTED_STAGES = PhotoOrder.WANTED_PLANT

        private fun floats(blob: ByteArray): FloatArray {
            val buf = java.nio.ByteBuffer.wrap(blob).order(java.nio.ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
            return FloatArray(buf.remaining()).also { buf.get(it) }
        }

        fun dangerRank(d: String) = when (d) { "deadly" -> 0; "toxic" -> 1; "psychoactive" -> 2; "harmless" -> 3; else -> 4 }

        fun prototypeCount(file: File): Int = try {
            SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
                db.rawQuery("SELECT count(*) FROM prototype", null).use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }
            }
        } catch (e: Exception) {
            0
        }

        fun speciesCount(file: File): Int = try {
            SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
                db.rawQuery("SELECT count(*) FROM species", null).use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }
            }
        } catch (e: Exception) {
            0
        }

        /** Read just the meta table (for listing installed packs without loading them). */
        fun readMeta(file: File): Map<String, String>? = try {
            SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
                buildMap { db.rawQuery("SELECT key, value FROM meta", null).use { c -> while (c.moveToNext()) put(c.getString(0), c.getString(1)) } }
            }
        } catch (e: Exception) {
            null
        }
    }
}
