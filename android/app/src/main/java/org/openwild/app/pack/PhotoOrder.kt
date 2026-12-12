package org.openwild.app.pack

/**
 * Close-to-far gallery order for species photos. Tags are stored on the photo
 * in the pack; nothing here looks up a network source at run time.
 *
 * Plants: flower/bud, fruit/seed, leaf (top, then underside), stem/bark,
 * whole plant, habitat. Fungi: gills/pores and cap close-up, stem, whole
 * mushroom, habitat. Untagged photos last. If a flower or close-up exists it
 * leads; otherwise the current cover (rank 0) stays first.
 */
object PhotoOrder {
    val HERO = setOf("flower", "closeup", "gills", "cap")
    val BORROWED = setOf("related", "example", "exact_specimen", "specimen")

    val PLANT_STRIP = listOf("flower", "fruit", "leaves", "bark", "field")
    val FUNGUS_STRIP = listOf("gills", "cap", "stem", "field")
    val WANTED_PLANT = listOf("flower", "fruit", "leaves", "bark", "field")
    val WANTED_FUNGUS = listOf("gills", "cap", "stem", "field")

    private val PLANT_RANK = mapOf(
        "flower" to 0,
        "fruit" to 1,
        "leaves" to 2, "leaf" to 2, "leaf_top" to 2,
        "leaf_underside" to 3,
        "stem" to 4, "bark" to 4,
        "closeup" to 5,
        "seedling" to 6,
        "field" to 7, "whole" to 7, "habit" to 7,
        "habitat" to 8,
        "unspecified" to 90,
        "pot" to 91,
        "related" to 100, "example" to 101, "exact_specimen" to 102, "specimen" to 103,
    )
    private val FUNGUS_RANK = mapOf(
        "gills" to 0,
        "cap" to 1, "closeup" to 1,
        "stem" to 2, "bark" to 2,
        "flower" to 3, "fruit" to 3, "leaves" to 3, "leaf" to 3, "leaf_top" to 3, "leaf_underside" to 3,
        "seedling" to 4,
        "field" to 5, "whole" to 5, "habit" to 5,
        "habitat" to 6,
        "unspecified" to 90,
        "pot" to 91,
        "related" to 100, "example" to 101, "exact_specimen" to 102, "specimen" to 103,
    )

    fun rank(stage: String, fungus: Boolean): Int =
        (if (fungus) FUNGUS_RANK else PLANT_RANK)[stage] ?: 90

    fun isHero(stage: String) = stage in HERO
    fun isBorrowed(stage: String) = stage in BORROWED
    fun isGarden(stage: String) = stage == "pot"
    fun isLabeled(stage: String) = stage.isNotBlank() && stage != "unspecified" && stage != "specimen"

    fun <T> sort(items: List<T>, fungus: Boolean, stageOf: (T) -> String): List<T> {
        if (items.size <= 1) return items
        val hasHero = items.any { p ->
            val s = stageOf(p)
            isHero(s) && !isBorrowed(s) && !isGarden(s)
        }
        return items.mapIndexed { i, item -> Triple(i, item, stageOf(item)) }
            .sortedWith(
                compareBy<Triple<Int, T, String>> { group(it, hasHero) }
                    .thenBy { if (group(it, hasHero) < 0) 0 else rank(it.third, fungus) }
                    .thenBy { it.first },
            )
            .map { it.second }
    }

    private fun <T> group(item: Triple<Int, T, String>, hasHero: Boolean): Int {
        val stage = item.third
        if (isBorrowed(stage)) return 2
        if (isGarden(stage)) return 1
        if (!hasHero && item.first == 0) return -1
        return 0
    }

    fun stripStages(present: Collection<String>, fungus: Boolean): List<String> {
        val base = if (fungus) FUNGUS_STRIP else PLANT_STRIP
        val extra = present
            .filter { it !in base && isLabeled(it) && it !in BORROWED && !isGarden(it) }
            .distinct()
            .sortedBy { rank(it, fungus) }
        return base + extra
    }
}
