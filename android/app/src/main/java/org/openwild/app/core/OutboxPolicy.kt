package org.openwild.app.core

/**
 * What to do with a queued submission after a failed send. Pure, so it is unit-tested.
 * Having no connection never uses up attempts (the queue only runs when the phone is online anyway).
 */
object OutboxPolicy {
    const val MAX_ATTEMPTS = 8

    enum class Next { RETRY, PARK }

    /** [attempts] counts earlier failures that were not "no connection". Parked items wait for "Send now". */
    fun next(failure: OnlineFailure, attempts: Int): Next = when (failure) {
        OnlineFailure.NO_CONNECTION -> Next.RETRY
        OnlineFailure.NO_KEY, OnlineFailure.NOT_RECOGNIZED, OnlineFailure.NOT_SET_UP -> Next.PARK
        else -> if (attempts + 1 >= MAX_ATTEMPTS) Next.PARK else Next.RETRY
    }

    fun countsAsAttempt(failure: OnlineFailure): Boolean = failure != OnlineFailure.NO_CONNECTION
}
