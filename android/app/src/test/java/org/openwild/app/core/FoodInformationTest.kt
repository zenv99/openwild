package org.openwild.app.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class FoodInformationTest {
    private fun screen(): String {
        val relative = "app/src/main/java/org/openwild/app/ui/screens/SpeciesScreen.kt"
        val candidates = listOf(
            File(relative),
            File("src/main/java/org/openwild/app/ui/screens/SpeciesScreen.kt"),
            File("../android", relative),
            File("android", relative),
        )
        return candidates.first { it.isFile }.readText()
    }

    @Test
    fun speciesPageAlwaysShowsFoodInformationAfterHarms() {
        val text = screen()
        val lines = text.lines()
        val benefits = lines.indexOf("        content?.benefits?.let { b ->")
        val feeling = lines.indexOf("        content?.feeling?.let { f ->")
        assertTrue("Benefits must always be shown", benefits >= 0)
        assertTrue("Taste, effects and risks must always be shown", feeling >= 0)
        val harms = text.indexOf("SectionCard(stringResource(R.string.harms)")
        val lookalikes = text.indexOf("// 1. Deadly / toxic lookalikes first.")
        assertTrue(lookalikes >= 0 && harms > lookalikes)
        assertTrue(harms < text.indexOf("        content?.benefits?.let { b ->"))
        assertTrue(text.contains("PartsCard(content)"))
        assertTrue(text.contains("if (r.note.isNotBlank()) Text(r.note"))
        assertFalse(text.contains("showBenefits") || text.contains("showFeeling") || text.contains("showFood"))
        assertTrue(text.contains("Footer()"))
    }
}
