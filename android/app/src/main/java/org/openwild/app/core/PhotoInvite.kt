package org.openwild.app.core

/**
 * The polite "could you share a photo?" invitation on a plant page.
 *
 * Shown only when the guide needs something: the plant has no photo of its own (none at all, or only a
 * placeholder borrowed from a relative, a genus example or a museum specimen), or it is rare, threatened or
 * protected. Never shown again for a plant once the person dismissed it or sent something for it.
 * Pure, so it is unit-tested. Nothing here sends anything.
 */
object PhotoInvite {
    enum class Reason { NONE, NEEDS_PHOTO, RARE, NEEDS_PHOTO_AND_RARE }

    /** What to show on the plant page. */
    enum class Shown { HIDDEN, INVITE, THANKS }

    /**
     * Genera whose exact location is never made public (collected, poached or traded; CITES-listed or
     * threatened in the region). Same list as pipeline/openwild_pipeline/geoprivacy.py SENSITIVE_GENERA,
     * which decides what the public files show. Keep the two in step.
     */
    val RARE_GENERA = setOf(
        "paphiopedilum", "phalaenopsis", "dendrobium", "vanda", "grammatophyllum", "coelogyne", "bulbophyllum",
        "cymbidium", "aerides", "renanthera", "arachnis", "spathoglottis", "calanthe", "dendrochilum", "trichoglottis",
        "nepenthes", "rafflesia", "rhizanthes", "sapria", "amorphophallus",
        "santalum", "aquilaria", "gyrinops", "pterocarpus", "dalbergia", "diospyros", "intsia", "eusideroxylon",
        "cycas", "alsophila", "cyathea", "sphaeropteris", "cibotium",
        "ophiocordyceps", "cordyceps",
    )

    /** Same rule as geoprivacy.is_sensitive for the name alone (the pack carries no IUCN status). */
    fun isRare(scientificName: String?): Boolean {
        val n = scientificName.orEmpty().lowercase().split(Regex("\\s+")).filter { it.isNotBlank() }
        return n.isNotEmpty() && n[0] in RARE_GENERA
    }

    /**
     * [ownPhotos] is the number of photos of this plant itself (pack photoCount: borrowed and specimen
     * photos are not counted). [shownPhotos] is how many photos the page shows, borrowed ones included.
     */
    fun reason(ownPhotos: Int, shownPhotos: Int, scientificName: String?): Reason {
        val needsPhoto = ownPhotos <= 0 || shownPhotos <= 0
        val rare = isRare(scientificName)
        return when {
            needsPhoto && rare -> Reason.NEEDS_PHOTO_AND_RARE
            rare -> Reason.RARE
            needsPhoto -> Reason.NEEDS_PHOTO
            else -> Reason.NONE
        }
    }

    fun isRareReason(r: Reason) = r == Reason.RARE || r == Reason.NEEDS_PHOTO_AND_RARE

    /**
     * The invitation shows only when there is a reason, sending is available, and the person has not
     * dismissed it or sent something for this plant before. Right after a send on this visit, the
     * thank-you takes its place.
     */
    fun shown(reason: Reason, inboxEnabled: Boolean, dismissed: Boolean, sentBefore: Boolean, thankedNow: Boolean): Shown = when {
        thankedNow -> Shown.THANKS
        reason == Reason.NONE || !inboxEnabled || dismissed || sentBefore -> Shown.HIDDEN
        else -> Shown.INVITE
    }

    /** Per plant and region, so the same plant in two regions is remembered separately. */
    fun key(regionId: String, scientificName: String): String =
        regionId.trim() + "/" + scientificName.trim().lowercase().replace(Regex("\\s+"), "_")

    /** The name thanked on the card: the saved credit name, or "Anonymous". */
    fun thanksName(credit: String?): String = credit?.trim()?.take(60)?.ifBlank { null } ?: "Anonymous"
}
