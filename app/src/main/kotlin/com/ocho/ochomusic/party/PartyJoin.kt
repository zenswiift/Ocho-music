// joining a listening party: ask the catalog for the song, then start it at the spot
// the host had reached when the link was made, plus the time the link spent travelling

package com.ocho.ochomusic.party

import com.ocho.ochomusic.backend.CatalogBackend
import com.ocho.ochomusic.extensions.toMediaItem
import com.ocho.ochomusic.models.MediaMetadata
import com.ocho.ochomusic.playback.PlayerConnection
import com.ocho.ochomusic.playback.queues.ListQueue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * starts [invite]'s song on [connection] at the synced position. the catalog is asked
 * first so the guest gets the real title, artists and cover; if it cannot answer, the
 * song still starts from the id and title the link carried. returns false only when
 * there is no player to start on
 */
suspend fun joinParty(connection: PlayerConnection?, invite: PartyInvite): Boolean {
    if (connection == null) return false
    val song = withContext(Dispatchers.IO) {
        CatalogBackend.queue(listOf(invite.songId), null).getOrNull()
            ?.firstOrNull { it.id == invite.songId }
    }
    val durationMs = song?.duration?.takeIf { it > 0 }?.times(1000L)
    val positionMs = invite.syncedPositionMs(System.currentTimeMillis(), durationMs)
    val item = song?.toMediaItem() ?: MediaMetadata(
        id = invite.songId,
        title = invite.title.ifBlank { invite.songId },
        artists = emptyList(),
        duration = -1,
    ).toMediaItem()
    withContext(Dispatchers.Main) {
        connection.playQueue(
            ListQueue(
                title = invite.title.ifBlank { null },
                items = listOf(item),
                startIndex = 0,
                position = positionMs,
            ),
        )
    }
    return true
}
