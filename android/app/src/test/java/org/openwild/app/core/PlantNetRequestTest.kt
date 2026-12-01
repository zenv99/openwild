package org.openwild.app.core

import org.junit.Assert.assertEquals
import org.junit.Test

class PlantNetRequestTest {
    @Test
    fun typedKeyWinsOverABuildSecret() {
        assertEquals("typed-key", PlantNetRequest.resolveKey(" typed-key ", "build-secret"))
        assertEquals("build-secret", PlantNetRequest.resolveKey("  ", "build-secret"))
        assertEquals("", PlantNetRequest.resolveKey("", ""))
    }

    @Test
    fun organsMatchThePhotoThePersonTagged() {
        assertEquals("leaf", PlantNetRequest.organ("LEAF"))
        assertEquals("flower", PlantNetRequest.organ("FLOWER_FRUIT"))
        assertEquals("bark", PlantNetRequest.organ("BARK"))
        assertEquals("auto", PlantNetRequest.organ("WHOLE"))
        assertEquals("auto", PlantNetRequest.organ("CAP"))
        assertEquals("auto", PlantNetRequest.organ("UNDERSIDE"))
    }

    @Test
    fun onlyHttpsPlantNetImageUrlsAreUsed() {
        assertEquals(true, PlantNetRequest.isAllowedImageUrl("https://bs.plantnet.org/image/m/abc.jpg"))
        assertEquals(true, PlantNetRequest.isAllowedImageUrl("https://plantnet.org/foo.jpg"))
        assertEquals(false, PlantNetRequest.isAllowedImageUrl("http://bs.plantnet.org/image/m/abc.jpg"))
        assertEquals(false, PlantNetRequest.isAllowedImageUrl("https://evil.example/plantnet.org/x.jpg"))
        assertEquals(false, PlantNetRequest.isAllowedImageUrl("https://example.com/photo.jpg"))
        assertEquals(false, PlantNetRequest.isAllowedImageUrl("not a url"))
    }
}
