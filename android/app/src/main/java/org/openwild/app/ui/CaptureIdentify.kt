package org.openwild.app.ui

/**
 * Capture screen rules: one photo is enough to identify. The user can add as many photos as they take;
 * extra photos are optional and only help accuracy. Nothing waits for a fixed number of photos.
 */
object CaptureIdentify {
    /**
     * Silent memory ceiling only (photos are kept at about 640 px). Never shown or mentioned in the UI.
     */
    const val MAX_PHOTOS = 30

    /** Identify is offered as soon as there is at least one photo. */
    fun canIdentify(photoCount: Int, busy: Boolean = false): Boolean = photoCount >= 1 && !busy

    /** The big Identify button appears once the first photo is taken or picked. */
    fun showIdentifyButton(photoCount: Int): Boolean = photoCount >= 1

    /** More photos can still be added, up to the silent memory ceiling. */
    fun canAddPhoto(photoCount: Int): Boolean = photoCount < MAX_PHOTOS

    /** Show the "add more angles (optional)" hint while there is room for another photo. */
    fun showOptionalMoreHint(photoCount: Int): Boolean = photoCount >= 1 && canAddPhoto(photoCount)
}
