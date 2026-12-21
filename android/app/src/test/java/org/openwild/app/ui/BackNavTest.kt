package org.openwild.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.openwild.app.core.Tier

class BackNavTest {
    private val home = listOf<Screen>(Screen.Home)

    @Test
    fun backFromPacksTabGoesHome() {
        val stack = listOf(Screen.Home, Screen.Packs)
        assertEquals(BackAction.HOME, BackNav.action(stack))
        assertEquals(home, BackNav.after(stack))
    }

    @Test
    fun backFromExploreAndAboutTabsGoesHome() {
        assertEquals(home, BackNav.after(listOf(Screen.Home, Screen.Explore)))
        assertEquals(home, BackNav.after(listOf(Screen.Home, Screen.About)))
    }

    @Test
    fun backFromTabWithNoHomeUnderneathStillGoesHome() {
        assertEquals(home, BackNav.after(listOf(Screen.Packs)))
        assertEquals(home, BackNav.after(listOf(Screen.Explore)))
        assertEquals(home, BackNav.after(listOf(Screen.About)))
    }

    @Test
    fun backFromSubScreenPopsOneLevel() {
        assertEquals(
            listOf(Screen.Home, Screen.Explore),
            BackNav.after(listOf(Screen.Home, Screen.Explore, Screen.Species(3, Tier.LOW))),
        )
        assertEquals(listOf(Screen.Home, Screen.Capture), BackNav.after(listOf(Screen.Home, Screen.Capture, Screen.Results)))
        assertEquals(home, BackNav.after(listOf(Screen.Home, Screen.Capture)))
        assertEquals(listOf(Screen.Home, Screen.About), BackNav.after(listOf(Screen.Home, Screen.About, Screen.Credits)))
    }

    @Test
    fun backOnHomeClosesTheApp() {
        assertEquals(BackAction.EXIT, BackNav.action(home))
        assertNull(BackNav.after(home))
    }

    @Test
    fun backFromPacksWithNoPacksInstalledGoesHome() {
        // After deleting every pack, Packs stays on screen; Back returns to Home (the region picker).
        val stack = listOf(Screen.Home, Screen.Packs)
        assertEquals(BackAction.HOME, BackNav.action(stack, regionPicker = true))
        assertEquals(home, BackNav.after(stack, regionPicker = true))
    }

    @Test
    fun backOnRegionPickerHomeClosesTheApp() {
        assertEquals(BackAction.EXIT, BackNav.action(home, regionPicker = true))
        assertNull(BackNav.after(home, regionPicker = true))
    }

    @Test
    fun backFromOtherTabsWithNoPacksInstalledGoesHome() {
        assertEquals(home, BackNav.after(listOf(Screen.Home, Screen.Explore), regionPicker = true))
        assertEquals(home, BackNav.after(listOf(Screen.Home, Screen.About), regionPicker = true))
    }
}
