package com.ocho.ochomusic.ui.player

import androidx.compose.runtime.Stable
import com.ocho.ochomusic.playback.PlayerConnection
import com.ocho.ochomusic.ui.player.models.QueueState
import com.ocho.ochomusic.ui.player.models.TrackInfo
import com.ocho.ochomusic.ui.player.models.TransportState
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

@Stable
class PlayerUiState(connection: PlayerConnection) {
    private val scope = connection.scope

    val transportState: StateFlow<TransportState> = combine(
        connection.isEffectivelyPlaying,
        connection.shuffleModeEnabled,
        connection.repeatMode,
        connection.canSkipNext,
        connection.canSkipPrevious,
    ) { isPlaying, shuffleModeEnabled, repeatMode, canSkipNext, canSkipPrevious ->
        TransportState(
            isPlaying = isPlaying,
            shuffleModeEnabled = shuffleModeEnabled,
            repeatMode = repeatMode,
            canSkipNext = canSkipNext,
            canSkipPrevious = canSkipPrevious,
        )
    }.combine(connection.effectivePlaybackState) { partial, playbackState ->
        partial.copy(playbackState = playbackState)
    }.distinctUntilChanged().stateIn(scope, SharingStarted.Lazily, TransportState())

    val trackInfo: StateFlow<TrackInfo> = combine(
        connection.mediaMetadata,
        connection.currentSong,
    ) { metadata, song ->
        TrackInfo(
            mediaId = metadata?.id.orEmpty(),
            title = metadata?.title.orEmpty(),
            artist = metadata?.artists?.joinToString { it.name }.orEmpty(),
            album = metadata?.album?.title.orEmpty(),
            thumbnailUrl = metadata?.thumbnailUrl,
            liked = song?.song?.liked == true,
        )
    }.distinctUntilChanged().stateIn(scope, SharingStarted.Lazily, TrackInfo())

    // the snapshot already pairs the items with the current spot, and follows a steered device's queue too
    val queueState: StateFlow<QueueState> = connection.queueSnapshot

    val progressState = connection.progressState
}
