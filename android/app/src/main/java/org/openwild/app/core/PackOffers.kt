package org.openwild.app.core

/**
 * Whether the home screen may offer a download for a region pack that is already on the phone.
 *
 * Pack versions are dates, and an "essentials" download is numbered one below the full set built
 * with it (for example essentials 2026122121, full 2026122122). The home screen compared an
 * installed essentials pack with the full version, so it always decided something was missing and
 * asked for the full set (about 1.4 GB for Indonesia). Every pack rebuild raised the version again,
 * so "Not now" did not stick. Only a newer download of the same kind is a real update. The full set
 * for an essentials install stays available in the Packs tab, where the person chooses it.
 */
object PackOffers {
    /**
     * The version to record when the person taps "Not now" on the home update offer,
     * or null when there is nothing to offer.
     *
     * @param installedVersion version of the pack on the phone.
     * @param light true when the installed pack is the essentials download.
     * @param remoteVersion version of the full download in the index.
     * @param remoteEssentialsVersion version of the essentials download in the index, if the region has one.
     * @param dismissedUpdate highest update version the person dismissed with "Not now".
     * @param updateReminders the "update reminders" switch.
     */
    fun homeUpdate(
        installedVersion: Int,
        light: Boolean,
        remoteVersion: Int,
        remoteEssentialsVersion: Int?,
        dismissedUpdate: Int,
        updateReminders: Boolean,
    ): Int? {
        if (!updateReminders) return null
        val newest = sameKindVersion(light, remoteVersion, remoteEssentialsVersion)
        if (newest <= installedVersion || dismissedUpdate >= newest) return null
        return newest
    }

    /** True when the index has a newer download of the same kind as the installed pack. */
    fun hasSameKindUpdate(
        installedVersion: Int,
        light: Boolean,
        remoteVersion: Int,
        remoteEssentialsVersion: Int?,
    ): Boolean = sameKindVersion(light, remoteVersion, remoteEssentialsVersion) > installedVersion

    private fun sameKindVersion(light: Boolean, remoteVersion: Int, remoteEssentialsVersion: Int?): Int =
        if (light && remoteEssentialsVersion != null) remoteEssentialsVersion else remoteVersion
}
