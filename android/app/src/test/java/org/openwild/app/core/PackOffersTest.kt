package org.openwild.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PackOffersTest {
    // Indonesia index on 22 Dec 2026: full 2026122122, essentials 2026122121.
    private val full = 2026122122
    private val essentials = 2026122121

    private fun home(
        installed: Int,
        light: Boolean,
        remote: Int = full,
        remoteEssentials: Int? = essentials,
        dismissed: Int = 0,
        reminders: Boolean = true,
    ) = PackOffers.homeUpdate(installed, light, remote, remoteEssentials, dismissed, reminders)

    @Test
    fun currentEssentialsInstallIsNotAskedToDownloadTheFullSet() {
        assertNull(home(installed = essentials, light = true))
    }

    @Test
    fun essentialsInstallFromBeforeAPackRebuildGetsSameKindUpdateOnly() {
        // Downloaded essentials 2026122102 in the previous app version; index later moved to 2026122121.
        assertEquals(essentials, home(installed = 2026122102, light = true))
    }

    @Test
    fun notNowOnAnEssentialsUpdateSticksAcrossPackRebuilds() {
        assertNull(home(installed = 2026122102, light = true, dismissed = essentials))
        // A later rebuild (essentials 2026122205) is a new update and may be offered again.
        assertEquals(2026122205, home(installed = 2026122102, light = true, remote = 2026122206, remoteEssentials = 2026122205, dismissed = essentials))
    }

    @Test
    fun fullInstallOnlyOfferedWhenTheFullDownloadIsNewer() {
        assertNull(home(installed = full, light = false))
        assertNull(home(installed = full + 1, light = false))
        assertEquals(full, home(installed = 2026122103, light = false))
    }

    @Test
    fun updateRemindersOffMeansNoHomeOffer() {
        assertNull(home(installed = 2026122103, light = false, reminders = false))
        assertNull(home(installed = 2026122102, light = true, reminders = false))
    }

    @Test
    fun regionWithoutEssentialsComparesFullVersions() {
        assertNull(home(installed = 5, light = true, remote = 5, remoteEssentials = null))
        assertEquals(6, home(installed = 5, light = true, remote = 6, remoteEssentials = null))
    }

    @Test
    fun updateAllCountIgnoresFullVersionForEssentialsInstalls() {
        assertFalse(PackOffers.hasSameKindUpdate(essentials, light = true, remoteVersion = full, remoteEssentialsVersion = essentials))
        assertTrue(PackOffers.hasSameKindUpdate(2026122102, light = true, remoteVersion = full, remoteEssentialsVersion = essentials))
        assertTrue(PackOffers.hasSameKindUpdate(2026122103, light = false, remoteVersion = full, remoteEssentialsVersion = essentials))
        assertFalse(PackOffers.hasSameKindUpdate(full, light = false, remoteVersion = full, remoteEssentialsVersion = essentials))
    }
}
