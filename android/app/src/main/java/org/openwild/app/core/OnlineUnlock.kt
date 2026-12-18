package org.openwild.app.core

import java.net.URLDecoder

/**
 * Paid unlock rules for OpenWild's online search ($4.99 beta).
 *
 * Offline OpenWild (all region packs, on-device photo ID, survival guide, safety info) is never gated here.
 * Only online search requests require a valid signed unlock token (OW1.<payload>.<sig>) issued by the relay
 * after a $4.99 one-time checkout.
 */
object OnlineUnlock {
    const val TOKEN_PREFIX = "OW1"
    const val BETA_PRICE_USD = "$4.99"
    const val HEADER_NAME = "X-Unlock-Token"
    const val DEEP_LINK_SCHEME = "openwild"
    const val DEEP_LINK_HOST = "unlock"

    private val PART_RE = Regex("^[A-Za-z0-9_-]{8,256}$")

    /** Returns true if [token] has the exact OW1.<payload>.<sig> structure. Cryptographic verification happens on the relay. */
    fun isWellFormedToken(token: String?): Boolean {
        if (token.isNullOrBlank()) return false
        val t = token.trim()
        if (t.length < 20 || t.length > 512) return false
        val parts = t.split('.')
        if (parts.size != 3 || parts[0] != TOKEN_PREFIX) return false
        return PART_RE.matches(parts[1]) && PART_RE.matches(parts[2])
    }

    /**
     * Extracts a well-formed unlock token from either a raw pasted code or an `openwild://unlock?token=...` link.
     * Returns null if the input does not contain a valid token format.
     */
    fun extractToken(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val trimmed = raw.trim()
        if (isWellFormedToken(trimmed)) return trimmed

        // Support openwild://unlock?token=... or pasted https://.../v1/unlock/success?... links
        val queryIdx = trimmed.indexOf('?')
        if (queryIdx >= 0 && queryIdx + 1 < trimmed.length) {
            val query = trimmed.substring(queryIdx + 1).substringBefore('#')
            for (pair in query.split('&')) {
                val eq = pair.indexOf('=')
                if (eq <= 0) continue
                val k = pair.substring(0, eq)
                if (k == "token") {
                    val v = runCatching { URLDecoder.decode(pair.substring(eq + 1), "UTF-8") }.getOrNull()?.trim()
                    if (isWellFormedToken(v)) return v
                }
            }
        }
        return null
    }

    /** True if [uri] is an `openwild://unlock?...` deep link carrying a well-formed token. */
    fun tokenFromDeepLink(uri: String?): String? {
        if (uri.isNullOrBlank()) return null
        val trimmed = uri.trim()
        val prefix = "$DEEP_LINK_SCHEME://$DEEP_LINK_HOST"
        if (!trimmed.startsWith(prefix, ignoreCase = true)) return null
        return extractToken(trimmed)
    }
}

/** Persistence abstraction for the local unlock token so [OnlineSearchGate] is unit-testable on the JVM. */
interface UnlockStore {
    fun readToken(): String?
    fun writeToken(token: String?)
}

/**
 * Local gate for online search. Persists a verified unlock token and produces the relay auth header.
 * Never gates offline packs, offline identification, explore, or survival features.
 */
class OnlineSearchGate(private val store: UnlockStore) {
    val token: String?
        get() = store.readToken()?.takeIf { OnlineUnlock.isWellFormedToken(it) }

    val isUnlocked: Boolean
        get() = token != null

    /** Saves a token that has already been verified (or extracts & validates its structure). */
    fun saveToken(raw: String): Boolean {
        val clean = OnlineUnlock.extractToken(raw) ?: return false
        store.writeToken(clean)
        return true
    }

    fun clear() {
        store.writeToken(null)
    }

    /** Returns the stored token or throws [OnlineException] with [OnlineFailure.PAYMENT_REQUIRED]. */
    fun requireToken(): String = token ?: throw OnlineException(OnlineFailure.PAYMENT_REQUIRED, "Online search requires $4.99 unlock")

    /** Headers required by the relay for paid online search endpoints. */
    fun headersForOnlineSearch(): Map<String, String> = mapOf(OnlineUnlock.HEADER_NAME to requireToken())
}
