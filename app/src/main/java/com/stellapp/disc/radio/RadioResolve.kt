package com.stellapp.disc.radio

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.security.SecureRandom

/** Turning a link you paste into a playable station. */
object RadioResolve {
    sealed interface Result {
        data class Ok(val station: RadioStation) : Result
        data class Problem(val message: String) : Result
    }

    suspend fun fromLink(link: String, name: String, logo: String): Result = withContext(Dispatchers.IO) {
        val url = link.trim()
        if (!RadioLinks.isStreamUrl(url)) return@withContext Result.Problem("That doesn't look like a web link. It should start with http:// or https://")
        var stream = url
        var title: String? = null
        if (RadioLinks.isPlaylistUrl(url)) {
            val text = try {
                RadioHttp.fetchText(url)
            } catch (e: Exception) {
                return@withContext Result.Problem("Couldn't open that playlist link: ${e.message ?: "no answer"}")
            }
            val found = RadioLinks.parsePlaylist(text)
                ?: return@withContext Result.Problem("That playlist file doesn't contain a stream link")
            stream = found.first
            title = found.second
        }
        val id = "mine:" + ByteArray(8).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
        Result.Ok(
            RadioStation(
                id = id,
                name = name.trim().ifBlank { title ?: RadioLinks.nameFor(stream) },
                url = stream,
                source = RadioSource.MINE,
                favicon = logo.trim().takeIf { it.startsWith("https://", true) },
                hls = RadioLinks.isHls(stream),
            )
        )
    }
}
