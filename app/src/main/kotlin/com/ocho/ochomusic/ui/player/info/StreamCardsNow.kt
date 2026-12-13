// StreamCardsNow.kt

package com.ocho.ochomusic.ui.player.info

import android.content.Context
import android.media.AudioManager
import com.ocho.ochomusic.R
import com.ocho.ochomusic.constants.AudioNormalizationKey
import com.ocho.ochomusic.constants.CrossmixMode
import com.ocho.ochomusic.constants.CrossmixModeKey
import com.ocho.ochomusic.constants.DefaultTransitionMode
import com.ocho.ochomusic.constants.HiResOutputKey
import com.ocho.ochomusic.constants.MusicHapticsEnabledKey
import com.ocho.ochomusic.constants.SkipSilenceKey
import com.ocho.ochomusic.playback.MusicService
import com.ocho.ochomusic.playback.StreamDetails
import com.ocho.ochomusic.utils.dataStore
import com.ocho.ochomusic.utils.get

// the stream info cards from what the player holds right now, for a device steering this phone; the sheet's own version collects the same values as flows
fun streamCardsNow(context: Context, service: MusicService, mediaId: String, durationMs: Long): List<StatCard> {
    val player = service.playerFlow.value
    val details = player?.let(service::inspectorOf)?.details?.value?.takeIf { it.mediaId == null || it.mediaId == mediaId } ?: StreamDetails(mediaId = mediaId)
    val lab = service.audioLab
    val eq = lab.eq.value
    val spatial = lab.spatial.value
    val playback = lab.playback.value
    val store = context.dataStore
    val transitions = when (runCatching { CrossmixMode.valueOf(store.get(CrossmixModeKey, DefaultTransitionMode.name)) }.getOrNull()) {
        CrossmixMode.CROSSMIX -> context.getString(R.string.pc_stat_crossmix)
        CrossmixMode.AUTO_CROSSFADE, CrossmixMode.MANUAL_CROSSFADE -> context.getString(R.string.pc_stat_crossfade)
        else -> null
    }
    val cast = service.castConnectionHandler
    val input = StatsInput(
        mediaId = mediaId,
        details = details,
        // the song's facts and youtube's record come from the database as flows, so the controller goes without those few lines
        facts = null,
        youtubeFormat = null,
        from = service.playingFrom.value[mediaId],
        durationMs = durationMs,
        playerVolume = service.playerVolume.value,
        decoderHardware = null,
        device = service.audioOutputs.devices.value.firstOrNull { it.isActive },
        mixer = service.audioOutputs.mixer.value,
        systemMixerRate = (context.getSystemService(Context.AUDIO_SERVICE) as AudioManager).getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)?.toIntOrNull(),
        castingTo = cast?.castDeviceName?.value?.takeIf { cast.isCasting.value },
        effects = EffectsSnapshot(
            equalizerBands = eq.nodes.size.takeIf { eq.enabled },
            spatial = spatial.enabled,
            mono = spatial.mono,
            reverb = lab.reverb.value.enabled,
            loudness = lab.loudness.value.enabled,
            volumeCurve = lab.volume.value.enabled,
            normalize = store.get(AudioNormalizationKey, true),
            skipSilence = store.get(SkipSilenceKey, false),
            haptics = store.get(MusicHapticsEnabledKey, false),
            transitions = transitions,
            speed = playback.speed,
            pitch = playback.pitch,
            hiResWanted = store.get(HiResOutputKey, false),
            floatAllowed = service.audioOutputs.floatAllowed,
        ),
    )
    return buildStatCards(context, input)
}
