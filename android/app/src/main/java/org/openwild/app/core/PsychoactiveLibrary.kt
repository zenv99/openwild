package org.openwild.app.core

import org.json.JSONObject

/**
 * Extra offline material for the "Psychoactive plants & fungi" collection, bundled in the app:
 * more identification photos (assets/psychoactive/manifest.json plus WebP files) and long-form
 * reading (assets/psychoactive/articles.json). It lets the study view show the full galleries
 * before a region pack is rebuilt. Everything is keyed by scientific name and read from assets only.
 */
object PsychoactiveLibrary {
    data class BundledPhoto(
        val file: String,
        val observer: String,
        val license: String,
        val page: String,
        val image: String,
        val stage: String,
        val source: String,
    )

    data class Article(
        val sections: List<Pair<String, List<String>>>,
        val sources: List<String>,
    )

    data class LookalikeRef(val name: String, val danger: String, val note: String, val source: String)

    /** Section order and ids used by the study view. */
    val SECTION_IDS = listOf("overview", "identification", "history", "stories", "chemistry", "reported_effects", "risks")

    /** Species whose own sources support listing them as psychoactive although the pack carries only a genus-level flag. */
    val SPECIES_LEVEL_ADDITIONS = setOf("gymnopilus dilepis")

    /** Pack photos known to show a different species, dropped from the study gallery. */
    private val WRONG_PHOTOS = mapOf(
        "psilocybe subaeruginascens" to listOf("ovoideocystidiata"),
    )

    fun key(name: String): String = name.trim().lowercase().replace(Regex("\\s+"), " ")

    fun parsePhotos(json: String): Pair<Map<String, List<BundledPhoto>>, Map<String, List<BundledPhoto>>> {
        val root = JSONObject(json)
        fun group(name: String): Map<String, List<BundledPhoto>> {
            val g = root.optJSONObject(name) ?: return emptyMap()
            val out = LinkedHashMap<String, List<BundledPhoto>>()
            for (sp in g.keys()) {
                val arr = g.getJSONArray(sp)
                out[key(sp)] = (0 until arr.length()).map { i ->
                    val o = arr.getJSONObject(i)
                    BundledPhoto(
                        file = o.getString("file"),
                        observer = o.optString("observer"),
                        license = o.optString("license"),
                        page = o.optString("page"),
                        image = o.optString("image"),
                        stage = o.optString("stage", "unspecified"),
                        source = o.optString("source"),
                    )
                }
            }
            return out
        }
        return group("species") to group("lookalikes")
    }

    fun parseArticles(json: String): Triple<Map<String, Article>, Map<String, LookalikeRef>, Map<String, List<String>>> {
        val root = JSONObject(json)
        val articles = LinkedHashMap<String, Article>()
        root.optJSONObject("articles")?.let { a ->
            for (sp in a.keys()) {
                val o = a.getJSONObject(sp)
                val sections = SECTION_IDS.mapNotNull { id ->
                    val arr = o.optJSONArray(id) ?: return@mapNotNull null
                    val paras = (0 until arr.length()).map { arr.getString(it) }.filter { it.isNotBlank() }
                    if (paras.isEmpty()) null else id to paras
                }
                val src = o.optJSONArray("sources")
                val sources = if (src == null) emptyList() else (0 until src.length()).map { src.getString(it) }
                articles[key(sp)] = Article(sections, sources)
            }
        }
        val looks = LinkedHashMap<String, LookalikeRef>()
        root.optJSONObject("lookalikes")?.let { l ->
            for (sp in l.keys()) {
                val o = l.getJSONObject(sp)
                looks[key(sp)] = LookalikeRef(o.optString("name", sp), o.optString("danger"), o.optString("note"), o.optString("source"))
            }
        }
        val refs = LinkedHashMap<String, List<String>>()
        root.optJSONObject("lookalike_refs")?.let { r ->
            for (sp in r.keys()) {
                val arr = r.getJSONArray(sp)
                refs[key(sp)] = (0 until arr.length()).map { arr.getString(it) }
            }
        }
        return Triple(articles, looks, refs)
    }

    fun isWrongPhoto(species: String, url: String?): Boolean {
        val marks = WRONG_PHOTOS[key(species)] ?: return false
        val u = url?.lowercase() ?: return false
        return marks.any { it in u }
    }

    /** Normalised identity of a photo for de-duplication: the Commons file name or the source photo page. */
    fun photoKey(url: String?): String {
        val raw = (url ?: "").substringBefore('?').substringBefore('#')
        if (raw.isBlank()) return ""
        val u = raw.lowercase()
        if ("wikimedia.org" in u || "wikipedia.org" in u) {
            var name = raw.substringAfterLast('/')
            if ("/wiki/file:" in u) name = raw.substringAfterLast("/")
            name = name.replace(Regex("^[0-9]+px-"), "")
            name = runCatching { java.net.URLDecoder.decode(name, "UTF-8") }.getOrDefault(name)
            if (name.lowercase().startsWith("file:")) name = name.substring(5)
            return "commons:" + name.lowercase().replace(' ', '_')
        }
        val inat = Regex("/photos/([0-9]+)").find(u)
        if (inat != null && ("inaturalist" in u)) return "inat:" + inat.groupValues[1]
        return u
    }

    /**
     * Gallery order for the study view. Pack photos come first (minus known wrong photos and duplicates),
     * then bundled photos not already in the pack. For a species whose pack cover is a known wrong photo,
     * the bundled photos lead instead.
     */
    fun <T> merge(species: String, packPhotos: List<T>, bundled: List<T>, urlOf: (T) -> String?): List<T> {
        val keptPack = packPhotos.filter { !isWrongPhoto(species, urlOf(it)) }
        val seen = HashSet<String>()
        val out = ArrayList<T>()
        val bundledFirst = keptPack.size < packPhotos.size
        val order = if (bundledFirst) bundled + keptPack else keptPack + bundled
        for (p in order) {
            val k = photoKey(urlOf(p))
            if (k.isNotEmpty() && !seen.add(k)) continue
            out += p
        }
        return out
    }

    fun isSpeciesLevelAddition(name: String): Boolean = key(name) in SPECIES_LEVEL_ADDITIONS
}
