// settings > listening party: one tap shares a link to the song playing now, and a
// pasted link joins a friend's party at the same spot. no account and nothing to set up

package com.ocho.ochomusic.ui.screens.settings

import android.content.Intent
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.ocho.ochomusic.LocalPlayerConnection
import com.ocho.ochomusic.R
import com.ocho.ochomusic.party.PartyInvite
import com.ocho.ochomusic.party.PartyLink
import com.ocho.ochomusic.party.joinParty
import com.ocho.ochomusic.ui.component.SettingsItem
import com.ocho.ochomusic.ui.component.SubSettingsScaffold
import com.ocho.ochomusic.ui.component.TopToaster
import com.ocho.ochomusic.ui.theme.CircleShape
import kotlinx.coroutines.launch

const val PartySettingsRoute = "listening_party"

@Composable
fun PartySettingsScreen(navController: NavController) {
    val context = LocalContext.current
    val playerConnection = LocalPlayerConnection.current
    val scope = rememberCoroutineScope()
    val nowPlayingState = playerConnection?.mediaMetadata?.collectAsState()
    val nowPlaying = nowPlayingState?.value
    var pastedLink by remember { mutableStateOf("") }
    var joining by remember { mutableStateOf(false) }

    val nothingPlaying = stringResource(R.string.party_nothing_playing)
    val badLink = stringResource(R.string.party_bad_link)
    val joiningText = stringResource(R.string.party_joining)
    val shareTextFormat = stringResource(R.string.party_share_text)
    val shareChooser = stringResource(R.string.party_share_chooser)

    fun startParty() {
        val song = nowPlaying
        val connection = playerConnection
        if (song == null || connection == null) {
            TopToaster.show(nothingPlaying, iconRes = R.drawable.group)
            return
        }
        val link = PartyLink.encode(
            PartyInvite(
                songId = song.id,
                title = song.title,
                positionMs = connection.effectivePositionMs,
                sentAtMs = System.currentTimeMillis(),
                playing = connection.isEffectivelyPlayingNow,
            ),
        )
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, String.format(shareTextFormat, song.title, link))
        }
        runCatching {
            context.startActivity(Intent.createChooser(send, shareChooser))
        }
    }

    fun joinFromPaste() {
        val invite = PartyLink.decode(pastedLink)
        if (invite == null) {
            TopToaster.show(badLink, iconRes = R.drawable.group)
            return
        }
        joining = true
        TopToaster.show(joiningText, iconRes = R.drawable.group)
        scope.launch {
            joinParty(playerConnection, invite)
            joining = false
        }
    }

    SubSettingsScaffold(
        title = stringResource(R.string.party_title),
        onBack = { navController.navigateUp() },
    ) {
        Text(
            text = stringResource(R.string.party_about),
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White.copy(alpha = 0.75f),
            modifier = Modifier.padding(bottom = 18.dp, start = 4.dp, end = 4.dp),
        )

        SettingsSection(
            title = null,
            items = listOf(
                SettingsItem(
                    title = { Text(stringResource(R.string.party_start)) },
                    highlightKey = "Listening Party",
                    searchText = stringResource(R.string.party_start),
                    descriptionText = nowPlaying?.title ?: stringResource(R.string.party_start_desc),
                    icon = painterResource(R.drawable.group),
                    iconShape = CircleShape,
                    onClick = { startParty() },
                ),
            ),
        )

        Spacer(Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.party_join),
            style = MaterialTheme.typography.titleMedium,
            color = Color.White,
            modifier = Modifier.padding(bottom = 4.dp, start = 4.dp),
        )
        Text(
            text = stringResource(R.string.party_join_desc),
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White.copy(alpha = 0.75f),
            modifier = Modifier.padding(bottom = 12.dp, start = 4.dp, end = 4.dp),
        )
        OutlinedTextField(
            value = pastedLink,
            onValueChange = { pastedLink = it },
            singleLine = true,
            label = { Text(stringResource(R.string.party_link_hint)) },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))
        Button(
            onClick = { joinFromPaste() },
            enabled = !joining && pastedLink.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(R.string.party_join_button))
        }
        Spacer(Modifier.height(12.dp))
        OutlinedButton(
            onClick = { startParty() },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(R.string.party_start))
        }
        Spacer(Modifier.height(140.dp))
    }
}
