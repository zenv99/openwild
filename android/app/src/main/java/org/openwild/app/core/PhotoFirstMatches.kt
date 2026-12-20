package org.openwild.app.core

/**
 * Order of the matches shown after Identify.
 *
 * Species with a displayable reference photo (their own, or a labelled photo of a related species)
 * are never listed behind name-only species that can only show a "Need photo" tile. When the top
 * [shown] raw ranks include name-only species, the highest-scoring photographed species from further
 * down fill those places instead. Deadly candidates always keep the place their score gives them, so a
 * safety warning is never pushed down. Scores are not changed, only the order.
 */
object PhotoFirstMatches {
    fun <T> arrange(
        ranked: List<T>,
        index: (T) -> Int,
        hasPhoto: (Int) -> Boolean,
        keepVisible: (T) -> Boolean = { false },
        shown: Int = 5,
        limit: Int = 30,
    ): List<T> {
        if (ranked.isEmpty()) return ranked
        fun leads(t: T) = hasPhoto(index(t)) || keepVisible(t)
        val used = BooleanArray(ranked.size)
        val head = ArrayList<T>()
        var scan = 0
        var slot = 0
        while (head.size < shown && slot < ranked.size) {
            if (used[slot]) {
                // This rank was already pulled forward into an earlier place.
                slot++
                continue
            }
            val atSlot = ranked[slot]
            if (leads(atSlot)) {
                head += atSlot
                used[slot] = true
                slot++
                continue
            }
            // Name-only candidate at this place: backfill with the best photographed candidate below.
            if (scan <= slot) scan = slot + 1
            while (scan < ranked.size && (used[scan] || !hasPhoto(index(ranked[scan])))) scan++
            if (scan < ranked.size) {
                head += ranked[scan]
                used[scan] = true
            } else {
                // No photographed candidate left: keep the best remaining candidate here.
                val fallback = ranked.indices.first { !used[it] }
                head += ranked[fallback]
                used[fallback] = true
            }
            slot++
        }
        val rest = ranked.indices.filter { !used[it] }.map { ranked[it] }
        // Below the shown matches, photographed species still come before name-only ones (stable).
        val tail = rest.filter { leads(it) } + rest.filter { !leads(it) }
        return (head + tail).take(limit)
    }
}
