package org.openwild.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.openwild.app.core.Tier

class BackNavTest {
    private val home = listOf(Screen.Home)

    @Test
    fun startupDefaultsToHomeEvenWithNoPacksInstalled() {
        val initial = UiState()
        assertNull(initial.activeRegionName)
        assertTrue(initial.installed.isEmpty())
        assertEquals(home, initial.stack)
        assertEquals(Screen.Home, initial.screen)
        assertFalse(BackNav.canGoBack(initial.stack))
    }

    @Test
    fun emptyStackFallsBackToHomeWithoutCrashing() {
        val empty = UiState(stack = emptyList())
        assertEquals(Screen.Home, empty.screen)
        assertEquals(BackAction.EXIT, BackNav.action(empty.stack))
        assertFalse(BackNav.canGoBack(empty.stack))
        assertNull(BackNav.after(empty.stack))
    }

    @Test
    fun backFromPacksReturnsToHome() {
        val stack = listOf(Screen.Home, Screen.Packs)
        assertEquals(BackAction.HOME, BackNav.action(stack))
        assertTrue(BackNav.canGoBack(stack))
        assertEquals(home, BackNav.after(stack))
    }

    @Test
    fun backFromPacksAloneReturnsToHome() {
        val stack = listOf(Screen.Packs)
        assertEquals(BackAction.HOME, BackNav.action(stack))
        assertTrue(BackNav.canGoBack(stack))
        assertEquals(home, BackNav.after(stack))
    }

    @Test
    fun backFromExploreAndAboutReturnsToHome() {
        assertEquals(home, BackNav.after(listOf(Screen.Home, Screen.Explore)))
        assertEquals(home, BackNav.after(listOf(Screen.Home, Screen.About)))
    }

    @Test
    fun backFromSubScreenPopsToParent() {
        val speciesFromExplore = listOf(Screen.Home, Screen.Explore, Screen.Species(3, Tier.LOW))
        assertEquals(BackAction.POP, BackNav.action(speciesFromExplore))
        assertTrue(BackNav.canGoBack(speciesFromExplore))
        val afterSpecies = BackNav.after(speciesFromExplore)!!
        assertEquals(listOf(Screen.Home, Screen.Explore), afterSpecies)
        assertEquals(home, BackNav.after(afterSpecies))

        assertEquals(home, BackNav.after(listOf(Screen.Home, Screen.Capture)))
        assertEquals(listOf(Screen.Home, Screen.Capture), BackNav.after(listOf(Screen.Home, Screen.Capture, Screen.Results)))
        assertEquals(listOf(Screen.Home, Screen.About), BackNav.after(listOf(Screen.Home, Screen.About, Screen.Credits)))
        assertEquals(home, BackNav.after(listOf(Screen.Home, Screen.Survival)))
        assertEquals(
            listOf(Screen.Home, Screen.Capture, Screen.Results),
            BackNav.after(listOf(Screen.Home, Screen.Capture, Screen.Results, Screen.Matches(0))),
        )
        assertEquals(
            listOf(Screen.Home, Screen.Explore, Screen.Species(3, Tier.LOW)),
            BackNav.after(listOf(Screen.Home, Screen.Explore, Screen.Species(3, Tier.LOW), Screen.AddPhotos(3))),
        )
    }

    @Test
    fun backOnHomeClosesTheApp() {
        assertEquals(BackAction.EXIT, BackNav.action(home))
        assertFalse(BackNav.canGoBack(home))
        assertNull(BackNav.after(home))
    }

    @Test
    fun fullRoundTripHomeToPacksAndBackNeverExitsUntilHome() {
        var stack: List<Screen> = listOf(Screen.Home)
        // Navigate to Packs tab
        stack = listOf(Screen.Home, Screen.Packs)
        assertTrue(BackNav.canGoBack(stack))
        // Press Back from Packs -> lands on Home
        stack = BackNav.after(stack)!!
        assertEquals(home, stack)
        assertEquals(Screen.Home, UiState(stack = stack, activeRegionName = null).screen)
        // Now on Home -> Back exits
        assertFalse(BackNav.canGoBack(stack))
        assertNull(BackNav.after(stack))
    }
}
