package org.openwild.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class OnlineUnlockTest {
    private class MemoryStore(var value: String? = null) : UnlockStore {
        override fun readToken(): String? = value
        override fun writeToken(token: String?) { value = token }
    }

    private val sampleToken = "OW1.eyJ2IjoxLCJpZCI6IjAxMjM0NTY3ODlhYmNkZWYiLCJ0Ijoib25saW5lX3NlYXJjaF9iZXRhIn0.AbCdEfGhIjKlMnOpQrStUvWxYz0123456789_-AA"

    @Test fun unpaidUserIsBlockedFromOnlineSearch() {
        val gate = OnlineSearchGate(MemoryStore())
        assertFalse(gate.isUnlocked)
        assertNull(gate.token)
        try {
            gate.requireToken()
            fail("expected PAYMENT_REQUIRED")
        } catch (e: OnlineException) {
            assertEquals(OnlineFailure.PAYMENT_REQUIRED, e.failure)
        }
        try {
            gate.headersForOnlineSearch()
            fail("expected PAYMENT_REQUIRED")
        } catch (e: OnlineException) {
            assertEquals(OnlineFailure.PAYMENT_REQUIRED, e.failure)
        }
    }

    @Test fun validTokenUnlocksAndPersistsAcrossGateInstances() {
        val store = MemoryStore()
        val gate1 = OnlineSearchGate(store)
        assertTrue(gate1.saveToken(sampleToken))
        assertTrue(gate1.isUnlocked)
        assertEquals(sampleToken, gate1.requireToken())
        assertEquals(mapOf(OnlineUnlock.HEADER_NAME to sampleToken), gate1.headersForOnlineSearch())

        // Re-instantiate with the same backing store to verify persistence
        val gate2 = OnlineSearchGate(store)
        assertTrue(gate2.isUnlocked)
        assertEquals(sampleToken, gate2.token)

        gate2.clear()
        assertFalse(gate2.isUnlocked)
        assertNull(gate2.token)
    }

    @Test fun malformedAndTamperedStringsAreRejected() {
        val gate = OnlineSearchGate(MemoryStore())
        val badInputs = listOf(
            "",
            "   ",
            "not-a-token",
            "OW2.abcdef1234.abcdef1234",
            "OW1.short.sig",
            "OW1.payloadOnly",
            "OW1.has spaces.abcdef1234",
            "OW1.validpayload123.sig.extra",
        )
        for (bad in badInputs) {
            assertFalse("should reject: $bad", OnlineUnlock.isWellFormedToken(bad))
            assertNull("should not extract: $bad", OnlineUnlock.extractToken(bad))
            assertFalse("should not save: $bad", gate.saveToken(bad))
        }
        assertFalse(gate.isUnlocked)
    }

    @Test fun deepLinkAndPastedUrlsExtractTokenCleanly() {
        val deepLink = "openwild://unlock?token=$sampleToken"
        assertEquals(sampleToken, OnlineUnlock.tokenFromDeepLink(deepLink))
        assertEquals(sampleToken, OnlineUnlock.extractToken("  $deepLink  "))

        val withExtraParams = "openwild://unlock?source=stripe&token=$sampleToken#done"
        assertEquals(sampleToken, OnlineUnlock.tokenFromDeepLink(withExtraParams))

        // Non-openwild scheme rejected by tokenFromDeepLink
        assertNull(OnlineUnlock.tokenFromDeepLink("https://evil.example/unlock?token=$sampleToken"))
    }

    @Test fun http402MapsToPaymentRequired() {
        assertEquals(OnlineFailure.PAYMENT_REQUIRED, OnlineFailure.fromHttp(402))
        assertEquals(OnlineFailure.PAYMENT_REQUIRED, OnlineFailure.fromThrowable(OnlineException(OnlineFailure.PAYMENT_REQUIRED)))
    }

    @Test fun offlineFeaturesRemainCompletelyUngated() {
        // Offline consensus, kingdom filter, and outbox policy operate independently of OnlineSearchGate.
        val gate = OnlineSearchGate(MemoryStore())
        assertFalse(gate.isUnlocked)

        val offlineOnly = OnlineConsensus.merge(
            listOf(
                OnlineConsensus.SourceAnswer(
                    source = "device",
                    family = OnlineConsensus.Family.OPENWILD,
                    picks = listOf(OnlineConsensus.Pick("Ficus benjamina", "Weeping fig", 0.91)),
                    minTopScore = 0.3,
                ),
            ),
        )
        assertEquals("Ficus benjamina", offlineOnly.ranked.first().scientific)
        assertEquals(KingdomFilter.ANY, KingdomFilter.valueOf("ANY"))
    }
}
