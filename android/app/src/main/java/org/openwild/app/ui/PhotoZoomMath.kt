package org.openwild.app.ui

/**
 * Pure zoom and pan bounds math for the full-screen photo viewer.
 * Keeps pan offsets clamped inside the scaled image bounds so the photo
 * never drifts off-screen into empty black space.
 */
object PhotoZoomMath {
    const val MIN_SCALE = 1f
    const val MAX_SCALE = 5f
    const val DOUBLE_TAP_SCALE = 2.5f
    const val ZOOMED_THRESHOLD = 1.05f

    data class ZoomState(
        val scale: Float = MIN_SCALE,
        val offsetX: Float = 0f,
        val offsetY: Float = 0f,
    ) {
        val isZoomed: Boolean get() = scale > ZOOMED_THRESHOLD
    }

    fun clampScale(scale: Float): Float =
        if (scale.isNaN() || scale.isInfinite()) MIN_SCALE else scale.coerceIn(MIN_SCALE, MAX_SCALE)

    fun maxOffset(containerSize: Float, scale: Float): Float {
        if (containerSize <= 0f || scale <= MIN_SCALE) return 0f
        return ((containerSize * (scale - 1f)) / 2f).coerceAtLeast(0f)
    }

    fun clampOffset(
        offsetX: Float,
        offsetY: Float,
        containerWidth: Float,
        containerHeight: Float,
        scale: Float,
    ): Pair<Float, Float> {
        val s = clampScale(scale)
        if (s <= MIN_SCALE) return 0f to 0f
        val maxX = maxOffset(containerWidth, s)
        val maxY = maxOffset(containerHeight, s)
        val cx = if (offsetX.isNaN() || offsetX.isInfinite()) 0f else offsetX.coerceIn(-maxX, maxX)
        val cy = if (offsetY.isNaN() || offsetY.isInfinite()) 0f else offsetY.coerceIn(-maxY, maxY)
        return cx to cy
    }

    fun toggleDoubleTap(current: ZoomState): ZoomState =
        if (current.isZoomed) ZoomState()
        else ZoomState(scale = DOUBLE_TAP_SCALE, offsetX = 0f, offsetY = 0f)

    fun applyGesture(
        current: ZoomState,
        zoomChange: Float,
        panX: Float,
        panY: Float,
        containerWidth: Float,
        containerHeight: Float,
    ): ZoomState {
        val nextScale = clampScale(current.scale * zoomChange)
        val (cx, cy) = clampOffset(
            offsetX = current.offsetX + panX,
            offsetY = current.offsetY + panY,
            containerWidth = containerWidth,
            containerHeight = containerHeight,
            scale = nextScale,
        )
        return ZoomState(scale = nextScale, offsetX = cx, offsetY = cy)
    }
}
