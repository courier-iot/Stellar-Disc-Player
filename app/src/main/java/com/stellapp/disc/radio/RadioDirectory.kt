package com.stellapp.disc.radio

import android.content.Context
import android.util.Xml
import com.stellapp.disc.AppInfo
import com.stellapp.disc.net.NetGuard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.io.InputStream
import java.net.InetAddress
import java.net.URLEncoder

/** What to look for in the directory. */
data class RadioQuery(
    val text: String = "",
    val tag: String = "",
    /** Two-letter country code, e.g. "CA", for "near me". */
    val countryCode: String = "",
    val source: RadioSource? = null,
)

/**
 * The station directory, merged from three open lists:
 * - **Radio Browser** (radio-browser.info): the big community directory, with broken streams hidden.
 * - **SomaFM**: a listener-supported, ad-free station group (its own official list).
 * - **Icecast** (dir.xiph.org): stations that list themselves on Icecast's directory.
 * Each list is fetched over https through [NetGuard]. SomaFM and Icecast are cached for a day.
 */
object RadioDirectory {
    private const val LIMIT = 80
    private const val DAY = 24 * 60 * 60 * 1000L
    private val ua = AppInfo.USER_AGENT

    @Volatile private var rbServer: String? = null
    @Volatile private var soma: List<RadioStation>? = null
    @Volatile private var icecast: List<RadioStation>? = null

    /** Searches every list the query allows and merges them, best first. */
    suspend fun search(context: Context, q: RadioQuery): List<RadioStation> = withContext(Dispatchers.IO) {
        coroutineScope {
            val wantRb = q.source == null || q.source == RadioSource.RADIO_BROWSER
            val wantSoma = (q.source == null || q.source == RadioSource.SOMAFM) && q.countryCode.isBlank()
            // Icecast's list is large: only when you pick it, or once it's already cached.
            val wantIce = q.source == RadioSource.ICECAST || (q.source == null && (icecast != null || cacheFresh(context, "icecast.json")))
            val rb = async { if (wantRb) runCatching { radioBrowser(q) }.getOrDefault(emptyList()) else emptyList() }
            val sm = async { if (wantSoma) runCatching { filter(somaFm(context), q) }.getOrDefault(emptyList()) else emptyList() }
            val ic = async { if (wantIce && q.countryCode.isBlank()) runCatching { filter(icecast(context), q) }.getOrDefault(emptyList()) else emptyList() }
            RadioMerge.merge(sm.await(), rb.await(), ic.await())
        }
    }

    /** Popular genres from Radio Browser, for the tag chips. */
    suspend fun topTags(): List<String> = withContext(Dispatchers.IO) {
        try {
            val arr = JSONArray(get("${rb()}/json/tags?order=stationcount&reverse=true&hidebroken=true&limit=60") ?: return@withContext DEFAULT_TAGS)
            val tags = (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.optString("name") }
                .map { it.trim().lowercase() }
                .filter { it.length in 2..18 && it.all { c -> c.isLetterOrDigit() || c == ' ' || c == '-' || c == '&' } }
                .distinct()
            tags.take(24).ifEmpty { DEFAULT_TAGS }
        } catch (e: Exception) {
            DEFAULT_TAGS
        }
    }

    /** Radio Browser asks apps to count a play, which keeps its popularity ranking honest. */
    suspend fun countPlay(st: RadioStation) = withContext(Dispatchers.IO) {
        if (st.source != RadioSource.RADIO_BROWSER) return@withContext
        try {
            get("${rb()}/json/url/${URLEncoder.encode(st.id.removePrefix("rb:"), "UTF-8")}")
        } catch (_: Exception) {
        }
    }

    // ---------- Radio Browser ----------

    private fun rb(): String {
        rbServer?.let { return it }
        // Their recommended way: look up all.api.radio-browser.info and pick one of its servers.
        val found = try {
            InetAddress.getAllByName("all.api.radio-browser.info")
                .mapNotNull { runCatching { it.canonicalHostName }.getOrNull() }
                .filter { it.endsWith(".api.radio-browser.info") }
                .shuffled()
        } catch (e: Exception) {
            emptyList()
        }
        val host = found.firstOrNull() ?: FALLBACK_SERVERS.random()
        return "https://$host".also { rbServer = it }
    }

    private fun radioBrowser(q: RadioQuery): List<RadioStation> {
        val p = StringBuilder("${rb()}/json/stations/search?hidebroken=true&order=votes&reverse=true&limit=$LIMIT")
        if (q.text.isNotBlank()) p.append("&name=").append(enc(q.text.trim()))
        if (q.tag.isNotBlank()) p.append("&tag=").append(enc(q.tag.trim())).append("&tagExact=false")
        if (q.countryCode.isNotBlank()) p.append("&countrycode=").append(enc(q.countryCode))
        val body = try {
            get(p.toString())
        } catch (e: Exception) {
            rbServer = null // try another server next time
            throw e
        } ?: return emptyList()
        return parseRadioBrowser(body)
    }

    internal fun parseRadioBrowser(body: String): List<RadioStation> {
        val arr = JSONArray(body)
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val url = o.optString("url_resolved").ifBlank { o.optString("url") }.trim()
            if (!RadioLinks.isStreamUrl(url) || o.optInt("lastcheckok", 1) == 0) return@mapNotNull null
            RadioStation(
                id = "rb:" + o.optString("stationuuid").ifBlank { return@mapNotNull null },
                name = o.optString("name").trim().ifBlank { RadioLinks.nameFor(url) },
                url = url,
                source = RadioSource.RADIO_BROWSER,
                homepage = o.optString("homepage").trim().ifBlank { null },
                favicon = o.optString("favicon").trim().ifBlank { null },
                tags = o.optString("tags").split(',').map { it.trim() }.filter { it.isNotEmpty() }.take(6),
                country = o.optString("country").trim(),
                countryCode = o.optString("countrycode").trim().uppercase(),
                state = o.optString("state").trim(),
                codec = o.optString("codec").trim().takeIf { !it.equals("unknown", true) } ?: "",
                bitrate = o.optInt("bitrate"),
                votes = o.optInt("votes"),
                hls = o.optInt("hls") == 1 || RadioLinks.isHls(url),
            )
        }
    }

    // ---------- SomaFM ----------

    private fun somaFm(context: Context): List<RadioStation> {
        soma?.let { return it }
        val text = cached(context, "somafm.json") { get("https://somafm.com/channels.json") }
            ?: return emptyList()
        return parseSomaFm(text).also { soma = it }
    }

    internal fun parseSomaFm(text: String): List<RadioStation> {
        val arr = JSONObject(text).optJSONArray("channels") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val id = o.optString("id").trim()
            if (id.isEmpty() || !id.all { it.isLetterOrDigit() || it == '-' || it == '_' }) return@mapNotNull null
            RadioStation(
                id = "soma:$id",
                name = "SomaFM " + o.optString("title").trim().ifBlank { id },
                // SomaFM's direct 128k MP3 stream for each channel.
                url = "https://ice1.somafm.com/$id-128-mp3",
                source = RadioSource.SOMAFM,
                homepage = "https://somafm.com/$id/",
                favicon = o.optString("largeimage").ifBlank { o.optString("image") }.trim().ifBlank { null },
                tags = o.optString("genre").split('|').map { it.trim() }.filter { it.isNotEmpty() },
                country = "United States",
                countryCode = "US",
                codec = "mp3",
                bitrate = 128,
                votes = o.optString("listeners").toIntOrNull() ?: 0,
                description = o.optString("description").trim(),
            )
        }
    }

    // ---------- Icecast directory ----------

    private fun icecast(context: Context): List<RadioStation> {
        icecast?.let { return it }
        val file = File(context.cacheDir, "radio/icecast.json")
        if (cacheFresh(context, "icecast.json")) {
            runCatching { RadioStation.listFromJson(JSONArray(file.readText())) }.getOrNull()?.let { return it.also { l -> icecast = l } }
        }
        val list = NetGuard.open("https://dir.xiph.org/yp.xml") { it.setRequestProperty("User-Agent", ua) }.let { conn ->
            try {
                if (conn.responseCode != 200) return emptyList()
                parseIcecast(conn.inputStream)
            } finally {
                conn.disconnect()
            }
        }
        file.parentFile?.mkdirs()
        runCatching { file.writeText(RadioStation.listToJson(list).toString()) }
        return list.also { icecast = it }
    }

    private fun parseIcecast(input: InputStream): List<RadioStation> {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(input, null)
        val out = ArrayList<RadioStation>()
        var field: String? = null
        var cur = HashMap<String, String>()
        while (parser.next() != XmlPullParser.END_DOCUMENT && out.size < 25_000) {
            when (parser.eventType) {
                XmlPullParser.START_TAG -> {
                    if (parser.name == "entry") {
                        cur = HashMap()
                    } else {
                        field = parser.name
                    }
                }
                XmlPullParser.TEXT -> {
                    val f = field
                    if (f != null) cur[f] = (cur[f] ?: "") + parser.text
                }
                XmlPullParser.END_TAG -> {
                    if (parser.name == "entry") icecastEntry(cur)?.let { out += it }
                    field = null
                }
            }
        }
        return out
    }

    internal fun icecastEntry(e: Map<String, String>): RadioStation? {
        val url = e["listen_url"]?.trim() ?: return null
        if (!RadioLinks.isStreamUrl(url)) return null
        val type = e["server_type"]?.trim()?.lowercase() ?: ""
        if (type.startsWith("video") || type.contains("ogg") && type.contains("theora")) return null
        return RadioStation(
            id = "ice:" + Integer.toHexString(RadioMerge.key(url).hashCode()),
            name = e["server_name"]?.trim()?.ifBlank { null } ?: RadioLinks.nameFor(url),
            url = url,
            source = RadioSource.ICECAST,
            tags = (e["genre"] ?: "").split(' ', ',').map { it.trim().lowercase() }.filter { it.length > 1 }.distinct().take(5),
            codec = when {
                type.contains("mpeg") -> "mp3"
                type.contains("aac") -> "aac"
                type.contains("ogg") || type.contains("opus") || type.contains("vorbis") -> "ogg"
                else -> ""
            },
            bitrate = e["bitrate"]?.trim()?.toIntOrNull() ?: 0,
        )
    }

    // ---------- helpers ----------

    /** Local filtering for the lists that don't have their own search. */
    internal fun filter(list: List<RadioStation>, q: RadioQuery): List<RadioStation> {
        val text = q.text.trim().lowercase()
        val tag = q.tag.trim().lowercase()
        return list.asSequence()
            .filter { text.isEmpty() || it.name.lowercase().contains(text) || it.tags.any { t -> t.lowercase().contains(text) } }
            .filter { tag.isEmpty() || it.tags.any { t -> t.lowercase().contains(tag) } }
            .sortedByDescending { it.votes }
            .take(LIMIT)
            .toList()
    }

    private fun get(url: String): String? {
        val conn = NetGuard.open(url) { it.setRequestProperty("User-Agent", ua) }
        return try {
            if (conn.responseCode != 200) null else conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun cacheFresh(context: Context, name: String): Boolean {
        val f = File(context.cacheDir, "radio/$name")
        return f.exists() && System.currentTimeMillis() - f.lastModified() < DAY
    }

    private fun cached(context: Context, name: String, fetch: () -> String?): String? {
        val f = File(context.cacheDir, "radio/$name")
        if (cacheFresh(context, name)) runCatching { return f.readText() }
        val text = try {
            fetch()
        } catch (e: Exception) {
            null
        }
        if (text != null) {
            f.parentFile?.mkdirs()
            runCatching { f.writeText(text) }
            return text
        }
        return if (f.exists()) runCatching { f.readText() }.getOrNull() else null
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private val FALLBACK_SERVERS = listOf("de1.api.radio-browser.info", "fi1.api.radio-browser.info", "de2.api.radio-browser.info")

    val DEFAULT_TAGS = listOf("pop", "rock", "news", "jazz", "classical", "dance", "electronic", "country", "hip hop", "talk", "ambient", "oldies", "80s", "lofi", "metal", "anime")
}
