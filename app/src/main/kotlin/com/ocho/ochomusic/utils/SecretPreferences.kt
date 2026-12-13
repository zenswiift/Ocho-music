// SecretPreferences.kt

package com.ocho.ochomusic.utils

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import com.ocho.ochomusic.constants.AuthUserKey
import com.ocho.ochomusic.constants.DataSyncIdKey
import com.ocho.ochomusic.constants.PageIdKey
import com.ocho.ochomusic.constants.DeeplApiKey
import com.ocho.ochomusic.constants.DiscordAccessTokenKey
import com.ocho.ochomusic.constants.DiscordLoginStateKey
import com.ocho.ochomusic.constants.DiscordLoginVerifierKey
import com.ocho.ochomusic.constants.DiscordRefreshTokenKey
import com.ocho.ochomusic.constants.InnerTubeCookieKey
import com.ocho.ochomusic.constants.LastFMSessionKey
import com.ocho.ochomusic.constants.LibreFmSessionKey
import com.ocho.ochomusic.constants.ListenBrainzTokenKey
import com.ocho.ochomusic.constants.MonochromePlaybackApiTokenKey
import com.ocho.ochomusic.constants.MonochromeTurnstileJwtKey
import com.ocho.ochomusic.constants.OpenRouterApiKey
import com.ocho.ochomusic.constants.ProxyPasswordKey
import com.ocho.ochomusic.constants.TurnstileBypassTokenKey
import com.ocho.ochomusic.constants.VisitorDataKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

// the settings store with its secrets sealed on disk and plain in memory, so every reader and writer in the app sees them as before
class SecretPreferences(private val raw: DataStore<Preferences>) : DataStore<Preferences> {
    // memoize the last unsealed snapshot so dozens of collectors don't re-run aes-gcm on every write
    @Volatile
    private var cachedUnsealed: Pair<Preferences, Preferences>? = null

    private fun unsealMemoized(stored: Preferences): Preferences {
        val hit = cachedUnsealed
        if (hit != null && hit.first === stored) return hit.second
        val plain = unseal(stored)
        cachedUnsealed = stored to plain
        return plain
    }

    override val data: Flow<Preferences> = raw.data.map(::unsealMemoized)

    override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
        val stored = raw.updateData { stored -> seal(transform(unsealMemoized(stored)), stored) }
        return unsealMemoized(stored)
    }

    // upgrade plain or old enc1 secrets to the new random-key vault on boot
    suspend fun sealLeftovers() {
        val stored = raw.data.first()
        if (SecretKeys.none { key -> stored[key]?.let { SecretVault.needsUpgrade(it) } == true }) return
        raw.updateData { seal(unsealMemoized(it), it) }
    }

    companion object {
        // yt cookies, tokens, api keys — stuff nobody else should ever see
        val SecretKeys: List<Preferences.Key<String>> = listOf(
            InnerTubeCookieKey,
            VisitorDataKey,
            DataSyncIdKey,
            AuthUserKey,
            PageIdKey,
            DiscordAccessTokenKey,
            DiscordRefreshTokenKey,
            DiscordLoginStateKey,
            DiscordLoginVerifierKey,
            LastFMSessionKey,
            LibreFmSessionKey,
            ListenBrainzTokenKey,
            OpenRouterApiKey,
            DeeplApiKey,
            MonochromePlaybackApiTokenKey,
            MonochromeTurnstileJwtKey,
            TurnstileBypassTokenKey,
            ProxyPasswordKey,
        )

        // open secrets for the app and keep SecretGuard updated so modules can't smuggle them out
        fun unseal(stored: Preferences): Preferences {
            val out = stored.toMutablePreferences()
            val active = ArrayList<String>(SecretKeys.size)
            for (key in SecretKeys) {
                val value = stored[key] ?: continue
                val plain = SecretVault.open(value, SecretVault.SettingsDomain)
                if (plain == null) {
                    out.remove(key)
                } else {
                    if (plain != value) out[key] = plain
                    if (key != VisitorDataKey && plain.isNotBlank()) active += plain
                }
            }
            com.ocho.ochomusic.modules.security.SecretGuard.register("settings", *active.toTypedArray())
            return out.toPreferences()
        }

        fun seal(plain: Preferences, stored: Preferences): Preferences {
            val out = plain.toMutablePreferences()
            for (key in SecretKeys) {
                val value = plain[key] ?: continue
                val before = stored[key]
                out[key] = if (before != null && !SecretVault.needsUpgrade(before) && SecretVault.open(before, SecretVault.SettingsDomain) == value) {
                    before
                } else {
                    SecretVault.seal(value, SecretVault.SettingsDomain)
                }
            }
            return out
        }
    }
}
