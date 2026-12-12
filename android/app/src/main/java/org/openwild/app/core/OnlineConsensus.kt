package org.openwild.app.core

/**
 * Merges what each identification source said into one ranked list.
 *
 * "High confidence" needs independent agreement: the top name of at least two different families of
 * sources must be the same species. The on-device model and the OpenWild deep check share one family
 * (both come from the same BioCLIP model line), so they alone never count as independent.
 * Confidence is about the name only. It never means a plant is safe to touch or eat.
 */
object OnlineConsensus {
    enum class Family { OPENWILD, PLANTNET }

    data class Pick(val scientific: String, val common: String? = null, val score: Double)

    data class SourceAnswer(val source: String, val family: Family, val picks: List<Pick>, val minTopScore: Double = 0.2)

    data class Row(
        val scientific: String,
        val common: String?,
        /** Mean score over the sources that answered (a source that did not list it counts 0). */
        val combined: Double,
        /** Source id to that source's score for this name. */
        val bySource: Map<String, Double>,
    )

    data class Outcome(
        val ranked: List<Row>,
        val highConfidence: Boolean,
        /** Sources whose top name is the ranked first name, in the order given. */
        val agreeing: List<String>,
        /** When the sources disagree: the top 2 or 3 names to compare side by side. Empty when they agree. */
        val sideBySide: List<Row>,
    )

    /** "Hibiscus × rosa-sinensis L." and "Hibiscus rosa-sinensis" are the same species key. */
    fun key(name: String): String {
        val words = name.lowercase()
            .replace('×', ' ')
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() && it != "x" }
        return words.take(2).joinToString(" ")
    }

    fun merge(answers: List<SourceAnswer>, maxRows: Int = 8): Outcome {
        val usable = answers.filter { it.picks.isNotEmpty() }
        if (usable.isEmpty()) return Outcome(emptyList(), false, emptyList(), emptyList())
        val names = LinkedHashMap<String, Pair<String, String?>>()
        val scores = HashMap<String, MutableMap<String, Double>>()
        for (a in usable) for (p in a.picks) {
            val k = key(p.scientific)
            if (k.isBlank()) continue
            val prev = names[k]
            if (prev == null || (prev.second == null && p.common != null)) names[k] = p.scientific to (p.common ?: prev?.second)
            val m = scores.getOrPut(k) { HashMap() }
            m[a.source] = maxOf(m[a.source] ?: 0.0, p.score.coerceIn(0.0, 1.0))
        }
        val n = usable.size.toDouble()
        val rows = names.map { (k, v) ->
            val by = scores[k].orEmpty()
            Row(v.first, v.second, by.values.sum() / n, by.toMap())
        }.sortedByDescending { it.combined }
        val ranked = rows.take(maxRows)
        val first = ranked.firstOrNull() ?: return Outcome(emptyList(), false, emptyList(), emptyList())
        val firstKey = key(first.scientific)
        val agreeing = usable.filter { a ->
            val top = a.picks.maxByOrNull { it.score } ?: return@filter false
            key(top.scientific) == firstKey && top.score >= a.minTopScore
        }
        val high = agreeing.map { it.family }.distinct().size >= 2
        val side = if (high) emptyList() else ranked.take(3).let { if (it.size >= 2) it else emptyList() }
        return Outcome(ranked, high, agreeing.map { it.source }, side)
    }
}
