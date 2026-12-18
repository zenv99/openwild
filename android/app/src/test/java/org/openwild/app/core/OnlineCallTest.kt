package org.openwild.app.core

import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class OnlineCallTest {
    @Test fun httpCodesBecomeClearReasons() {
        assertEquals(null, OnlineFailure.fromHttp(200))
        assertEquals(OnlineFailure.NO_KEY, OnlineFailure.fromHttp(401))
        assertEquals(OnlineFailure.PAYMENT_REQUIRED, OnlineFailure.fromHttp(402))
        assertEquals(OnlineFailure.NOT_RECOGNIZED, OnlineFailure.fromHttp(404))
        assertEquals(OnlineFailure.BUSY, OnlineFailure.fromHttp(429))
        assertEquals(OnlineFailure.BUSY, OnlineFailure.fromHttp(503))
        assertEquals(OnlineFailure.FAILED, OnlineFailure.fromHttp(500))
    }

    @Test fun exceptionsBecomeClearReasons() {
        assertEquals(OnlineFailure.TIMED_OUT, OnlineFailure.fromThrowable(SocketTimeoutException()))
        assertEquals(OnlineFailure.NO_CONNECTION, OnlineFailure.fromThrowable(UnknownHostException()))
        assertEquals(OnlineFailure.BUSY, OnlineFailure.fromThrowable(OnlineException(OnlineFailure.BUSY)))
    }

    @Test fun budgetsAreShort() {
        assertEquals(10_000, OnlineBudget.CONNECT_MS)
        assertTrue(OnlineBudget.PLANTNET_TOTAL_MS <= 30_000)
        assertTrue(OnlineBudget.DEEP_WAIT_MS < 25 * 60_000L)
        assertEquals(1280, OnlineBudget.UPLOAD_MAX_SIDE)
    }

    @Test fun stuckCallTimesOutAndClosesTheConnection() = runBlocking {
        val closed = CountDownLatch(1)
        val started = System.nanoTime()
        try {
            blockingOnline(200) { abort ->
                abort.register { closed.countDown() }
                closed.await(5, TimeUnit.SECONDS)   // a socket that never answers until closed
                "late"
            }
            fail("should time out")
        } catch (e: TimeoutCancellationException) {
            assertEquals(OnlineFailure.TIMED_OUT, OnlineFailure.fromThrowable(e))
        }
        assertTrue(closed.await(1, TimeUnit.SECONDS))
        assertTrue((System.nanoTime() - started) / 1_000_000 < 2_000)
    }

    @Test fun cancelClosesTheConnection() = runBlocking {
        val closed = CountDownLatch(1)
        val job = async {
            runCatching { blockingOnline(10_000) { abort -> abort.register { closed.countDown() }; closed.await(5, TimeUnit.SECONDS) } }
        }
        delay(100)
        job.cancel()
        assertTrue(closed.await(1, TimeUnit.SECONDS))
    }

    @Test fun fastCallReturnsItsAnswer() = runBlocking {
        assertEquals(42, blockingOnline(1_000) { 42 })
    }

    @Test fun abortFiredBeforeRegisterStillCloses() {
        val a = Abort()
        a.fire()
        var closed = false
        a.register { closed = true }
        assertTrue(closed)
    }
}
