package org.openwild.app.ui

import org.junit.Assert.assertEquals
import org.junit.Test
import org.openwild.app.core.KingdomFilter

class PhotoIdentifyOrderTest {
    @Test
    fun flowerThenLeafThenWholeKeepsTakenOrder() {
        val parts = listOf(PhotoPart.WHOLE, PhotoPart.FLOWER_FRUIT, PhotoPart.LEAF, PhotoPart.FLOWER_FRUIT, PhotoPart.BARK)
        val ordered = PhotoIdentifyOrder.sort(parts) { it }
        assertEquals(
            listOf(PhotoPart.FLOWER_FRUIT, PhotoPart.FLOWER_FRUIT, PhotoPart.LEAF, PhotoPart.BARK, PhotoPart.WHOLE),
            ordered,
        )
    }

    @Test
    fun fungiGoCapThenUndersideThenStem() {
        val parts = listOf(PhotoPart.STEM_BASE, PhotoPart.CAP, PhotoPart.UNDERSIDE)
        assertEquals(listOf(PhotoPart.CAP, PhotoPart.UNDERSIDE, PhotoPart.STEM_BASE), PhotoIdentifyOrder.sort(parts) { it })
    }

    @Test
    fun defaultPartsStartCloseUp() {
        assertEquals(PhotoPart.FLOWER_FRUIT, PhotoIdentifyOrder.defaultPart(KingdomFilter.PLANTS, 0))
        assertEquals(PhotoPart.LEAF, PhotoIdentifyOrder.defaultPart(KingdomFilter.PLANTS, 1))
        assertEquals(PhotoPart.WHOLE, PhotoIdentifyOrder.defaultPart(KingdomFilter.PLANTS, 2))
        assertEquals(PhotoPart.CAP, PhotoIdentifyOrder.defaultPart(KingdomFilter.FUNGI, 0))
        assertEquals(PhotoPart.UNDERSIDE, PhotoIdentifyOrder.defaultPart(KingdomFilter.FUNGI, 1))
        assertEquals(PhotoPart.STEM_BASE, PhotoIdentifyOrder.defaultPart(KingdomFilter.FUNGI, 2))
    }
}
