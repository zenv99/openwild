package org.openwild.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotoFirstMatchesTest {
    private data class C(val index: Int, val deadly: Boolean = false)

    private fun ranked(n: Int) = (0 until n).map { C(it) }

    private fun arrange(list: List<C>, photos: Set<Int>, shown: Int = 5, limit: Int = 30) =
        PhotoFirstMatches.arrange(list, { it.index }, { it in photos }, { it.deadly }, shown, limit).map { it.index }

    @Test
    fun nameOnlyTopRanksAreBackfilledWithBestPhotographed() {
        // Old failure: ranks 1-10 were name-only species with no photo; photographed ones sat at 11+.
        val photos = setOf(10, 11, 14, 20)
        val out = arrange(ranked(40), photos)
        assertEquals(listOf(10, 11, 14, 20), out.take(4))
        // Only one photographed species left? The remaining shown places keep the name-only order.
        assertEquals(0, out[4])
        assertTrue(out.take(5).count { it in photos } == 4)
    }

    @Test
    fun photographedOrderIsKeptWhenAlreadyOnTop() {
        val photos = (0 until 40).toSet()
        assertEquals((0 until 30).toList(), arrange(ranked(40), photos))
    }

    @Test
    fun photographedSpeciesAreNeverBehindNameOnlyOnes() {
        val photos = setOf(3, 7, 12, 25, 33)
        val out = arrange(ranked(40), photos)
        val lastPhoto = out.indexOfLast { it in photos }
        val firstNoPhoto = out.indexOfFirst { it !in photos }
        assertTrue(lastPhoto < firstNoPhoto)
        assertEquals(photos.sorted(), out.take(photos.size))
    }

    @Test
    fun deadlyNameOnlyCandidateKeepsItsPlace() {
        val list = ranked(20).map { if (it.index == 0) it.copy(deadly = true) else it }
        val out = arrange(list, setOf(8, 9))
        assertEquals(0, out[0])
        assertEquals(listOf(0, 8, 9), out.take(3))
    }

    @Test
    fun noPhotosAnywhereLeavesOrderUnchanged() {
        assertEquals((0 until 30).toList(), arrange(ranked(40), emptySet()))
    }

    @Test
    fun everyCandidateAppearsOnce() {
        val out = arrange(ranked(25), setOf(6, 19))
        assertEquals(25, out.size)
        assertEquals((0 until 25).toSet(), out.toSet())
    }
}
