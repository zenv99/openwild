package org.openwild.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.openwild.app.core.OutboxPolicy.Next

class OutboxPolicyTest {
    @Test fun noConnectionAlwaysRetriesAndNeverUsesAttempts() {
        assertEquals(Next.RETRY, OutboxPolicy.next(OnlineFailure.NO_CONNECTION, 100))
        assertFalse(OutboxPolicy.countsAsAttempt(OnlineFailure.NO_CONNECTION))
    }

    @Test fun busyAndTimeoutsRetryUntilTheLimit() {
        for (f in listOf(OnlineFailure.BUSY, OnlineFailure.TIMED_OUT, OnlineFailure.FAILED)) {
            assertEquals(Next.RETRY, OutboxPolicy.next(f, 0))
            assertEquals(Next.RETRY, OutboxPolicy.next(f, OutboxPolicy.MAX_ATTEMPTS - 2))
            assertEquals(Next.PARK, OutboxPolicy.next(f, OutboxPolicy.MAX_ATTEMPTS - 1))
            assertTrue(OutboxPolicy.countsAsAttempt(f))
        }
    }

    @Test fun refusedUploadsStopRetryingButAreKept() {
        for (f in listOf(OnlineFailure.NO_KEY, OnlineFailure.NOT_RECOGNIZED, OnlineFailure.NOT_SET_UP)) {
            assertEquals(Next.PARK, OutboxPolicy.next(f, 0))
        }
    }
}
