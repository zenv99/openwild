package org.openwild.app.pack

import org.junit.Assert.assertEquals
import org.junit.Test

class PhotoOrderTest {

    @Test
    fun plantsSortCloseToFarWithFlowerLeading() {
        val photos = listOf("field", "leaves", "flower", "unspecified", "bark", "fruit", "habitat", "leaf_underside")
        assertEquals(
            listOf("flower", "fruit", "leaves", "leaf_underside", "bark", "field", "habitat", "unspecified"),
            PhotoOrder.sort(photos, fungus = false) { it },
        )
    }

    @Test
    fun keepsLeadWhenNoFlowerOrCloseup() {
        val photos = listOf("field", "leaves", "bark", "unspecified")
        assertEquals(
            listOf("field", "leaves", "bark", "unspecified"),
            PhotoOrder.sort(photos, fungus = false) { it },
        )
    }

    @Test
    fun fungiSortGillsCapStemThenWhole() {
        val photos = listOf("field", "stem", "gills", "cap", "unspecified")
        assertEquals(
            listOf("gills", "cap", "stem", "field", "unspecified"),
            PhotoOrder.sort(photos, fungus = true) { it },
        )
    }
}
