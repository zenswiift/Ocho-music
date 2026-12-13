package com.ocho.ochomusic.ui.screens.settings

import android.os.SystemClock
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import com.ocho.ochomusic.LocalPlayerConnection
import com.ocho.ochomusic.R
import com.ocho.ochomusic.ui.component.SettingsItem
import com.ocho.ochomusic.ui.component.TopToaster

// long enough to hear the jump, the whole mix and the line that says how it went
private const val TestWatchMs = 60_000L

@Composable
fun crossmixTestItems(isVisible: Boolean = true): List<SettingsItem> {
    val playerConnection = LocalPlayerConnection.current
    // plain holder, not state: only the collector below reads it, so a tap never recomposes the page
    val watchUntil = remember { longArrayOf(0L) }
    LaunchedEffect(playerConnection) {
        playerConnection?.crossmixStatus?.collect { status ->
            if (SystemClock.elapsedRealtime() < watchUntil[0]) TopToaster.show(status, iconRes = R.drawable.fast_forward)
        }
    }
    return listOf(
        SettingsItem(
            title = { Text(stringResource(R.string.xmix_test_title)) },
            highlightKey = "Test on this song",
            icon = painterResource(R.drawable.fast_forward),
            iconShape = com.ocho.ochomusic.ui.theme.CircleShape,
            enabled = playerConnection != null,
            isVisible = isVisible,
            onClick = {
                // start watching first, a test that can't mix says so before the call even returns
                watchUntil[0] = SystemClock.elapsedRealtime() + TestWatchMs
                playerConnection?.testCrossmix()
            },
        ),
    )
}
