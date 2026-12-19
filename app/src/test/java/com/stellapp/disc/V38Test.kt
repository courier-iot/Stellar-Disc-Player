package com.stellapp.disc

import com.stellapp.disc.net.NetGuard
import com.stellapp.disc.radio.RadioDirectory
import com.stellapp.disc.radio.RadioLinks
import com.stellapp.disc.radio.RadioMerge
import com.stellapp.disc.radio.RadioQuery
import com.stellapp.disc.radio.RadioSource
import com.stellapp.disc.radio.RadioStation
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** v3.8.0: radio directory parsing, merging, links and the network guard. */
class V38Test {

    @Test
    fun readsPlsPlaylists() {
        val pls = "[playlist]\nNumberOfEntries=2\nFile1=http://ice.example.com:8000/live\nTitle1=Example FM\nFile2=http://backup.example.com/live\n"
        assertEquals("http://ice.example.com:8000/live" to "Example FM", RadioLinks.parsePlaylist(pls))
    }

    @Test
    fun readsM3uPlaylists() {
        val m3u = "#EXTM3U\n#EXTINF:-1,Night Jazz\nhttps://stream.example.org/jazz.mp3\n"
        assertEquals("https://stream.example.org/jazz.mp3" to "Night Jazz", RadioLinks.parsePlaylist(m3u))
        assertNull(RadioLinks.parsePlaylist("#EXTM3U\n# nothing here\n"))
    }

    @Test
    fun knowsLinkKinds() {
        assertTrue(RadioLinks.isPlaylistUrl("https://example.com/listen.pls"))
        assertTrue(RadioLinks.isPlaylistUrl("http://example.com/a.m3u?x=1"))
        assertFalse(RadioLinks.isPlaylistUrl("https://example.com/live.m3u8"))
        assertTrue(RadioLinks.isHls("https://example.com/live.m3u8"))
        assertFalse(RadioLinks.isStreamUrl("ftp://example.com/x"))
        assertFalse(RadioLinks.isStreamUrl("javascript:alert(1)"))
    }

    @Test
    fun mergeDropsTheSameStreamListedTwice() {
        assertEquals(RadioMerge.key("HTTP://www.Ice1.Example.com:80/stream/;"), RadioMerge.key("https://ice1.example.com/stream"))
        val a = RadioStation("soma:x", "A", "https://ice1.example.com/stream", RadioSource.SOMAFM)
        val b = RadioStation("rb:y", "B", "http://ice1.example.com:80/stream/", RadioSource.RADIO_BROWSER)
        val c = RadioStation("rb:z", "C", "http://other.example.com/", RadioSource.RADIO_BROWSER)
        assertEquals(listOf("soma:x", "rb:z"), RadioMerge.merge(listOf(a), listOf(b, c)).map { it.id })
    }

    @Test
    fun stationsSurviveABackup() {
        val st = RadioStation("mine:1", "My FM", "http://my.example.com/live", RadioSource.MINE, tags = listOf("rock"), bitrate = 128, hls = false)
        assertEquals(st, RadioStation.fromJson(JSONObject(st.toJson().toString())))
        assertNull(RadioStation.fromJson(JSONObject().put("id", "x").put("u", "file:///sdcard/x")))
    }

    @Test
    fun parsesRadioBrowserAndSkipsBrokenStations() {
        val body = """[
          {"stationuuid":"abc","name":"CBC Radio One","url":"http://x/pls","url_resolved":"https://cbc.example.com/live","homepage":"https://cbc.ca",
           "favicon":"https://cbc.ca/i.png","tags":"news,talk","country":"Canada","countrycode":"ca","state":"Saskatchewan","codec":"MP3","bitrate":128,"votes":900,"hls":0,"lastcheckok":1},
          {"stationuuid":"dead","name":"Dead","url_resolved":"http://dead.example.com","lastcheckok":0}
        ]"""
        val list = RadioDirectory.parseRadioBrowser(body)
        assertEquals(1, list.size)
        val s = list.first()
        assertEquals("rb:abc", s.id)
        assertEquals("https://cbc.example.com/live", s.url)
        assertEquals(listOf("news", "talk"), s.tags)
        assertEquals("CA", s.countryCode)
        assertTrue(s.subtitle.contains("Saskatchewan, Canada"))
    }

    @Test
    fun parsesSomaFm() {
        val text = """{"channels":[{"id":"groovesalad","title":"Groove Salad","genre":"ambient|electronica","image":"https://api.somafm.com/img/gs.png","listeners":"1500"},
            {"id":"bad id!","title":"Nope"}]}"""
        val list = RadioDirectory.parseSomaFm(text)
        assertEquals(1, list.size)
        assertEquals("https://ice1.somafm.com/groovesalad-128-mp3", list.first().url)
        assertEquals(listOf("ambient", "electronica"), list.first().tags)
    }

    @Test
    fun readsIcecastEntriesAndSkipsVideo() {
        val ok = RadioDirectory.icecastEntry(mapOf("server_name" to "Lofi 24/7", "listen_url" to "http://ice.example.com/lofi", "server_type" to "audio/mpeg", "bitrate" to "192", "genre" to "lofi chill"))
        assertNotNull(ok)
        assertEquals("mp3", ok!!.codec)
        assertEquals(listOf("lofi", "chill"), ok.tags)
        assertNull(RadioDirectory.icecastEntry(mapOf("listen_url" to "http://ice.example.com/tv", "server_type" to "video/webm")))
    }

    @Test
    fun localFilterMatchesNameOrGenre() {
        val list = listOf(
            RadioStation("1", "Jazz Corner", "https://a.example/1", RadioSource.ICECAST, votes = 1),
            RadioStation("2", "Night Drive", "https://a.example/2", RadioSource.ICECAST, tags = listOf("synthwave"), votes = 5),
        )
        assertEquals(listOf("1"), RadioDirectory.filter(list, RadioQuery(text = "jazz")).map { it.id })
        assertEquals(listOf("2"), RadioDirectory.filter(list, RadioQuery(tag = "synth")).map { it.id })
    }

    @Test
    fun guardAllowsTheRadioDirectoriesOnly() {
        assertTrue(NetGuard.allowed("https://de1.api.radio-browser.info/json/stations/search?name=x"))
        assertTrue(NetGuard.allowed("https://all.api.radio-browser.info/json/servers"))
        assertTrue(NetGuard.allowed("https://somafm.com/channels.json"))
        assertTrue(NetGuard.allowed("https://dir.xiph.org/yp.xml"))
        assertFalse(NetGuard.allowed("https://evil.example/.api.radio-browser.info"))
        assertFalse(NetGuard.allowed("https://a.b.api.radio-browser.info/"))
        assertFalse(NetGuard.allowed("https://api.radio-browser.info.evil.example/"))
        assertFalse(NetGuard.allowed("http://de1.api.radio-browser.info/json"))
    }
}
