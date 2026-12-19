package com.stellapp.disc.radio

import org.json.JSONArray
import org.json.JSONObject

/** Where a station came from. */
enum class RadioSource(val label: String) {
    RADIO_BROWSER("Radio Browser"),
    SOMAFM("SomaFM"),
    ICECAST("Icecast"),
    MINE("Your link"),
}

/** One radio station, from a directory or added by you. */
data class RadioStation(
    /** Stable id: "rb:<uuid>", "soma:<id>", "ice:<hash>" or "mine:<random>". */
    val id: String,
    val name: String,
    /** The stream itself (already resolved from any .pls / .m3u). */
    val url: String,
    val source: RadioSource,
    val homepage: String? = null,
    val favicon: String? = null,
    val tags: List<String> = emptyList(),
    val country: String = "",
    val countryCode: String = "",
    val state: String = "",
    val codec: String = "",
    val bitrate: Int = 0,
    val votes: Int = 0,
    /** An HLS (.m3u8) stream. */
    val hls: Boolean = false,
    val description: String = "",
) {
    /** "Jazz, lounge · Canada · MP3 128k" */
    val subtitle: String
        get() = listOfNotNull(
            tags.take(2).joinToString(", ").ifBlank { null },
            listOf(state, country).filter { it.isNotBlank() }.joinToString(", ").ifBlank { null },
            quality.ifBlank { null },
        ).joinToString(" · ").ifBlank { source.label }

    val quality: String
        get() = listOfNotNull(codec.uppercase().ifBlank { null }, bitrate.takeIf { it > 0 }?.let { "${it}k" }).joinToString(" ")

    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("n", name).put("u", url).put("s", source.name)
        .put("h", homepage ?: "").put("f", favicon ?: "")
        .put("t", JSONArray(tags)).put("c", country).put("cc", countryCode).put("st", state)
        .put("co", codec).put("b", bitrate).put("v", votes).put("hls", hls).put("d", description)

    companion object {
        fun fromJson(o: JSONObject): RadioStation? {
            val url = o.optString("u")
            if (!RadioLinks.isStreamUrl(url)) return null
            val tags = o.optJSONArray("t")?.let { a -> (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() } } ?: emptyList()
            return RadioStation(
                id = o.optString("id").ifBlank { return null },
                name = o.optString("n").ifBlank { url },
                url = url,
                source = runCatching { RadioSource.valueOf(o.optString("s")) }.getOrDefault(RadioSource.MINE),
                homepage = o.optString("h").ifBlank { null },
                favicon = o.optString("f").ifBlank { null },
                tags = tags,
                country = o.optString("c"),
                countryCode = o.optString("cc"),
                state = o.optString("st"),
                codec = o.optString("co"),
                bitrate = o.optInt("b"),
                votes = o.optInt("v"),
                hls = o.optBoolean("hls"),
                description = o.optString("d"),
            )
        }

        fun listToJson(list: List<RadioStation>): JSONArray = JSONArray().also { a -> list.forEach { a.put(it.toJson()) } }

        fun listFromJson(a: JSONArray?): List<RadioStation> =
            if (a == null) emptyList() else (0 until a.length()).mapNotNull { a.optJSONObject(it)?.let(::fromJson) }
    }
}

/** Merging directories: the same stream listed twice shows once (first source wins). */
object RadioMerge {
    /** "HTTP://Ice1.Example.com:80/stream/;" → "ice1.example.com/stream" */
    fun key(url: String): String {
        var u = url.trim().lowercase()
        u = u.substringAfter("://")
        u = u.substringBefore('?').substringBefore('#')
        u = u.trimEnd(';', '/')
        val host = u.substringBefore('/').removeSuffix(":80").removeSuffix(":443").removePrefix("www.")
        val path = u.substringAfter('/', "")
        return if (path.isEmpty()) host else "$host/$path"
    }

    fun merge(vararg lists: List<RadioStation>): List<RadioStation> {
        val seen = HashSet<String>()
        val out = ArrayList<RadioStation>()
        for (list in lists) for (s in list) if (seen.add(key(s.url))) out += s
        return out
    }
}
