package org.openwild.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PsychoactiveLibraryTest {
    @Test
    fun photoKeysMatchAcrossUrlForms() {
        assertEquals(
            PsychoactiveLibrary.photoKey("https://commons.wikimedia.org/wiki/File:Cuben.jpg"),
            PsychoactiveLibrary.photoKey("https://upload.wikimedia.org/wikipedia/commons/0/07/Cuben.jpg"),
        )
        assertEquals(
            PsychoactiveLibrary.photoKey("https://commons.wikimedia.org/wiki/File:Cuben.jpg"),
            PsychoactiveLibrary.photoKey("https://thumb.wikimedia.org/wikipedia/commons/thumb/0/07/Cuben.jpg/960px-Cuben.jpg?utm_source=x"),
        )
        assertEquals(
            PsychoactiveLibrary.photoKey("https://www.inaturalist.org/photos/454081171"),
            PsychoactiveLibrary.photoKey("https://inaturalist-open-data.s3.amazonaws.com/photos/454081171/large.jpeg"),
        )
    }

    @Test
    fun mergeDropsWrongCoverAndDuplicates() {
        val wrong = "https://commons.wikimedia.org/wiki/File:Psilocybe.ovoideocystidiata.8.jpg"
        val shared = "https://www.inaturalist.org/photos/1"
        val pack = listOf(wrong, shared, "https://www.inaturalist.org/photos/2")
        val bundled = listOf("https://commons.wikimedia.org/wiki/File:Psilocybe_subaeruginascens_-_Alan_Rockefeller_-_5763177.jpeg", shared)
        val merged = PsychoactiveLibrary.merge("Psilocybe subaeruginascens", pack, bundled) { it }
        assertFalse(merged.contains(wrong))
        assertEquals(bundled[0], merged.first())
        assertEquals(1, merged.count { it == shared })
        assertEquals(3, merged.size)
    }

    @Test
    fun mergeKeepsPackOrderForOtherSpecies() {
        val pack = listOf("https://www.inaturalist.org/photos/5")
        val bundled = listOf("https://www.inaturalist.org/photos/6")
        assertEquals(pack + bundled, PsychoactiveLibrary.merge("Psilocybe cubensis", pack, bundled) { it })
        assertFalse(PsychoactiveLibrary.isWrongPhoto("Psilocybe cubensis", "https://commons.wikimedia.org/wiki/File:Psilocybe.ovoideocystidiata.8.jpg"))
    }

    @Test
    fun gymnopilusDilepisJoinsTheCollection() {
        val dilepis = PsychoactiveCollection.Entry(0, true, "unknown", "genus", true, 12, 0, "Gymnopilus dilepis")
        val other = PsychoactiveCollection.Entry(1, true, "unknown", "genus", true, 12, 0, "Gymnopilus luteofolius")
        assertTrue(PsychoactiveCollection.isMember(dilepis))
        assertFalse(PsychoactiveCollection.isMember(other))
    }
}
