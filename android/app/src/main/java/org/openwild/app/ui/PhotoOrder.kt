package org.openwild.app.ui

import org.openwild.app.core.KingdomFilter

/**
 * Photo order used for identification and sighting reports: close-ups of the flower, bud or
 * cap first, then leaves or underside, then bark or stem, then the whole plant. Ties keep
 * the order the photos were taken.
 */
object PhotoIdentifyOrder {
    fun rank(part: PhotoPart): Int = when (part) {
        PhotoPart.FLOWER_FRUIT, PhotoPart.CAP -> 0
        PhotoPart.FRUIT -> 1
        PhotoPart.LEAF, PhotoPart.LEAF_UNDERSIDE, PhotoPart.UNDERSIDE -> 2
        PhotoPart.BARK, PhotoPart.STEM_BASE, PhotoPart.SPORE_PRINT -> 3
        PhotoPart.WHOLE, PhotoPart.HABITAT -> 4
    }

    fun <T> sort(items: List<T>, partOf: (T) -> PhotoPart): List<T> =
        items.mapIndexed { i, item -> Triple(rank(partOf(item)), i, item) }
            .sortedWith(compareBy({ it.first }, { it.second }))
            .map { it.third }

    fun photos(photos: List<Photo>): List<Photo> = sort(photos) { it.part }

    /** Suggested part for a newly added photo, following the same close-up-to-whole sequence. */
    fun defaultPart(filter: KingdomFilter, n: Int): PhotoPart = when (filter) {
        KingdomFilter.FUNGI -> listOf(PhotoPart.CAP, PhotoPart.UNDERSIDE, PhotoPart.STEM_BASE).getOrElse(n) { PhotoPart.CAP }
        else -> listOf(PhotoPart.FLOWER_FRUIT, PhotoPart.LEAF, PhotoPart.WHOLE).getOrElse(n) { PhotoPart.WHOLE }
    }
}
