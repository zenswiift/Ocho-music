// FloatingLyricsSwitch.kt

package com.ocho.ochomusic.floating

import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.core.net.toUri
import com.ocho.ochomusic.R
import com.ocho.ochomusic.constants.FloatingLyricsKey
import com.ocho.ochomusic.utils.rememberAllowedSwitch

// the floating lyrics switch the player menu, customisation and app behaviour share; it only reads as on once android lets ocho show over other apps
@Composable
fun rememberFloatingLyricsSwitch(): Pair<Boolean, (Boolean) -> Unit> =
    rememberAllowedSwitch(FloatingLyricsKey, isAllowed = Settings::canDrawOverlays, ask = ::askForOverlay)

// false when no screen to ask on could be opened at all
private fun askForOverlay(context: Context): Boolean {
    Toast.makeText(context, R.string.floating_lyrics_permission, Toast.LENGTH_LONG).show()
    val ask = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, "package:${context.packageName}".toUri())
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    // a few phones hide that screen, the app's own settings page has the same switch
    return runCatching { context.startActivity(ask) }.recoverCatching {
        context.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }.isSuccess
}
