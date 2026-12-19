package org.openwild.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regression: a name-only (text) prototype must never be lifted above a real photo match.
 * Numbers follow one query photo against a country pack whose boost file stores a name-match
 * offset of about 0.18: the photo prototype scores 0.80, the text prototype 0.73.
 */
class TextPrototypeRankingTest {
    private val dim = 4

    // species 0: photo prototype, cosine 0.80. species 1: text-only prototype, cosine 0.73.
    private fun index() = PrototypeIndex(
        dim,
        byteArrayOf(127, 0, 0, 0, 127, 0, 0, 0),
        floatArrayOf(0.80f / 127f, 0.73f / 127f),
        intArrayOf(0, 1),
        booleanArrayOf(false, true),
        speciesCount = 2,
    )

    private val query = floatArrayOf(1f, 0f, 0f, 0f)
    private val boostOffset = 0.1842

    private fun species() = SpeciesTable(
        ids = longArrayOf(1, 2),
        scientificNames = arrayOf("Photographed species", "Name-only species"),
        commonNames = arrayOf(null, null),
        isFungus = booleanArrayOf(false, false),
        obsCounts = intArrayOf(10, 10),
        months = Array(12) { IntArray(2) { 255 } },
    )

    @Test
    fun negativePenaltyNeverBoostsTextPrototype() {
        val boosted = index().similarity(query, textPenalty = -boostOffset)
        val plain = index().similarity(query, textPenalty = 0.0)
        assertEquals(plain[1], boosted[1], 1e-9)
        assertTrue("photo match must stay ahead of the name-only match", boosted[0] > boosted[1])
    }

    @Test
    fun positivePenaltyStillApplies() {
        val sim = index().similarity(query, textPenalty = 0.05)
        assertEquals(0.80, sim[0], 1e-6)
        assertEquals(0.68, sim[1], 1e-6)
    }

    @Test
    fun nameOnlySpeciesDoesNotOutrankPhotoMatchWithPackPenalty() {
        val prm = ConfidenceParams.calibrated(ConfidenceParams(), "bioclip2")
            .copy(textProtoPenalty = ConfidenceParams().textProtoPenalty.coerceAtLeast(0.0))
        val r = Identifier(index(), species(), prm).identify(listOf(query), KingdomFilter.ANY, 12)
        assertEquals(0, r.top)
    }

    @Test
    fun batchPathAlsoRefusesToBoost() {
        val batch = index().similarityBatch(listOf(query, query), -boostOffset, null, parallel = false)
        for (row in batch) assertTrue(row[0] > row[1])
    }
}
