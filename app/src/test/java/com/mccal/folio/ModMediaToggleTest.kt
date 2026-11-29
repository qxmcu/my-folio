package com.mccal.folio

import android.media.session.PlaybackState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tellerium: a play/pause tap asks for exactly pause or play, from the player's live state, never a toggle key. */
class ModMediaToggleTest {
    @Test fun `playing (or about to) pauses, anything else plays`() {
        for (s in listOf(PlaybackState.STATE_PLAYING, PlaybackState.STATE_BUFFERING, PlaybackState.STATE_CONNECTING))
            assertEquals(ModMedia.Action.PAUSE, ModMedia.toggleFor(ModMedia.isPlayingState(s)))
        for (s in listOf(PlaybackState.STATE_PAUSED, PlaybackState.STATE_STOPPED, PlaybackState.STATE_NONE, PlaybackState.STATE_ERROR))
            assertEquals(ModMedia.Action.PLAY, ModMedia.toggleFor(ModMedia.isPlayingState(s)))
    }

    @Test fun `an unknown state is not playing`() {
        assertFalse(ModMedia.isPlayingState(null))
        assertTrue(ModMedia.isPlayingState(PlaybackState.STATE_PLAYING))
    }
}
