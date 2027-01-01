package org.openwild.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PsychoactiveCollectionTest {
    private fun e(
        index: Int,
        psychoactive: Boolean = true,
        edibility: String = "psychoactive",
        level: String = "quick",
        fungus: Boolean = false,
        photos: Int = 1,
        obs: Int = 0,
    ) = PsychoactiveCollection.Entry(index, psychoactive, edibility, level, fungus, photos, obs)

    @Test
    fun membershipComesFromPackFlags() {
        assertTrue(PsychoactiveCollection.isMember(e(0)))
        assertTrue(PsychoactiveCollection.isMember(e(1, psychoactive = true, edibility = "deadly", level = "species")))
        assertTrue(PsychoactiveCollection.isMember(e(2, psychoactive = false, edibility = "psychoactive")))
        assertFalse(PsychoactiveCollection.isMember(e(3, psychoactive = false, edibility = "edible")))
    }

    @Test
    fun genusAndFamilyWarningsDoNotAddASpecies() {
        assertFalse(PsychoactiveCollection.isMember(e(0, level = "genus")))
        assertFalse(PsychoactiveCollection.isMember(e(1, level = "family")))
    }

    @Test
    fun membersArePhotoFirstThenMostObserved() {
        val list = listOf(
            e(0, photos = 0, obs = 900),
            e(1, photos = 3, obs = 5),
            e(2, psychoactive = false, edibility = "toxic", photos = 9, obs = 999),
            e(3, photos = 2, obs = 50),
            e(4, level = "genus", photos = 4, obs = 70),
        )
        assertEquals(listOf(3, 1, 0), PsychoactiveCollection.members(list).map { it.index })
    }

    @Test
    fun kindChipsSplitPlantsAndFungi() {
        val m = PsychoactiveCollection.members(listOf(e(0), e(1, fungus = true), e(2, fungus = true)))
        assertEquals(3, PsychoactiveCollection.filter(m, null).size)
        assertEquals(3, PsychoactiveCollection.filter(m, PsychoactiveCollection.ALL).size)
        assertEquals(listOf(0), PsychoactiveCollection.filter(m, PsychoactiveCollection.PLANTS).map { it.index })
        assertEquals(listOf(1, 2), PsychoactiveCollection.filter(m, PsychoactiveCollection.FUNGI).map { it.index })
    }

    @Test
    fun previousAndNextStopAtTheEnds() {
        val order = listOf(4, 7, 9)
        assertEquals(7, PsychoactiveCollection.neighbour(order, 4, 1))
        assertEquals(7, PsychoactiveCollection.neighbour(order, 9, -1))
        assertNull(PsychoactiveCollection.neighbour(order, 4, -1))
        assertNull(PsychoactiveCollection.neighbour(order, 9, 1))
        assertNull(PsychoactiveCollection.neighbour(order, 5, 1))
        assertEquals(1, PsychoactiveCollection.positionOf(order, 7))
    }

    @Test
    fun studyTextSplitsIdentificationHabitatAndLookalikes() {
        val d = "Psilocybe cubensis contains psilocybin. Its cap is smooth.\n\n" +
            "It grows mainly on cattle dung in tropical pastures.\n\n" +
            "Lookalikes: Galerina marginata grows mainly on wood. Conocybe rugosa contains deadly amatoxins.\n\n" +
            "Panaeolus cyanescens also bruises blue.\n\n" +
            "Cultural note: compared with the blue eyes in Dune."
        val s = StudyText.split(d)
        assertEquals("Psilocybe cubensis contains psilocybin. Its cap is smooth.", s.identification)
        assertEquals("It grows mainly on cattle dung in tropical pastures.", s.habitat)
        assertTrue(s.lookalikes!!.startsWith("Galerina marginata"))
        assertTrue(s.lookalikes!!.contains("Panaeolus cyanescens"))
        assertEquals(listOf("compared with the blue eyes in Dune."), s.notes)
        assertEquals(listOf("Galerina marginata", "Conocybe rugosa", "Panaeolus cyanescens"), StudyText.namesIn(s.lookalikes))
    }

    @Test
    fun plainWikipediaSummaryIsAllIdentification() {
        val s = StudyText.split("Nymphaea nouchali is a water lily of genus Nymphaea.")
        assertEquals("Nymphaea nouchali is a water lily of genus Nymphaea.", s.identification)
        assertNull(s.habitat)
        assertNull(s.lookalikes)
        assertNull(StudyText.split(null).identification)
        assertNull(StudyText.split("  ").identification)
    }
}
