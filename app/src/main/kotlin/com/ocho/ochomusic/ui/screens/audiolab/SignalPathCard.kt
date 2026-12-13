// SignalPathCard.kt

package com.ocho.ochomusic.ui.screens.audiolab

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ocho.ochomusic.LocalPlayerConnection
import com.ocho.ochomusic.R
import com.ocho.ochomusic.constants.SignalPathKey
import com.ocho.ochomusic.playback.MusicService
import com.ocho.ochomusic.ui.player.info.SignalIntegrityContent
import com.ocho.ochomusic.ui.player.info.describeSignal
import com.ocho.ochomusic.ui.player.info.findSignal
import com.ocho.ochomusic.ui.player.info.rememberPassFacts
import com.ocho.ochomusic.ui.player.info.rememberStatsInput
import com.ocho.ochomusic.ui.theme.InterFontFamily
import com.ocho.ochomusic.utils.rememberPreference

/** the signal path switch on dac's stuff, with the playing song's integrity check right under it while it's on */
@Composable
internal fun SignalPathCard(service: MusicService?) {
    val (on, onChange) = rememberPreference(SignalPathKey, defaultValue = true)
    LabCard(padding = 10.dp) {
        LabToggleRow(
            title = stringResource(R.string.signal_path_option),
            checked = on,
            onCheckedChange = onChange,
            highlightKey = "Signal path",
        )
        Text(
            text = stringResource(R.string.signal_path_option_desc),
            fontFamily = InterFontFamily,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            color = LabColors.Secondary,
            modifier = Modifier.padding(horizontal = 6.dp),
        )
        LabCollapsible(on && service != null) {
            Spacer(Modifier.height(10.dp))
            if (service != null) LiveIntegrity(service)
        }
    }
}

// the same check stream info runs, for whatever plays now, so a switch flipped above shows what it did right away
@Composable
private fun LiveIntegrity(service: MusicService) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val song by playerConnection.mediaMetadata.collectAsState()
    LabPanel {
        val input = song?.let { rememberStatsInput(service, it.id, it.duration * 1000L) }
        if (input == null) {
            Text(
                text = stringResource(R.string.signal_path_idle),
                fontFamily = InterFontFamily,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                color = LabColors.Secondary,
            )
            return@LabPanel
        }
        val pass = rememberPassFacts(service)
        val levels by service.audioPass.levels.collectAsState()
        val context = LocalContext.current
        val verdict = remember(input, pass, levels) { findSignal(input, pass, levels) }
        val checks = remember(verdict, input) { describeSignal(context, verdict, input) }
        // its own column, so the panel's row spacing doesn't pull the score and its bar apart
        Column {
            SignalIntegrityContent(verdict.score, checks, ink = LabColors.Primary, muted = LabColors.Secondary)
        }
    }
}
