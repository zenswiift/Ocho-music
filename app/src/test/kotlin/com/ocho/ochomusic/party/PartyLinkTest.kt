package com.ocho.ochomusic.party

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PartyLinkTest {

    private val invite = PartyInvite(
        songId = "dQw4w9WgXcQ",
        title = "Tum Hi Ho (Live) & More",
        positionMs = 65_000L,
        sentAtMs = 1_700_000_000_000L,
        playing = true,
    )

    @Test
    fun linkRoundTrips() {
        val link = PartyLink.encode(invite)
        assertTrue(link.startsWith("ocho://party?v=1&song=dQw4w9WgXcQ"))
        assertEquals(invite, PartyLink.decode(link))
    }

    @Test
    fun linkInsideASharedMessageIsFound() {
        val message = "Listen with me on Ocho: ${invite.title}\n${PartyLink.encode(invite)}"
        assertEquals(invite, PartyLink.decode(message))
    }

    @Test
    fun pausedHostDoesNotDrift() {
        val paused = invite.copy(playing = false)
        assertEquals(paused, PartyLink.decode(PartyLink.encode(paused)))
        assertEquals(65_000L, paused.syncedPositionMs(invite.sentAtMs + 120_000L))
    }

    @Test
    fun playingHostAdvancesByTravelTime() {
        assertEquals(95_000L, invite.syncedPositionMs(invite.sentAtMs + 30_000L))
        // a clock behind the host's never rewinds the song
        assertEquals(65_000L, invite.syncedPositionMs(invite.sentAtMs - 30_000L))
    }

    @Test
    fun syncedPositionClampsToDuration() {
        assertEquals(180_000L, invite.syncedPositionMs(invite.sentAtMs + 600_000L, durationMs = 180_000L))
        assertEquals(95_000L, invite.syncedPositionMs(invite.sentAtMs + 30_000L, durationMs = 180_000L))
    }

    @Test
    fun junkIsNotAPartyLink() {
        assertNull(PartyLink.decode(null))
        assertNull(PartyLink.decode(""))
        assertNull(PartyLink.decode("https://music.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertNull(PartyLink.decode("ocho://party?v=2&song=dQw4w9WgXcQ&pos=0&at=1700000000000&playing=1"))
        assertNull(PartyLink.decode("ocho://party?v=1&song=not a song!&pos=0&at=1700000000000&playing=1"))
        assertNull(PartyLink.decode("ocho://party?v=1&song=dQw4w9WgXcQ&pos=0&playing=1"))
    }

    @Test
    fun missingOptionalPartsFallBack() {
        val decoded = PartyLink.decode("ocho://party?v=1&song=abc-123_X&at=1700000000000")
        assertEquals(
            PartyInvite(songId = "abc-123_X", title = "", positionMs = 0L, sentAtMs = 1_700_000_000_000L, playing = false),
            decoded,
        )
    }
}
