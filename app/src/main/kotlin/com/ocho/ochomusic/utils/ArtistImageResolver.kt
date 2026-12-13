// artist image cache that delegates lookups solely to installed .ochopck cover providers; zero built-in network calls

package com.ocho.ochomusic.utils

import com.ocho.ochomusic.backend.CoverBackend
import com.ocho.ochomusic.db.entities.ArtistEntity
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

object ArtistImageResolver {
    private val memoryCache = ConcurrentHashMap<String, String>()

    suspend fun resolveThumbnail(artist: ArtistEntity): String? {
        val normalizedName = artist.name.trim()
        if (normalizedName.isBlank()) return null

        val key = "${artist.id}:${normalizedName.lowercase(Locale.ROOT)}"
        memoryCache[key]?.let { return it }

        val resolved = CoverBackend.resolveArtistImage(normalizedName, artist.id)
        if (!resolved.isNullOrBlank()) {
            memoryCache[key] = resolved
        }
        return resolved
    }

    fun clearCache() {
        memoryCache.clear()
    }
}
