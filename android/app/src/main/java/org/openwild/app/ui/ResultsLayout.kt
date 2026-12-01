package org.openwild.app.ui

import org.openwild.app.core.Tier

/** Layout choices for the identification results screen. */
object ResultsLayout {
    /**
     * A very confident on-device match stays on top, with Check online below.
     * Otherwise Check online leads, and on-device names are unconfirmed guesses.
     */
    fun leadWithOnlineCheck(tier: Tier): Boolean = tier != Tier.HIGH
}
