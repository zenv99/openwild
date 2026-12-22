package org.openwild.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotoZoomMathTest {
    @Test
    fun clampScaleRespectsMinAndMaxBounds() {
        assertEquals(1f, PhotoZoomMath.clampScale(0.2f), 0.0001f)
        assertEquals(1f, PhotoZoomMath.clampScale(Float.NaN), 0.0001f)
        assertEquals(2.5f, PhotoZoomMath.clampScale(2.5f), 0.0001f)
        assertEquals(5f, PhotoZoomMath.clampScale(12f), 0.0001f)
    }

    @Test
    fun offsetResetsToZeroAtDefaultScale() {
        val (x, y) = PhotoZoomMath.clampOffset(120f, -80f, 1000f, 800f, 1f)
        assertEquals(0f, x, 0.0001f)
        assertEquals(0f, y, 0.0001f)
    }

    @Test
    fun offsetClampsToScaledContainerEdges() {
        // At 3x zoom on 1000x800, maxX = 1000, maxY = 800.
        val (x1, y1) = PhotoZoomMath.clampOffset(1500f, -1200f, 1000f, 800f, 3f)
        assertEquals(1000f, x1, 0.0001f)
        assertEquals(-800f, y1, 0.0001f)

        val (x2, y2) = PhotoZoomMath.clampOffset(250f, -150f, 1000f, 800f, 3f)
        assertEquals(250f, x2, 0.0001f)
        assertEquals(-150f, y2, 0.0001f)
    }

    @Test
    fun doubleTapTogglesBetweenDefaultAndZoomed() {
        val zoomed = PhotoZoomMath.toggleDoubleTap(PhotoZoomMath.ZoomState())
        assertEquals(PhotoZoomMath.DOUBLE_TAP_SCALE, zoomed.scale, 0.0001f)
        assertEquals(0f, zoomed.offsetX, 0.0001f)
        assertEquals(0f, zoomed.offsetY, 0.0001f)
        assertTrue(zoomed.isZoomed)

        val reset = PhotoZoomMath.toggleDoubleTap(PhotoZoomMath.ZoomState(scale = 2.5f, offsetX = 120f, offsetY = -40f))
        assertEquals(1f, reset.scale, 0.0001f)
        assertEquals(0f, reset.offsetX, 0.0001f)
        assertEquals(0f, reset.offsetY, 0.0001f)
        assertFalse(reset.isZoomed)
    }

    @Test
    fun applyGestureZoomsAndClampsPan() {
        val start = PhotoZoomMath.ZoomState()
        val afterZoom = PhotoZoomMath.applyGesture(start, zoomChange = 2f, panX = 900f, panY = -900f, containerWidth = 1000f, containerHeight = 600f)
        assertEquals(2f, afterZoom.scale, 0.0001f)
        assertEquals(500f, afterZoom.offsetX, 0.0001f)
        assertEquals(-300f, afterZoom.offsetY, 0.0001f)

        val backToOne = PhotoZoomMath.applyGesture(afterZoom, zoomChange = 0.2f, panX = 50f, panY = 50f, containerWidth = 1000f, containerHeight = 600f)
        assertEquals(1f, backToOne.scale, 0.0001f)
        assertEquals(0f, backToOne.offsetX, 0.0001f)
        assertEquals(0f, backToOne.offsetY, 0.0001f)
    }
}
