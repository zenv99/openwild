package org.openwild.app.ui

/**
 * Monero donation details shown on the About screen and in the README.
 * The address is a constant. Nothing is fetched, and the app never opens a wallet.
 */
object MoneroDonation {
    const val ADDRESS: String = "42yot1mtHB1hj4763eugvF4iTFHDhc6F4M7BAHWiuRgtWEaZaqoR48YGHsTQPoVckH7SkaM1KupXaPcUXu32NaHzDUEnAzq"

    /** Exact characters drawn in the About screen's donation text. */
    fun displayedAddress(): String = ADDRESS

    /** Monero URI payload for the on-device QR. The human-readable text stays [displayedAddress]. */
    fun qrPayload(): String = "monero:$ADDRESS"
}
