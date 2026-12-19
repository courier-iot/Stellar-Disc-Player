package com.stellapp.disc.net

import java.net.HttpURLConnection
import java.net.URI
import java.net.URL

/**
 * The app's own web look-ups (lyrics and the update check) may only talk to these sites, over
 * HTTPS. Redirects are followed by hand so every hop is checked too.
 *
 * Downloads (yt-dlp), radio streams and station logos are not covered: they go to whatever site you asked for.
 * Swap and moves use their own encrypted connection on your local network.
 */
object NetGuard {
    val ALLOWED_HOSTS: Set<String> = setOf(
        "lrclib.net",
        "api.lyrics.ovh",
        "api.github.com",
        // Radio directories (v3.8.0)
        "all.api.radio-browser.info",
        "somafm.com",
        "api.somafm.com",
        "dir.xiph.org",
    )

    /** Radio Browser's own servers: "de1.api.radio-browser.info" and so on (one plain label in front). */
    private val radioBrowserServer = Regex("^[a-z0-9-]{1,30}\\.api\\.radio-browser\\.info$")

    private const val MAX_REDIRECTS = 4

    /** True for an https:// address on an allowed host (exact match, no look-alikes). */
    fun allowed(url: String): Boolean {
        val uri = try {
            URI(url)
        } catch (e: Exception) {
            return false
        }
        if (!uri.scheme.equals("https", ignoreCase = true)) return false
        if (uri.userInfo != null) return false
        val host = uri.host?.lowercase()?.trimEnd('.') ?: return false
        if (uri.port != -1 && uri.port != 443) return false
        return host in ALLOWED_HOSTS || radioBrowserServer.matches(host)
    }

    /**
     * Opens [url] after checking it, then follows up to [MAX_REDIRECTS] redirects, checking each.
     * Returns a connected [HttpURLConnection] the caller must disconnect, or throws [SecurityException].
     */
    fun open(url: String, configure: (HttpURLConnection) -> Unit = {}): HttpURLConnection {
        var target = url
        repeat(MAX_REDIRECTS + 1) {
            if (!allowed(target)) throw SecurityException("Blocked: ${hostOf(target)} isn't on Stellar Disc's list")
            val conn = URL(target).openConnection() as HttpURLConnection
            conn.instanceFollowRedirects = false
            conn.connectTimeout = 6_000
            conn.readTimeout = 10_000
            configure(conn)
            val code = conn.responseCode
            if (code in 300..399) {
                val next = conn.getHeaderField("Location")
                conn.disconnect()
                if (next.isNullOrBlank()) throw SecurityException("Redirect without an address")
                target = URL(URL(target), next).toString()
            } else {
                return conn
            }
        }
        throw SecurityException("Too many redirects")
    }

    internal fun hostOf(url: String): String = try {
        URI(url).host ?: "that address"
    } catch (e: Exception) {
        "that address"
    }
}
