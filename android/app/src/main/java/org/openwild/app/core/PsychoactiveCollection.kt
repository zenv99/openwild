package org.openwild.app.core

/**
 * The "Psychoactive plants & fungi" collection. Membership comes from the pack's own content flags,
 * never from a hard-coded species list, so a rebuilt pack changes the collection by itself.
 */
object PsychoactiveCollection {
    const val ALL = "all"
    const val PLANTS = "plants"
    const val FUNGI = "fungi"

    /** One species as the pack describes it, reduced to what membership and ordering need. */
    data class Entry(
        val index: Int,
        val psychoactive: Boolean,
        val edibility: String,
        /** "species", "quick", or "genus"/"family" when only a group-level warning applies. */
        val level: String,
        val fungus: Boolean,
        val photoCount: Int,
        val obsCount: Int,
        val scientificName: String = "",
    )

    /**
     * True when the pack marks this species itself as psychoactive. A genus or family warning
     * ("this genus includes a psychoactive mushroom") is not a statement about the species, so it
     * does not put the species in the collection.
     */
    fun isMember(psychoactive: Boolean, edibility: String, level: String): Boolean =
        (psychoactive || edibility == "psychoactive") && level != "genus" && level != "family"

    fun isMember(e: Entry): Boolean =
        isMember(e.psychoactive, e.edibility, e.level) ||
            // A few species are documented as psychoactive themselves but carry only a genus-level flag in the pack.
            (PsychoactiveLibrary.isSpeciesLevelAddition(e.scientificName) && (e.psychoactive || e.edibility == "psychoactive"))

    /** Members only, species with photos first, then the most observed, keeping a stable order. */
    fun members(entries: List<Entry>): List<Entry> =
        entries.filter(::isMember).sortedWith(
            compareByDescending<Entry> { it.photoCount > 0 }
                .thenByDescending { it.obsCount }
                .thenBy { it.index },
        )

    /** Chip filter: [ALL], [PLANTS] or [FUNGI]. */
    fun filter(members: List<Entry>, kind: String?): List<Entry> = when (kind) {
        PLANTS -> members.filter { !it.fungus }
        FUNGI -> members.filter { it.fungus }
        else -> members
    }

    /** Position of [index] in [order], or -1. Used for the previous/next flip-through. */
    fun positionOf(order: List<Int>, index: Int): Int = order.indexOf(index)

    fun neighbour(order: List<Int>, index: Int, step: Int): Int? {
        val at = positionOf(order, index)
        if (at < 0) return null
        return order.getOrNull(at + step)
    }
}

/** Splits a pack description into identification, habitat, lookalikes and notes for the study view. */
object StudyText {
    data class Sections(
        val identification: String?,
        val habitat: String?,
        val lookalikes: String?,
        val notes: List<String> = emptyList(),
    )

    private val habitatStart = Regex(
        "^(it|they|this species|the species)?\\s*(grows?|is found|are found|occurs?|inhabits?|lives?)\\b",
        RegexOption.IGNORE_CASE,
    )
    private val lookalikeStart = Regex("^look[- ]?alikes?\\s*[:\\-]", RegexOption.IGNORE_CASE)
    private val noteStart = Regex("^(cultural note|note)\\s*:", RegexOption.IGNORE_CASE)
    private val binomial = Regex("\\b([A-Z][a-z]{2,} [a-z][a-z-]{2,})\\b")

    fun split(description: String?): Sections {
        val text = description?.trim().orEmpty()
        if (text.isEmpty()) return Sections(null, null, null)
        val paragraphs = text.split(Regex("\\n\\s*\\n")).map { it.trim().replace(Regex("\\s*\\n\\s*"), " ") }
            .filter { it.isNotEmpty() }
        val id = mutableListOf<String>()
        val habitat = mutableListOf<String>()
        val look = mutableListOf<String>()
        val notes = mutableListOf<String>()
        for (p in paragraphs) {
            when {
                lookalikeStart.containsMatchIn(p) -> look += p.replace(lookalikeStart, "").trim()
                noteStart.containsMatchIn(p) -> notes += p.replace(noteStart, "").trim()
                habitatStart.containsMatchIn(p) -> habitat += p
                // Text after a lookalikes paragraph that is not habitat or a note continues the lookalikes.
                look.isNotEmpty() -> look += p
                else -> id += p
            }
        }
        return Sections(
            identification = id.joinToString("\n\n").ifBlank { null },
            habitat = habitat.joinToString("\n\n").ifBlank { null },
            lookalikes = look.joinToString("\n\n").ifBlank { null },
            notes = notes,
        )
    }

    /** Scientific names (two capitalised-genus words) mentioned in a lookalikes paragraph, in order, no repeats. */
    fun namesIn(text: String?): List<String> {
        if (text.isNullOrBlank()) return emptyList()
        return binomial.findAll(text).map { it.groupValues[1] }.distinct().toList()
    }
}
