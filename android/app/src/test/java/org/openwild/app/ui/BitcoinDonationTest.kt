package org.openwild.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class BitcoinDonationTest {
    @Test
    fun displayedAddressEqualsTheConstantExactly() {
        val expected = "bc1qgj3ce8qeq22s37py9s6m2ksjpz9v3zhls5re3a"
        val shown = BitcoinDonation.displayedAddress()
        assertEquals(expected, BitcoinDonation.ADDRESS)
        assertEquals(BitcoinDonation.ADDRESS, shown)
        assertEquals(expected.length, shown.length)
        for (i in expected.indices) {
            assertEquals("character at $i", expected[i], shown[i])
        }
        assertEquals("bitcoin:$expected", BitcoinDonation.qrPayload())
        assertTrue(BitcoinDonation.qrPayload().endsWith(shown))
    }

    @Test
    fun displayedMoneroAddressEqualsTheConstantExactly() {
        val expected = "42yot1mtHB1hj4763eugvF4iTFHDhc6F4M7BAHWiuRgtWEaZaqoR48YGHsTQPoVckH7SkaM1KupXaPcUXu32NaHzDUEnAzq"
        val shown = MoneroDonation.displayedAddress()
        assertEquals(expected, MoneroDonation.ADDRESS)
        assertEquals(MoneroDonation.ADDRESS, shown)
        assertEquals(expected.length, shown.length)
        for (i in expected.indices) {
            assertEquals("character at $i", expected[i], shown[i])
        }
        assertFalse(shown == BitcoinDonation.displayedAddress())
        assertEquals("monero:$expected", MoneroDonation.qrPayload())
        assertTrue(MoneroDonation.qrPayload().endsWith(shown))
    }

    @Test
    fun lightningTipIsRemoved() {
        val root = repoRoot()
        val files = listOf(
            "android/app/src/main/AndroidManifest.xml",
            "android/app/build.gradle.kts",
            "android/app/src/main/java/org/openwild/app/ui/Contribute.kt",
            "android/app/src/main/java/org/openwild/app/ui/screens/AboutScreen.kt",
            "android/app/src/main/java/org/openwild/app/ui/screens/BitcoinDonateSection.kt",
            "android/app/src/main/res/values/strings.xml",
        )
        for (f in files) {
            val text = File(root, f).readText().lowercase()
            assertFalse("$f still mentions Lightning", text.contains("lightning"))
        }
        assertFalse(File(root, "android/app/src/main/java/org/openwild/app/ui/Lightning.kt").exists())
    }

    @Test
    fun aboutScreenAndReadmeShowThatSameAddress() {
        val root = repoRoot()
        val about = File(root, "android/app/src/main/java/org/openwild/app/ui/screens/AboutScreen.kt").readText()
        val section = File(root, "android/app/src/main/java/org/openwild/app/ui/screens/BitcoinDonateSection.kt").readText()
        val readme = File(root, "README.md").readText()
        val funding = File(root, ".github/FUNDING.yml").readText()
        val bitcoin = BitcoinDonation.displayedAddress()
        val monero = MoneroDonation.displayedAddress()

        assertTrue(about.contains("BitcoinDonateSection()"))
        assertTrue(section.contains("BitcoinDonation.displayedAddress()"))
        assertTrue(section.contains("MoneroDonation.displayedAddress()"))
        assertTrue(section.contains("BitcoinDonation.qrPayload()"))
        assertTrue(section.contains("MoneroDonation.qrPayload()"))
        assertTrue(section.contains("FontFamily.Monospace"))
        assertTrue(section.contains("SelectionContainer"))
        assertFalse(about.contains(bitcoin))
        assertFalse(section.contains(bitcoin))
        assertFalse(about.contains(monero))
        assertFalse(section.contains(monero))
        assertTrue(readme.contains("## Support the project"))
        assertTrue(readme.contains("```\n$bitcoin\n```"))
        assertTrue(readme.contains("```\n$monero\n```"))
        assertTrue(funding.contains("https://github.com/zenv99/openwild#support-the-project"))
        assertTrue(readme.contains("#support-the-project") || readme.contains("## Support the project"))
    }

    private fun repoRoot(): File {
        var dir = File("").absoluteFile
        repeat(8) {
            if (File(dir, "README.md").isFile && File(dir, "android").isDirectory) return dir
            dir = dir.parentFile ?: error("repo root not found from ${File("").absolutePath}")
        }
        error("repo root not found from ${File("").absolutePath}")
    }
}
