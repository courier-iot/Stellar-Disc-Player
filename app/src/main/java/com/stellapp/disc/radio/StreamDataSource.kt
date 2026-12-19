package com.stellapp.disc.radio

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.TransferListener
import java.io.IOException

/**
 * Plays plain-http radio streams through [RadioHttp] (see why there). Sends Media3's
 * "Icy-MetaData: 1" request and hands back the headers, so song titles still come through.
 */
@OptIn(UnstableApi::class)
class PlainStreamDataSource(private val userAgent: String) : BaseDataSource(/* isNetwork = */ true) {
    private var response: RadioHttp.Response? = null
    private var uri: Uri? = null
    private var opened = false

    override fun open(dataSpec: DataSpec): Long {
        uri = dataSpec.uri
        transferInitializing(dataSpec)
        val headers = LinkedHashMap<String, String>()
        headers["User-Agent"] = userAgent
        headers.putAll(dataSpec.httpRequestHeaders)
        val r = RadioHttp.open(dataSpec.uri.toString(), headers, rangeFrom = dataSpec.position)
        if (r.code !in 200..299) {
            r.close()
            throw IOException("The station said ${r.code}")
        }
        response = r
        uri = Uri.parse(r.url)
        opened = true
        transferStarted(dataSpec)
        val length = r.contentLength
        return if (length >= 0) length else C.LENGTH_UNSET.toLong()
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        val r = response ?: throw IOException("Not open")
        val n = r.body.read(buffer, offset, length)
        if (n == -1) return C.RESULT_END_OF_INPUT
        bytesTransferred(n)
        return n
    }

    override fun getUri(): Uri? = uri

    override fun getResponseHeaders(): Map<String, List<String>> = response?.headers ?: emptyMap()

    override fun close() {
        try {
            response?.close()
        } finally {
            response = null
            if (opened) {
                opened = false
                transferEnded()
            }
        }
    }
}

/** http:// goes to [PlainStreamDataSource]; https:// keeps Media3's normal source. */
@OptIn(UnstableApi::class)
class StreamDataSource(private val plain: DataSource, private val secure: DataSource) : DataSource {
    private var current: DataSource? = null

    override fun addTransferListener(transferListener: TransferListener) {
        plain.addTransferListener(transferListener)
        secure.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        val source = if (dataSpec.uri.scheme.equals("http", ignoreCase = true)) plain else secure
        current = source
        return source.open(dataSpec)
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
        (current ?: throw IOException("Not open")).read(buffer, offset, length)

    override fun getUri(): Uri? = current?.uri

    override fun getResponseHeaders(): Map<String, List<String>> = current?.responseHeaders ?: emptyMap()

    override fun close() {
        try {
            current?.close()
        } finally {
            current = null
        }
    }

    class Factory(private val userAgent: String) : DataSource.Factory {
        private val secure = DefaultHttpDataSource.Factory()

        override fun createDataSource(): DataSource = StreamDataSource(PlainStreamDataSource(userAgent), secure.createDataSource())
    }
}
