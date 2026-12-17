package org.openwild.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.openwild.app.core.PhotoInvite.Reason
import org.openwild.app.core.PhotoInvite.Shown

class PhotoInviteTest {
    @Test fun ownPhotoAndNotRareShowsNothing() {
        assertEquals(Reason.NONE, PhotoInvite.reason(ownPhotos = 3, shownPhotos = 3, scientificName = "Hibiscus rosa-sinensis"))
    }

    @Test fun noPhotoAtAllNeedsPhoto() {
        assertEquals(Reason.NEEDS_PHOTO, PhotoInvite.reason(0, 0, "Gomphandra javanica"))
    }

    @Test fun onlyBorrowedPlaceholderNeedsPhoto() {
        // Page shows a relative's photo or a museum specimen, but none of this plant itself.
        assertEquals(Reason.NEEDS_PHOTO, PhotoInvite.reason(0, 2, "Pinanga arinasae"))
    }

    @Test fun rareWithPhotosIsRare() {
        assertEquals(Reason.RARE, PhotoInvite.reason(4, 4, "Dendrobium crumenatum"))
    }

    @Test fun rareWithoutOwnPhotoIsBoth() {
        assertEquals(Reason.NEEDS_PHOTO_AND_RARE, PhotoInvite.reason(0, 1, "Nepenthes mirabilis"))
        assertTrue(PhotoInvite.isRareReason(Reason.NEEDS_PHOTO_AND_RARE))
        assertTrue(PhotoInvite.isRareReason(Reason.RARE))
        assertFalse(PhotoInvite.isRareReason(Reason.NEEDS_PHOTO))
    }

    @Test fun rareMatchesPipelineGeneraCaseInsensitively() {
        assertTrue(PhotoInvite.isRare("  cycas   rumphii "))
        assertTrue(PhotoInvite.isRare("Paphiopedilum javanicum"))
        assertTrue(PhotoInvite.isRare("Ophiocordyceps sinensis"))
        assertFalse(PhotoInvite.isRare("Dendrobia x"))
        assertFalse(PhotoInvite.isRare(""))
        assertFalse(PhotoInvite.isRare(null))
        assertEquals(35, PhotoInvite.RARE_GENERA.size)
    }

    @Test fun showsWhenNeededAndNotYetAnswered() {
        assertEquals(Shown.INVITE, PhotoInvite.shown(Reason.NEEDS_PHOTO, true, dismissed = false, sentBefore = false, thankedNow = false))
        assertEquals(Shown.INVITE, PhotoInvite.shown(Reason.RARE, true, dismissed = false, sentBefore = false, thankedNow = false))
    }

    @Test fun hiddenWhenNoReasonOrSendingUnavailable() {
        assertEquals(Shown.HIDDEN, PhotoInvite.shown(Reason.NONE, true, false, false, false))
        assertEquals(Shown.HIDDEN, PhotoInvite.shown(Reason.NEEDS_PHOTO, false, false, false, false))
    }

    @Test fun neverNagsAfterDismissOrSend() {
        assertEquals(Shown.HIDDEN, PhotoInvite.shown(Reason.NEEDS_PHOTO_AND_RARE, true, dismissed = true, sentBefore = false, thankedNow = false))
        assertEquals(Shown.HIDDEN, PhotoInvite.shown(Reason.RARE, true, dismissed = false, sentBefore = true, thankedNow = false))
    }

    @Test fun thankYouRightAfterSendingThenHiddenNextVisit() {
        assertEquals(Shown.THANKS, PhotoInvite.shown(Reason.NEEDS_PHOTO, true, dismissed = false, sentBefore = true, thankedNow = true))
        assertEquals(Shown.HIDDEN, PhotoInvite.shown(Reason.NEEDS_PHOTO, true, dismissed = false, sentBefore = true, thankedNow = false))
    }

    @Test fun keysArePerRegionAndPlantAndThanksUsesNameOrAnonymous() {
        assertEquals("ID-BA/dendrobium_crumenatum", PhotoInvite.key("ID-BA", "Dendrobium crumenatum"))
        assertEquals("Made", PhotoInvite.thanksName("  Made "))
        assertEquals("Anonymous", PhotoInvite.thanksName(""))
        assertEquals("Anonymous", PhotoInvite.thanksName(null))
    }
}
