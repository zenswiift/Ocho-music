// LocalAlbumRadio.kt

package com.ocho.ochomusic.playback.queues

import androidx.media3.common.MediaItem
import com.ocho.ochomusic.backend.CatalogBackend
import com.ocho.ochomusic.module.catalog.WatchEndpoint
import com.ocho.ochomusic.db.entities.AlbumWithSongs
import com.ocho.ochomusic.extensions.toMediaItem
import com.ocho.ochomusic.models.MediaMetadata
import kotlinx.coroutines.Dispatchers.IO
import kotlinx.coroutines.withContext

class LocalAlbumRadio(
    private val albumWithSongs: AlbumWithSongs,
    private val startIndex: Int = 0,
) : Queue {
    override val preloadItem: MediaMetadata? = null
    override val continuesAsRadio = true

    private lateinit var playlistId: String
    private val endpoint: WatchEndpoint
        get() = WatchEndpoint(
            playlistId = playlistId
        )

    private var continuation: String? = null
    private var firstTimeLoaded: Boolean = false

    override suspend fun getInitialStatus(): Queue.Status = withContext(IO) {
        Queue.Status(
            title = albumWithSongs.album.title,
            items = albumWithSongs.songs.map { it.toMediaItem() },
            mediaItemIndex = startIndex
        )
    }

    override fun hasNextPage(): Boolean = !firstTimeLoaded || continuation != null

    override suspend fun nextPage(): List<MediaItem> = withContext(IO) {
        if (!firstTimeLoaded) {
            playlistId = CatalogBackend.album(albumWithSongs.album.id).getOrThrow().album.playlistId
            val nextResult = CatalogBackend.next(endpoint, continuation).getOrThrow()
            continuation = nextResult.continuation
            firstTimeLoaded = true
            return@withContext nextResult.items
                .drop(albumWithSongs.songs.size)
                .map { it.toMediaItem() }
        }
        val nextResult = CatalogBackend.next(endpoint, continuation).getOrThrow()
        continuation = nextResult.continuation
        nextResult.items.map { it.toMediaItem() }
    }
}
