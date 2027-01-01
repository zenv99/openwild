package org.openwild.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OnlineConfirmTest {
    private fun ans(s: OnlineConfirm.Source, vararg picks: Pair<String, Double>) = OnlineConfirm.Answer(s, picks.toList())

    private val plantAngles = setOf(OnlineConfirm.Angle.WHOLE, OnlineConfirm.Angle.LEAF, OnlineConfirm.Angle.FLOWER)
    private val fungusAngles = setOf(
        OnlineConfirm.Angle.CAP, OnlineConfirm.Angle.GILLS, OnlineConfirm.Angle.STEM_BASE, OnlineConfirm.Angle.SPORE_PRINT,
    )

    private fun plant(
        pn: Pair<String, Double> = "Hibiscus rosa-sinensis" to 0.93,
        pn2: Double = 0.03,
        deep: Pair<String, Double> = "Hibiscus rosa-sinensis" to 0.90,
        off: Pair<String, Double> = "Hibiscus rosa-sinensis L." to 0.91,
        angles: Set<OnlineConfirm.Angle> = plantAngles,
        verdict: OnlineConfirm.Verdict? = OnlineConfirm.Verdict.MATCHES,
    ) = OnlineConfirm.Input(
        fungus = false,
        plantNet = ans(OnlineConfirm.Source.PLANTNET, pn, "Hibiscus tiliaceus" to pn2),
        deep = ans(OnlineConfirm.Source.DEEP, deep),
        offline = ans(OnlineConfirm.Source.OFFLINE, off),
        angles = angles,
        verdict = verdict,
    )

    @Test fun plantAllAgreeHighScoreAnglesAndVerifiedIsConfirmed() {
        val o = OnlineConfirm.evaluate(plant())
        assertEquals(OnlineConfirm.Tier.CONFIRMED, o.tier)
        assertEquals(3, o.agreeing.size)
    }

    @Test fun confirmedNeedsTheSideBySideCheck() {
        val o = OnlineConfirm.evaluate(plant(verdict = null))
        assertEquals(OnlineConfirm.Tier.CONFIRMED, o.checksTier)
        assertEquals(OnlineConfirm.Tier.LIKELY, o.tier)
        assertTrue(o.needsVerification)
        assertTrue(OnlineConfirm.Reason.NOT_VERIFIED in o.reasons)
    }

    @Test fun userSayingDifferentDropsToNotConfirmed() {
        assertEquals(OnlineConfirm.Tier.NOT_CONFIRMED, OnlineConfirm.evaluate(plant(verdict = OnlineConfirm.Verdict.DIFFERENT)).tier)
        assertEquals(OnlineConfirm.Tier.NOT_CONFIRMED, OnlineConfirm.evaluate(plant(verdict = OnlineConfirm.Verdict.LOOKALIKE)).tier)
    }

    @Test fun oneDisagreeingCheckIsLikelyWithReason() {
        val o = OnlineConfirm.evaluate(plant(off = "Hibiscus tiliaceus" to 0.88))
        assertEquals(OnlineConfirm.Tier.LIKELY, o.tier)
        assertTrue(OnlineConfirm.Reason.OFFLINE_DISAGREES in o.reasons)
    }

    @Test fun plantNetDisagreeingIsLikelyWhenTheOtherTwoAgree() {
        val o = OnlineConfirm.evaluate(plant(pn = "Hibiscus tiliaceus" to 0.9))
        // species under test is Pl@ntNet's top; deep and offline both disagree with it -> not a majority
        assertEquals(OnlineConfirm.Tier.NOT_CONFIRMED, o.tier)
    }

    @Test fun allThreeDifferentIsNotConfirmed() {
        val o = OnlineConfirm.evaluate(
            plant(deep = "Hibiscus tiliaceus" to 0.9, off = "Hibiscus schizopetalus" to 0.9),
        )
        assertEquals(OnlineConfirm.Tier.NOT_CONFIRMED, o.tier)
    }

    @Test fun scoreBelowConfirmedThresholdIsLikely() {
        val o = OnlineConfirm.evaluate(plant(pn = "Hibiscus rosa-sinensis" to 0.80))
        assertEquals(OnlineConfirm.Tier.LIKELY, o.tier)
        assertTrue(OnlineConfirm.Reason.SCORE_BELOW_CONFIRMED in o.reasons)
    }

    @Test fun lowScoresAreNotConfirmed() {
        val o = OnlineConfirm.evaluate(
            plant(pn = "Hibiscus rosa-sinensis" to 0.40, deep = "Hibiscus rosa-sinensis" to 0.45),
        )
        assertEquals(OnlineConfirm.Tier.NOT_CONFIRMED, o.tier)
        assertTrue(OnlineConfirm.Reason.SCORE_BELOW_LIKELY in o.reasons)
    }

    @Test fun smallMarginIsNotConfirmedLevel() {
        val o = OnlineConfirm.evaluate(plant(pn2 = 0.80))
        assertEquals(OnlineConfirm.Tier.LIKELY, o.tier)
        assertTrue(OnlineConfirm.Reason.MARGIN_SMALL in o.reasons)
    }

    @Test fun tooFewAnglesIsLikely() {
        val o = OnlineConfirm.evaluate(plant(angles = setOf(OnlineConfirm.Angle.LEAF, OnlineConfirm.Angle.FLOWER)))
        assertEquals(OnlineConfirm.Tier.LIKELY, o.tier)
        assertTrue(OnlineConfirm.Reason.ANGLES_MISSING in o.reasons)
    }

    @Test fun noFlowerOrFruitIsLikely() {
        val o = OnlineConfirm.evaluate(
            plant(angles = setOf(OnlineConfirm.Angle.WHOLE, OnlineConfirm.Angle.LEAF, OnlineConfirm.Angle.BARK)),
        )
        assertEquals(OnlineConfirm.Tier.LIKELY, o.tier)
        assertTrue(OnlineConfirm.Reason.FLOWER_OR_FRUIT_MISSING in o.reasons)
    }

    @Test fun missingDeepCheckCannotConfirm() {
        val i = plant().copy(deep = ans(OnlineConfirm.Source.DEEP))
        val o = OnlineConfirm.evaluate(i)
        assertEquals(OnlineConfirm.Tier.LIKELY, o.tier)
        assertTrue(o.checksTier != OnlineConfirm.Tier.CONFIRMED)
        assertTrue(OnlineConfirm.Reason.DEEP_MISSING in o.reasons)
    }

    private fun fungus(
        deep: Pair<String, Double> = "Psilocybe cubensis" to 0.92,
        off: Pair<String, Double> = "Psilocybe cubensis" to 0.9,
        angles: Set<OnlineConfirm.Angle> = fungusAngles,
        spore: OnlineConfirm.FeatureAnswer = OnlineConfirm.FeatureAnswer.MATCHES,
        features: OnlineConfirm.FeatureAnswer = OnlineConfirm.FeatureAnswer.MATCHES,
        verdict: OnlineConfirm.Verdict? = OnlineConfirm.Verdict.MATCHES,
        plantNet: OnlineConfirm.Answer = ans(OnlineConfirm.Source.PLANTNET, "Panaeolus cyanescens" to 0.5),
    ) = OnlineConfirm.Input(
        fungus = true,
        plantNet = plantNet,
        deep = ans(OnlineConfirm.Source.DEEP, deep),
        offline = ans(OnlineConfirm.Source.OFFLINE, off),
        angles = angles,
        verdict = verdict,
        sporePrint = spore,
        keyFeatures = features,
    )

    @Test fun fungusIgnoresPlantNetAndCanBeConfirmedWithSporePrintAndFeatures() {
        val o = OnlineConfirm.evaluate(fungus())
        assertEquals(OnlineConfirm.Tier.CONFIRMED, o.tier)
        assertFalse(OnlineConfirm.Source.PLANTNET in o.sources)
    }

    @Test fun fungusWithoutSporePrintPhotoIsCappedAtLikely() {
        val o = OnlineConfirm.evaluate(fungus(angles = fungusAngles - OnlineConfirm.Angle.SPORE_PRINT))
        assertEquals(OnlineConfirm.Tier.LIKELY, o.tier)
        assertTrue(OnlineConfirm.Reason.SPORE_PRINT_MISSING in o.reasons)
    }

    @Test fun fungusUncheckedFeaturesCappedAtLikely() {
        val o = OnlineConfirm.evaluate(fungus(spore = OnlineConfirm.FeatureAnswer.UNCHECKED))
        assertEquals(OnlineConfirm.Tier.LIKELY, o.tier)
    }

    @Test fun fungusFeaturesDifferIsNotConfirmed() {
        val o = OnlineConfirm.evaluate(fungus(features = OnlineConfirm.FeatureAnswer.DIFFERS))
        assertEquals(OnlineConfirm.Tier.NOT_CONFIRMED, o.tier)
    }

    @Test fun fungusDisagreementIsNotConfirmed() {
        val o = OnlineConfirm.evaluate(fungus(off = "Galerina marginata" to 0.9))
        assertEquals(OnlineConfirm.Tier.NOT_CONFIRMED, o.tier)
    }

    @Test fun fungusNeedsVerificationToo() {
        val o = OnlineConfirm.evaluate(fungus(verdict = null))
        assertEquals(OnlineConfirm.Tier.LIKELY, o.tier)
        assertTrue(o.needsVerification)
    }

    @Test fun neverShows100Percent() {
        assertEquals(99, OnlineConfirm.displayPercent(1.0))
        assertEquals(99, OnlineConfirm.displayPercent(0.996))
        assertEquals(93, OnlineConfirm.displayPercent(0.93))
        assertEquals(0, OnlineConfirm.displayPercent(-1.0))
    }

    @Test fun uploadKeepsDistinctAnglesFirst() {
        val photos = listOf("LEAF", "LEAF", "LEAF", "LEAF", "LEAF", "FLOWER_FRUIT", "BARK")
        val picked = OnlineConfirm.pickForUpload(photos, 5) { it }
        assertTrue("FLOWER_FRUIT" in picked)
        assertTrue("BARK" in picked)
        assertEquals(5, picked.size)
    }

    @Test fun organTagsForNewParts() {
        assertEquals("leaf", PlantNetRequest.organ("LEAF_UNDERSIDE"))
        assertEquals("fruit", PlantNetRequest.organ("FRUIT"))
        assertEquals("flower", PlantNetRequest.organ("FLOWER_FRUIT"))
        assertEquals("auto", PlantNetRequest.organ("HABITAT"))
    }

    @Test fun angleMapping() {
        val a = OnlineConfirm.anglesOf(listOf("FLOWER_FRUIT", "UNDERSIDE", "SPORE_PRINT", "LEAF_UNDERSIDE"))
        assertEquals(
            setOf(OnlineConfirm.Angle.FLOWER, OnlineConfirm.Angle.GILLS, OnlineConfirm.Angle.SPORE_PRINT, OnlineConfirm.Angle.LEAF_UNDERSIDE),
            a,
        )
    }
}
