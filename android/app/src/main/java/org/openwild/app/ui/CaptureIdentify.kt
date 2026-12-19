package org.openwild.app.ui

/**
 * Capture screen rules: one photo is enough to identify. More photos (up to the maximum) are
 * optional and only help accuracy; nothing waits for a fixed number of photos.
 */
object CaptureIdentify {
    const val MAX_PHOTOS = AppViewModel.MAX_PHOTOS

    /** Identify is offered as soon as there is at least one photo. */
    fun canIdentify(photoCount: Int, busy: Boolean = false): Boolean = photoCount >= 1 && !busy

    /** The big Identify button appears once the first photo is taken or picked. */
    fun showIdentifyButton(photoCount: Int): Boolean = photoCount >= 1

    /** More photos can still be added, up to the maximum. */
    fun canAddPhoto(photoCount: Int): Boolean = photoCount < MAX_PHOTOS

    /** Show the "add more angles (optional)" hint while there is room for another photo. */
    fun showOptionalMoreHint(photoCount: Int): Boolean = photoCount >= 1 && canAddPhoto(photoCount)
}
