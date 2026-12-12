package org.openwild.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OnlineConsensusTest {
    private fun dev(vararg p: Pair<String, Double>) = OnlineConsensus.SourceAnswer("device", OnlineConsensus.Family.OPENWILD,
        p.map { OnlineConsensus.Pick(it.first, null, it.second) }, minTopScore = 0.3)
    private fun pn(vararg p: Pair<String, Double>) = OnlineConsensus.SourceAnswer("plantnet", OnlineConsensus.Family.PLANTNET,
        p.map { OnlineConsensus.Pick(it.first, null, it.second) })
    private fun deep(vararg p: Pair<String, Double>) = OnlineConsensus.SourceAnswer("deep", OnlineConsensus.Family.OPENWILD,
        p.map { OnlineConsensus.Pick(it.first, null, it.second) })

    @Test fun independentAgreementIsHighConfidence() {
        val o = OnlineConsensus.merge(listOf(dev("Hibiscus rosa-sinensis" to 0.6, "Bougainvillea glabra" to 0.2),
            pn("Hibiscus rosa-sinensis L." to 0.8, "Hibiscus syriacus" to 0.1)))
        assertTrue(o.highConfidence)
        assertEquals("Hibiscus rosa-sinensis", o.ranked.first().scientific)
        assertEquals(listOf("device", "plantnet"), o.agreeing)
        assertTrue(o.sideBySide.isEmpty())
    }

    @Test fun sameFamilyAloneIsNotIndependent() {
        val o = OnlineConsensus.merge(listOf(dev("Hibiscus rosa-sinensis" to 0.7), deep("Hibiscus × rosa-sinensis" to 0.9)))
        assertFalse(o.highConfidence)
        assertEquals(2, o.agreeing.size)
    }

    @Test fun disagreementShowsTopNamesSideBySide() {
        val o = OnlineConsensus.merge(listOf(dev("Ipomoea aquatica" to 0.5, "Ipomoea batatas" to 0.3),
            pn("Ipomoea batatas" to 0.7, "Ipomoea triloba" to 0.2)))
        assertFalse(o.highConfidence)
        assertTrue(o.sideBySide.size in 2..3)
        assertEquals("Ipomoea batatas", o.ranked.first().scientific)
    }

    @Test fun weakTopDoesNotCountAsAgreement() {
        val o = OnlineConsensus.merge(listOf(dev("Musa acuminata" to 0.1), pn("Musa acuminata" to 0.9)))
        assertFalse(o.highConfidence)
        assertEquals(listOf("plantnet"), o.agreeing)
    }

    @Test fun hybridMarkAndAuthorAreIgnored() {
        assertEquals(OnlineConsensus.key("Hibiscus rosa-sinensis"), OnlineConsensus.key("Hibiscus × rosa-sinensis L."))
        assertEquals("mentha piperita", OnlineConsensus.key("Mentha x piperita"))
    }

    @Test fun emptyAnswersGiveEmptyOutcome() {
        val o = OnlineConsensus.merge(listOf(pn()))
        assertTrue(o.ranked.isEmpty())
        assertFalse(o.highConfidence)
    }
}
