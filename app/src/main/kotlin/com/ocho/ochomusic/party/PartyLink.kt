// listening party invite links: one link carries the song, where it was, and when the
// link was made, so a friend's ocho can start the same song at the same spot. there is
// no server and no account: the link itself is the whole setup. later pauses and seeks
// on the host do not follow, because nothing connects the two phones after the join;
// a fresh link re-syncs

package com.ocho.ochomusic.party

import java.net.URLDecoder
import java.net.URLEncoder

/** what a party link says: which song, where the host was in it, and when they shared it */
data class PartyInvite(
    val songId: String,
    val title: String,
    val positionMs: Long,
    val sentAtMs: Long,
    val playing: Boolean,
) {
    /**
     * where the song should be on the guest's phone right now: the host's spot, plus the
     * time the link spent travelling, but only while the host was actually playing.
     * never before the start, and never past the end when the length is known
     */
    fun syncedPositionMs(nowMs: Long, durationMs: Long? = null): Long {
        val travelled = if (playing) (nowMs - sentAtMs).coerceAtLeast(0L) else 0L
        val position = (positionMs + travelled).coerceAtLeast(0L)
        return if (durationMs != null && durationMs > 0L) position.coerceAtMost(durationMs) else position
    }
}

object PartyLink {

    const val Scheme = "ocho"
    const val Host = "party"
    private const val Prefix = "$Scheme://$Host"
    private const val Version = 1

    // youtube video ids are letters, digits, dash and underscore; anything else is not a song id
    private val SongIdPattern = Regex("[A-Za-z0-9_-]{1,64}")

    fun encode(invite: PartyInvite): String = buildString {
        append(Prefix)
        append("?v=").append(Version)
        append("&song=").append(encodeValue(invite.songId))
        if (invite.title.isNotBlank()) append("&title=").append(encodeValue(invite.title))
        append("&pos=").append(invite.positionMs.coerceAtLeast(0L))
        append("&at=").append(invite.sentAtMs)
        append("&playing=").append(if (invite.playing) 1 else 0)
    }

    /**
     * reads an invite out of a link, or out of a whole shared message that has the link
     * inside it, so pasting whatever a friend sent just works. null when there is no
     * usable party link in the text
     */
    fun decode(text: String?): PartyInvite? {
        val raw = text?.trim().orEmpty()
        val start = raw.indexOf(Prefix, ignoreCase = true)
        if (start < 0) return null
        val link = raw.substring(start).takeWhile { !it.isWhitespace() }
        val query = link.substringAfter('?', missingDelimiterValue = "")
        if (query.isEmpty()) return null

        val params = query.split('&').mapNotNull { pair ->
            val key = pair.substringBefore('=', missingDelimiterValue = "")
            if (key.isEmpty()) null else key to decodeValue(pair.substringAfter('=', missingDelimiterValue = ""))
        }.toMap()

        val version = params["v"]?.toIntOrNull() ?: return null
        if (version != Version) return null
        val songId = params["song"]?.trim().orEmpty()
        if (!SongIdPattern.matches(songId)) return null
        val positionMs = params["pos"]?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
        val sentAtMs = params["at"]?.toLongOrNull()?.takeIf { it > 0L } ?: return null
        return PartyInvite(
            songId = songId,
            title = params["title"]?.trim().orEmpty(),
            positionMs = positionMs,
            sentAtMs = sentAtMs,
            playing = params["playing"] == "1" || params["playing"].equals("true", ignoreCase = true),
        )
    }

    fun isPartyLink(text: String?): Boolean = decode(text) != null

    // form encoding turns spaces into +, which reads fine in a shared message and decodes back exactly
    private fun encodeValue(value: String): String = URLEncoder.encode(value, Charsets.UTF_8.name())

    private fun decodeValue(value: String): String =
        runCatching { URLDecoder.decode(value, Charsets.UTF_8.name()) }.getOrDefault(value)
}
