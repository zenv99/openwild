package org.openwild.app.core

/**
 * Survival "genres": the use categories already stored in each pack's content
 * (survival.uses, see docs/CONTENT_SCHEMA.md: food | water | fire | shelter | cordage | medicinal).
 * Nothing new is computed or guessed; a species with no listed use falls under [OTHER].
 */
object SurvivalGenres {
    const val FOOD = "food"
    const val WATER = "water"
    const val FIRE = "fire"
    const val SHELTER = "shelter"
    const val CORDAGE = "cordage"
    const val MEDICINAL = "medicinal"
    /** High-value species whose pack entry lists no survival use. */
    const val OTHER = "other"

    /** Display order of the genre chips, following the schema's list. */
    val ORDER = listOf(FOOD, WATER, FIRE, SHELTER, CORDAGE, MEDICINAL, OTHER)

    /** The known genres a species lists, in [ORDER]; [OTHER] when it lists none. */
    fun genresOf(uses: Collection<String>): List<String> {
        val known = uses.map { it.trim().lowercase() }.filter { it in ORDER && it != OTHER }.toSet()
        return if (known.isEmpty()) listOf(OTHER) else ORDER.filter { it in known }
    }

    /** Genres that at least one of [usesPerSpecies] belongs to, in [ORDER]. Empty genres are left out. */
    fun available(usesPerSpecies: List<Collection<String>>): List<String> {
        val present = usesPerSpecies.flatMap { genresOf(it) }.toSet()
        return ORDER.filter { it in present }
    }

    /**
     * Species (given in their existing order, most common first) that belong to [genre].
     * A null [genre] means "All" and keeps every species in its existing order.
     * A species with several uses appears under each of them.
     */
    fun <T> filter(items: List<T>, genre: String?, uses: (T) -> Collection<String>): List<T> =
        if (genre == null) items else items.filter { genre in genresOf(uses(it)) }
}
