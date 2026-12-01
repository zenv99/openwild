package org.openwild.app.ui

/**
 * Hook for "None of these match" on an online-ID result.
 *
 * When Report a sighting is added, set [open] so the button starts that flow with the user's photos.
 * Until then the button still appears and [open] stays null.
 */
object ReportSightingHook {
    @Volatile
    var open: ((photos: List<Photo>) -> Unit)? = null

    fun openIfPresent(photos: List<Photo>): Boolean {
        val handler = open ?: return false
        handler(photos)
        return true
    }
}
