package org.openwild.app.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout
import java.io.IOException
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Time limits for every online identification source. Each source has its own; none waits on another. */
object OnlineBudget {
    const val CONNECT_MS = 10_000
    const val READ_MS = 30_000
    /** Pl@ntNet answers in seconds; give up on it after this, from tap to answer. */
    const val PLANTNET_TOTAL_MS = 30_000L
    /** Uploading the photos for the OpenWild deep check. */
    const val DEEP_UPLOAD_MS = 60_000L
    /** Waiting for the OpenWild deep check to answer, after the upload. */
    const val DEEP_WAIT_MS = 10 * 60_000L
    const val DEEP_FIRST_POLL_MS = 15_000L
    const val DEEP_POLL_MS = 10_000L
    const val DEEP_POLL_CALL_MS = 15_000L
    /** Polls that fail in a row before the deep check is reported unavailable. */
    const val DEEP_POLL_FAILURES = 3
    /** Photos sent online are at most this many pixels on the long side. */
    const val UPLOAD_MAX_SIDE = 1280
}

/** Why an online source gave no answer, in words a person can act on. */
enum class OnlineFailure {
    NO_CONNECTION, TIMED_OUT, BUSY, NO_KEY, PAYMENT_REQUIRED, NOT_RECOGNIZED, NOT_SET_UP, FAILED;

    companion object {
        fun fromHttp(code: Int): OnlineFailure? = when (code) {
            in 200..299 -> null
            401, 403 -> NO_KEY
            402 -> PAYMENT_REQUIRED
            404 -> NOT_RECOGNIZED
            408 -> TIMED_OUT
            429, 502, 503, 504 -> BUSY
            else -> FAILED
        }

        fun fromThrowable(t: Throwable): OnlineFailure = when (t) {
            is OnlineException -> t.failure
            is TimeoutCancellationException, is SocketTimeoutException -> TIMED_OUT
            is UnknownHostException, is ConnectException, is NoRouteToHostException -> NO_CONNECTION
            is SSLException -> NO_CONNECTION
            is InterruptedIOException -> TIMED_OUT
            is IOException -> NO_CONNECTION
            else -> FAILED
        }
    }
}

class OnlineException(val failure: OnlineFailure, message: String = failure.name) : IOException(message)

/**
 * Lets a coroutine stop a blocking network call: the network code registers how to abort (close the
 * connection), and [fire] runs it. Firing before registration aborts as soon as it registers.
 */
class Abort {
    private var action: (() -> Unit)? = null
    @Volatile var fired = false
        private set

    @Synchronized fun register(onAbort: () -> Unit) {
        action = onAbort
        if (fired) runCatching(onAbort)
    }

    @Synchronized fun fire() {
        fired = true
        action?.let { runCatching(it) }
    }
}

/**
 * Runs a blocking network [block] off the main thread with a hard [timeoutMs] for the whole call
 * (connect, upload and answer together). On timeout or cancel the connection is closed through [abort],
 * so a stuck socket can never keep the screen waiting.
 */
suspend fun <T> blockingOnline(timeoutMs: Long, abort: Abort = Abort(), block: (Abort) -> T): T =
    withTimeout(timeoutMs) {
        suspendCancellableCoroutine { cont ->
            cont.invokeOnCancellation { abort.fire() }
            Dispatchers.IO.asExecutor().execute {
                val r = runCatching { block(abort) }
                if (cont.isActive) {
                    r.fold({ cont.resume(it) }, { cont.resumeWithException(it) })
                }
            }
        }
    }
