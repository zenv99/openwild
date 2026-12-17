package org.openwild.app.core

import org.junit.Assert.assertEquals
import org.junit.Test

class SurvivalGenresTest {
    private val coconut = listOf("food", "water", "fire", "shelter", "cordage")
    private val bamboo = listOf("food", "shelter", "water", "fire")
    private val ixora = emptyList<String>()
    private val guava = listOf("food")
    private val all = listOf(coconut, bamboo, ixora, guava)

    @Test
    fun genresComeFromPackUsesAndUnknownOnesAreOther() {
        assertEquals(listOf("food", "water", "fire", "shelter", "cordage"), SurvivalGenres.genresOf(coconut))
        assertEquals(listOf("other"), SurvivalGenres.genresOf(ixora))
        assertEquals(listOf("other"), SurvivalGenres.genresOf(listOf("dye")))
        assertEquals(listOf("food", "medicinal"), SurvivalGenres.genresOf(listOf("Medicinal", " FOOD ")))
    }

    @Test
    fun onlyGenresPresentInThePackGetAChip() {
        assertEquals(listOf("food", "water", "fire", "shelter", "cordage", "other"), SurvivalGenres.available(all))
        assertEquals(emptyList<String>(), SurvivalGenres.available(emptyList()))
    }

    @Test
    fun filteringKeepsExistingOrderAndAllKeepsEverything() {
        assertEquals(all, SurvivalGenres.filter(all, null) { it })
        assertEquals(listOf(coconut, bamboo), SurvivalGenres.filter(all, "water") { it })
        assertEquals(listOf(ixora), SurvivalGenres.filter(all, "other") { it })
        assertEquals(emptyList<List<String>>(), SurvivalGenres.filter(all, "medicinal") { it })
    }
}
