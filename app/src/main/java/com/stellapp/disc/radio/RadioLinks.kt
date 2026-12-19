package com.stellapp.disc.radio

import java.net.URI

/** Reading stream links: plain streams, .pls and .m3u playlists. Pure functions, unit-tested. */
object RadioLinks {

    fun isStreamUrl(url: String): Boolean = try {
        val u = URI(url.trim())
        (u.scheme.equals("http", true) || u.scheme.equals("https", true)) && !u.host.isNullOrBlank()
    } catch (e: Exception) {
        false
    }

    /** A playlist file that points at the stream (not HLS, which plays as is). */
    fun isPlaylistUrl(url: String): Boolean {
        val path = url.substringBefore('?').substringBefore('#').lowercase()
        return path.endsWith(".pls") || path.endsWith(".m3u")
    }

    fun isHls(url: String): Boolean = url.substringBefore('?').lowercase().endsWith(".m3u8")

    /** The first stream in a playlist file's [text], with its title if it has one. */
    fun parsePlaylist(text: String): Pair<String, String?>? {
        val lines = text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        // .pls: File1=…, Title1=…
        val file = lines.firstOrNull { it.startsWith("File", true) && it.contains('=') }
        if (file != null) {
            val num = file.substringBefore('=').removePrefix("File").removePrefix("file")
            val url = file.substringAfter('=').trim()
            val title = lines.firstOrNull { it.startsWith("Title$num=", true) }?.substringAfter('=')?.trim()?.ifBlank { null }
            if (isStreamUrl(url)) return url to title
        }
        // .m3u: comments start with #, #EXTINF:-1,Title
        var title: String? = null
        for (line in lines) {
            if (line.startsWith("#EXTINF", true)) title = line.substringAfter(',', "").trim().ifBlank { null }
            else if (!line.startsWith("#") && isStreamUrl(line)) return line to title
        }
        return null
    }

    /** A readable name for a link with no title: "ice1.somafm.com/groovesalad" → "ice1.somafm.com". */
    fun nameFor(url: String): String = try {
        URI(url).host?.removePrefix("www.") ?: url
    } catch (e: Exception) {
        url
    }
}
