package com.stellapp.disc.radio

import java.io.BufferedInputStream
import java.io.Closeable
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/**
 * A small HTTP/1.1 GET client for radio streams, on its own socket.
 *
 * Why: v3.7.0 switched plain-http off app-wide, but many radio stations still only stream over
 * http://. This lets the *audio stream you chose* connect over http while everything else (lyrics,
 * updates, images) stays locked to https. It also understands SHOUTcast's "ICY 200 OK" replies.
 * https:// (after a redirect) is handled too, with the phone's own certificates and a host-name check.
 */
object RadioHttp {

    class Response(
        val code: Int,
        /** Header names in lower case (what Media3's ICY reader looks for). */
        val headers: Map<String, List<String>>,
        val body: InputStream,
        private val socket: Socket,
        val url: String,
    ) : Closeable {
        val contentLength: Long get() = headers["content-length"]?.firstOrNull()?.trim()?.toLongOrNull() ?: -1L
        fun header(name: String): String? = headers[name.lowercase()]?.firstOrNull()

        override fun close() {
            try {
                socket.close()
            } catch (_: Exception) {
            }
        }
    }

    private const val MAX_REDIRECTS = 5

    /** GET [url], following redirects. The caller must close the response. */
    fun open(
        url: String,
        headers: Map<String, String> = emptyMap(),
        rangeFrom: Long = 0L,
        connectTimeoutMs: Int = 8_000,
        readTimeoutMs: Int = 20_000,
    ): Response {
        var target = url
        repeat(MAX_REDIRECTS + 1) {
            val r = openOnce(target, headers, rangeFrom, connectTimeoutMs, readTimeoutMs)
            if (r.code in 300..399) {
                val next = r.header("location")
                r.close()
                if (next.isNullOrBlank()) throw IOException("The station redirected without an address")
                target = URL(URL(target), next).toString()
                if (!RadioLinks.isStreamUrl(target)) throw IOException("The station redirected somewhere unexpected")
            } else {
                return r
            }
        }
        throw IOException("Too many redirects")
    }

    private fun openOnce(url: String, headers: Map<String, String>, rangeFrom: Long, connectMs: Int, readMs: Int): Response {
        val uri = URI(url)
        val secure = uri.scheme.equals("https", true)
        val host = uri.host ?: throw IOException("No host in $url")
        val port = if (uri.port > 0) uri.port else if (secure) 443 else 80
        val path = (uri.rawPath?.ifEmpty { "/" } ?: "/") + (uri.rawQuery?.let { "?$it" } ?: "")

        val plain = Socket()
        var socket: Socket = plain
        try {
            plain.connect(InetSocketAddress(host, port), connectMs)
            plain.soTimeout = readMs
            if (secure) {
                val ssl = (SSLSocketFactory.getDefault() as SSLSocketFactory).createSocket(plain, host, port, true) as SSLSocket
                ssl.startHandshake()
                if (!HttpsURLConnection.getDefaultHostnameVerifier().verify(host, ssl.session)) {
                    throw IOException("The station's certificate isn't for $host")
                }
                socket = ssl
            }
            val hostHeader = if ((secure && port == 443) || (!secure && port == 80)) host else "$host:$port"
            val req = StringBuilder()
                .append("GET ").append(path).append(" HTTP/1.1\r\n")
                .append("Host: ").append(hostHeader).append("\r\n")
            headers.forEach { (k, v) ->
                if (k.isNotBlank() && '\r' !in k && '\n' !in k && '\r' !in v && '\n' !in v) req.append(k).append(": ").append(v).append("\r\n")
            }
            if (headers.keys.none { it.equals("User-Agent", true) }) req.append("User-Agent: StellarDisc\r\n")
            if (rangeFrom > 0) req.append("Range: bytes=").append(rangeFrom).append("-\r\n")
            req.append("Connection: close\r\n\r\n")
            socket.getOutputStream().apply {
                write(req.toString().toByteArray(Charsets.ISO_8859_1))
                flush()
            }
            val input = BufferedInputStream(socket.getInputStream(), 32 * 1024)
            val status = readLine(input) ?: throw IOException("The station closed the connection")
            // "HTTP/1.1 200 OK" or SHOUTcast's "ICY 200 OK"
            val code = status.split(' ').getOrNull(1)?.toIntOrNull() ?: throw IOException("Unexpected reply: ${status.take(60)}")
            val out = LinkedHashMap<String, MutableList<String>>()
            while (true) {
                val line = readLine(input) ?: break
                if (line.isEmpty()) break
                val colon = line.indexOf(':')
                if (colon > 0) out.getOrPut(line.substring(0, colon).trim().lowercase()) { ArrayList() } += line.substring(colon + 1).trim()
            }
            val length = out["content-length"]?.firstOrNull()?.toLongOrNull() ?: -1L
            val chunked = out["transfer-encoding"]?.any { it.contains("chunked", true) } == true
            val body: InputStream = when {
                chunked -> Chunked(input)
                length >= 0 -> Limited(input, length)
                else -> input
            }
            return Response(code, out, body, socket, url)
        } catch (e: Exception) {
            try {
                socket.close()
            } catch (_: Exception) {
            }
            throw e as? IOException ?: IOException(e.message ?: e.javaClass.simpleName, e)
        }
    }

    /** A small text file (a .pls / .m3u you linked), at most [max] bytes. */
    fun fetchText(url: String, max: Int = 64 * 1024): String {
        if (url.startsWith("https://", true)) {
            // https goes through the normal stack (system certificates, network security config).
            val conn = URL(url).openConnection() as HttpsURLConnection
            try {
                conn.connectTimeout = 8_000
                conn.readTimeout = 10_000
                conn.setRequestProperty("User-Agent", "StellarDisc")
                if (conn.responseCode !in 200..299) throw IOException("The link said ${conn.responseCode}")
                return readCapped(conn.inputStream, max)
            } finally {
                conn.disconnect()
            }
        }
        open(url).use { r ->
            if (r.code !in 200..299) throw IOException("The link said ${r.code}")
            return readCapped(r.body, max)
        }
    }

    private fun readCapped(input: InputStream, max: Int): String {
        val buf = ByteArray(max)
        var n = 0
        while (n < max) {
            val got = input.read(buf, n, max - n)
            if (got < 0) break
            n += got
        }
        return String(buf, 0, n, Charsets.UTF_8)
    }

    private fun readLine(input: InputStream): String? {
        val sb = StringBuilder()
        while (true) {
            val b = input.read()
            if (b == -1) return if (sb.isEmpty()) null else sb.toString()
            if (b == '\n'.code) return sb.toString().trimEnd('\r')
            sb.append(b.toChar())
            if (sb.length > 8192) throw IOException("Header line too long")
        }
    }

    private class Limited(input: InputStream, private var left: Long) : FilterInputStream(input) {
        override fun read(): Int {
            if (left <= 0) return -1
            val b = super.read()
            if (b >= 0) left--
            return b
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (left <= 0) return -1
            val n = super.read(b, off, minOf(len.toLong(), left).toInt())
            if (n > 0) left -= n
            return n
        }
    }

    /** Decodes "Transfer-Encoding: chunked" (some HLS and Icecast servers use it). */
    private class Chunked(private val input: InputStream) : InputStream() {
        private var left = 0L
        private var done = false

        private fun nextChunk(): Boolean {
            if (done) return false
            if (left > 0) return true
            val line = readLine(input) ?: run { done = true; return false }
            val size = line.substringBefore(';').trim().ifEmpty { readLine(input)?.substringBefore(';')?.trim() ?: "0" }
            left = size.toLongOrNull(16) ?: throw IOException("Bad chunk size")
            if (left == 0L) {
                done = true
                return false
            }
            return true
        }

        override fun read(): Int {
            if (!nextChunk()) return -1
            val b = input.read()
            if (b >= 0) {
                left--
                if (left == 0L) readLine(input) // the CRLF after each chunk
            }
            return b
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (len == 0) return 0
            if (!nextChunk()) return -1
            val n = input.read(b, off, minOf(len.toLong(), left).toInt())
            if (n > 0) {
                left -= n
                if (left == 0L) readLine(input)
            }
            return n
        }

        private fun readLine(i: InputStream): String? {
            val sb = StringBuilder()
            while (true) {
                val c = i.read()
                if (c == -1) return if (sb.isEmpty()) null else sb.toString()
                if (c == '\n'.code) return sb.toString().trimEnd('\r')
                sb.append(c.toChar())
                if (sb.length > 1024) throw IOException("Chunk header too long")
            }
        }
    }
}
