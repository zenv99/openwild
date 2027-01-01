package org.openwild.app.core

/**
 * Confirmation tiers for "Identify online".
 *
 * No photo identification is certain, so nothing here is ever shown as 100%. "Confirmed match" needs every
 * independent check to agree, a high score, enough photographed angles, and the person comparing their own
 * photos with the reference photos and lookalikes. Anything weaker is "Likely" or "Not confirmed", with the
 * reasons. Confidence is about the name only; it never means a plant or mushroom is safe.
 *
 * Thresholds (see the pull request for sources):
 *  - 0.85 high: the app's own calibrated "high" tier (ConfidenceParams.highThreshold), where on-device
 *    answers are right about 85+ times in 100.
 *  - 0.70 likely: Pl@ntNet validates a determination only at probability >= 0.7.
 *  - iNaturalist "Research Grade" needs more than 2/3 of identifiers to agree: hence "most checks agree".
 */
object OnlineConfirm {
    const val CONFIRMED_SCORE = 0.85
    const val LIKELY_SCORE = 0.70
    /** Confirmed also needs the top score clearly ahead of the runner-up (same idea as the offline margin). */
    const val CONFIRMED_MARGIN = 0.30
    /** Plants: at least this many different angles, including a flower or a fruit/seed. */
    const val PLANT_MIN_ANGLES = 3

    enum class Tier { CONFIRMED, LIKELY, NOT_CONFIRMED }

    enum class Angle { WHOLE, LEAF, LEAF_UNDERSIDE, FLOWER, FRUIT, BARK, CAP, GILLS, STEM_BASE, SPORE_PRINT, HABITAT }

    enum class Source { PLANTNET, DEEP, OFFLINE }

    enum class Reason {
        PLANTNET_MISSING, DEEP_MISSING, OFFLINE_MISSING,
        PLANTNET_DISAGREES, DEEP_DISAGREES, OFFLINE_DISAGREES,
        SCORE_BELOW_CONFIRMED, SCORE_BELOW_LIKELY, MARGIN_SMALL,
        ANGLES_MISSING, FLOWER_OR_FRUIT_MISSING,
        SPORE_PRINT_MISSING, FEATURES_UNCHECKED, FEATURES_DIFFER,
        NOT_VERIFIED, USER_SAYS_DIFFERENT, USER_SAYS_LOOKALIKE,
    }

    /** One source's ranked answer. [picks] best first; empty when the source did not answer. */
    data class Answer(val source: Source, val picks: List<Pair<String, Double>>) {
        val answered: Boolean get() = picks.isNotEmpty()
        val top: String? get() = picks.maxByOrNull { it.second }?.first
        val topScore: Double get() = picks.maxOfOrNull { it.second } ?: 0.0
        val margin: Double get() {
            val sorted = picks.map { it.second }.sortedDescending()
            return if (sorted.size < 2) sorted.firstOrNull() ?: 0.0 else sorted[0] - sorted[1]
        }
        fun scoreFor(name: String): Double =
            picks.filter { OnlineConsensus.key(it.first) == OnlineConsensus.key(name) }.maxOfOrNull { it.second } ?: 0.0
    }

    /** What the person found in the side-by-side verification step. */
    enum class Verdict { MATCHES, DIFFERENT, LOOKALIKE }

    /** Fungi feature checklist answers. */
    enum class FeatureAnswer { UNCHECKED, MATCHES, DIFFERS }

    data class Input(
        val fungus: Boolean,
        val plantNet: Answer,
        val deep: Answer,
        val offline: Answer,
        val angles: Set<Angle>,
        val verdict: Verdict? = null,
        val sporePrint: FeatureAnswer = FeatureAnswer.UNCHECKED,
        val keyFeatures: FeatureAnswer = FeatureAnswer.UNCHECKED,
    )

    data class Outcome(
        /** The tier shown now. CONFIRMED only after the verification step says the photos match. */
        val tier: Tier,
        /** The best tier the checks alone allow, before verification. */
        val checksTier: Tier,
        /** The species the tier is about. */
        val species: String?,
        /** Why it is not (or not yet) confirmed. */
        val reasons: List<Reason>,
        /** Checks that could take part (Pl@ntNet only for plants). */
        val sources: List<Source>,
        /** Of those, the ones whose top name is [species]. */
        val agreeing: List<Source>,
        /** Angles still missing for a confirmed match. */
        val missingAngles: List<Angle>,
        /** True when the checks allow "Confirmed" and only the side-by-side verification is left. */
        val needsVerification: Boolean,
    )

    val PLANT_ANGLES = listOf(Angle.WHOLE, Angle.LEAF, Angle.LEAF_UNDERSIDE, Angle.FLOWER, Angle.FRUIT, Angle.BARK)
    val FUNGUS_ANGLES = listOf(Angle.CAP, Angle.GILLS, Angle.STEM_BASE, Angle.SPORE_PRINT, Angle.HABITAT)
    private val FUNGUS_REQUIRED = listOf(Angle.CAP, Angle.GILLS, Angle.STEM_BASE, Angle.SPORE_PRINT)

    fun anglesOf(parts: List<String>): Set<Angle> = parts.mapNotNull {
        when (it) {
            "WHOLE" -> Angle.WHOLE
            "LEAF" -> Angle.LEAF
            "LEAF_UNDERSIDE" -> Angle.LEAF_UNDERSIDE
            "FLOWER_FRUIT" -> Angle.FLOWER
            "FRUIT" -> Angle.FRUIT
            "BARK" -> Angle.BARK
            "CAP" -> Angle.CAP
            "UNDERSIDE" -> Angle.GILLS
            "STEM_BASE" -> Angle.STEM_BASE
            "SPORE_PRINT" -> Angle.SPORE_PRINT
            "HABITAT" -> Angle.HABITAT
            else -> null
        }
    }.toSet()

    private fun same(a: String?, b: String?): Boolean =
        a != null && b != null && OnlineConsensus.key(a) == OnlineConsensus.key(b)

    fun evaluate(i: Input): Outcome {
        val sources = if (i.fungus) listOf(Source.DEEP, Source.OFFLINE) else listOf(Source.PLANTNET, Source.DEEP, Source.OFFLINE)
        fun answer(s: Source) = when (s) { Source.PLANTNET -> i.plantNet; Source.DEEP -> i.deep; Source.OFFLINE -> i.offline }
        val reasons = mutableListOf<Reason>()

        // The species under test: the first online answer's top, else the offline top.
        val species = (if (!i.fungus && i.plantNet.answered) i.plantNet.top else null)
            ?: i.deep.top ?: i.offline.top
        val agreeing = sources.filter { same(answer(it).top, species) }
        val allAgree = species != null && agreeing.size == sources.size

        for (s in sources) {
            val a = answer(s)
            if (!a.answered) reasons += when (s) {
                Source.PLANTNET -> Reason.PLANTNET_MISSING
                Source.DEEP -> Reason.DEEP_MISSING
                Source.OFFLINE -> Reason.OFFLINE_MISSING
            } else if (!same(a.top, species)) reasons += when (s) {
                Source.PLANTNET -> Reason.PLANTNET_DISAGREES
                Source.DEEP -> Reason.DEEP_DISAGREES
                Source.OFFLINE -> Reason.OFFLINE_DISAGREES
            }
        }

        // Scores: every source that takes part must be high for "Confirmed".
        val scores = sources.map { answer(it).let { a -> if (same(a.top, species)) a.topScore else 0.0 } }
        val margins = sources.map { answer(it).margin }
        val highScores = scores.all { it >= CONFIRMED_SCORE }
        val clearMargin = margins.all { it >= CONFIRMED_MARGIN }
        if (allAgree && !highScores) reasons += Reason.SCORE_BELOW_CONFIRMED
        if (allAgree && highScores && !clearMargin) reasons += Reason.MARGIN_SMALL

        // Angles.
        val missing = mutableListOf<Angle>()
        val anglesOk: Boolean
        if (i.fungus) {
            missing += FUNGUS_REQUIRED.filter { it !in i.angles }
            if (missing.isNotEmpty()) reasons += Reason.ANGLES_MISSING
            anglesOk = missing.isEmpty()
        } else {
            val have = PLANT_ANGLES.filter { it in i.angles }
            missing += PLANT_ANGLES.filter { it !in i.angles }
            val reproductive = Angle.FLOWER in i.angles || Angle.FRUIT in i.angles
            if (have.size < PLANT_MIN_ANGLES) reasons += Reason.ANGLES_MISSING
            if (!reproductive) reasons += Reason.FLOWER_OR_FRUIT_MISSING
            anglesOk = have.size >= PLANT_MIN_ANGLES && reproductive
        }

        // Fungi: spore print and key features must both be checked and match.
        var fungusFeaturesOk = true
        if (i.fungus) {
            if (Angle.SPORE_PRINT !in i.angles) reasons += Reason.SPORE_PRINT_MISSING
            if (i.sporePrint == FeatureAnswer.DIFFERS || i.keyFeatures == FeatureAnswer.DIFFERS) reasons += Reason.FEATURES_DIFFER
            else if (i.sporePrint != FeatureAnswer.MATCHES || i.keyFeatures != FeatureAnswer.MATCHES) reasons += Reason.FEATURES_UNCHECKED
            fungusFeaturesOk = Angle.SPORE_PRINT in i.angles &&
                i.sporePrint == FeatureAnswer.MATCHES && i.keyFeatures == FeatureAnswer.MATCHES
        }
        val fungusFeaturesDiffer = i.fungus && (i.sporePrint == FeatureAnswer.DIFFERS || i.keyFeatures == FeatureAnswer.DIFFERS)

        val confirmedByChecks = allAgree && highScores && clearMargin && anglesOk && fungusFeaturesOk

        // Likely: most checks agree (a strict majority: 2 of 3 for plants, both for fungi),
        // and the species' score is at least 0.70 for each agreeing online check.
        val mostAgree = species != null && agreeing.size * 2 > sources.size
        val agreeingScoresOk = agreeing.filter { it != Source.OFFLINE }.all { answer(it).scoreFor(species!!) >= LIKELY_SCORE } &&
            agreeing.isNotEmpty()
        val likely = species != null && (allAgree || mostAgree) && agreeingScoresOk && !fungusFeaturesDiffer &&
            agreeing.any { it != Source.OFFLINE }
        if (!likely && species != null && (allAgree || mostAgree) && !agreeingScoresOk) reasons += Reason.SCORE_BELOW_LIKELY

        val checksTier = when {
            confirmedByChecks -> Tier.CONFIRMED
            likely -> Tier.LIKELY
            else -> Tier.NOT_CONFIRMED
        }

        var tier = checksTier
        var needsVerification = false
        if (checksTier == Tier.CONFIRMED) {
            when (i.verdict) {
                Verdict.MATCHES -> tier = Tier.CONFIRMED
                Verdict.DIFFERENT -> { tier = Tier.NOT_CONFIRMED; reasons += Reason.USER_SAYS_DIFFERENT }
                Verdict.LOOKALIKE -> { tier = Tier.NOT_CONFIRMED; reasons += Reason.USER_SAYS_LOOKALIKE }
                null -> { tier = Tier.LIKELY; needsVerification = true; reasons += Reason.NOT_VERIFIED }
            }
        } else if (i.verdict == Verdict.DIFFERENT || i.verdict == Verdict.LOOKALIKE) {
            tier = Tier.NOT_CONFIRMED
            reasons += if (i.verdict == Verdict.DIFFERENT) Reason.USER_SAYS_DIFFERENT else Reason.USER_SAYS_LOOKALIKE
        }

        return Outcome(
            tier = tier,
            checksTier = checksTier,
            species = species,
            reasons = reasons.distinct(),
            sources = sources,
            agreeing = agreeing,
            missingAngles = missing,
            needsVerification = needsVerification,
        )
    }

    /** A percentage for display that never reads 100: a rounded 100 is shown as 99. */
    fun displayPercent(score: Double): Int {
        val p = Math.round(score.coerceIn(0.0, 1.0) * 100).toInt()
        return if (p >= 100) 99 else p
    }

    /**
     * Up to [max] photos for one online request, keeping every distinct angle before a second photo of the
     * same angle, most informative first (Pl@ntNet: flower, fruit, leaf, entire plant, bark).
     */
    fun <T> pickForUpload(photos: List<T>, max: Int, partOf: (T) -> String): List<T> {
        val order = listOf("FLOWER_FRUIT", "CAP", "FRUIT", "UNDERSIDE", "LEAF", "LEAF_UNDERSIDE", "SPORE_PRINT",
            "STEM_BASE", "WHOLE", "BARK", "HABITAT")
        val sorted = photos.sortedBy { order.indexOf(partOf(it)).let { k -> if (k < 0) order.size else k } }
        val seen = HashSet<String>()
        val firstIdx = HashSet<Int>()
        sorted.forEachIndexed { k, p -> if (seen.add(partOf(p))) firstIdx.add(k) }
        val firsts = sorted.filterIndexed { k, _ -> k in firstIdx }
        val rest = sorted.filterIndexed { k, _ -> k !in firstIdx }
        return (firsts + rest).take(max)
    }
}
