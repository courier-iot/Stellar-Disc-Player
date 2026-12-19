package com.stellapp.disc

import android.Manifest
import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.stellapp.disc.data.AppSettings
import com.stellapp.disc.data.FavStore
import com.stellapp.disc.data.LibraryTransfer
import com.stellapp.disc.lyrics.LyricsRepository
import com.stellapp.disc.uplink.UplinkSettings
import com.stellapp.disc.data.LinkStore
import com.stellapp.disc.data.MetaOverride
import com.stellapp.disc.data.MetaStore
import com.stellapp.disc.data.MusicRepository
import com.stellapp.disc.data.MusicVideos
import com.stellapp.disc.data.PlayStat
import com.stellapp.disc.data.PinStore
import com.stellapp.disc.data.PlayStats
import com.stellapp.disc.data.Taste
import com.stellapp.disc.data.TasteStore
import com.stellapp.disc.data.Playlist
import com.stellapp.disc.data.PlaylistStore
import com.stellapp.disc.data.Song
import com.stellapp.disc.data.toMediaItem
import com.stellapp.disc.data.toSong
import com.stellapp.disc.lyrics.Id3Lyrics
import com.stellapp.disc.lyrics.LrcLib
import com.stellapp.disc.lyrics.LrcParser
import com.stellapp.disc.lyrics.Lyrics
import com.stellapp.disc.lyrics.LyricsStore
import com.stellapp.disc.playback.PlaybackExtras
import com.stellapp.disc.playback.Rotation
import com.stellapp.disc.playback.UndoPlacement
import com.stellapp.disc.swap.MatchKind
import com.stellapp.disc.swap.RemoteTrack
import com.stellapp.disc.swap.ShareText
import com.stellapp.disc.swap.SongMatcher
import com.stellapp.disc.uplink.DlFormat
import com.stellapp.disc.uplink.DownloadOptions
import com.stellapp.disc.uplink.PlaylistTarget
import com.stellapp.disc.uplink.StreamInfo
import com.stellapp.disc.uplink.UplinkManager
import com.stellapp.disc.uplink.UplinkPrefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import kotlin.random.Random

/** One entry in the play queue. [index] is the position in the player's list. */
data class QueueEntry(val index: Int, val song: Song)

data class PlayerState(
    val current: Song? = null,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val shuffle: Boolean = false,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    /** Queue in the order it will actually play (follows shuffle). */
    val queue: List<QueueEntry> = emptyList(),
    val currentIndex: Int = -1,
    val speed: Float = 1f,
    val pitch: Float = 1f,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    val hasSubtitles: Boolean = false,
    val subtitlesOn: Boolean = true,
    /** A random rotation is running (the queue refills itself as you listen). */
    val rotating: Boolean = false,
    /** Radio: the song the station says is on right now ("Artist - Title"), if it says. */
    val liveTitle: String? = null,
)

class PlayerViewModel(app: Application) : AndroidViewModel(app) {

    private val prefs = app.getSharedPreferences("stellar_disc", Context.MODE_PRIVATE)
    private val ctx: Context get() = getApplication<Application>()

    // ---------- library ----------
    private var rawSongs: List<Song> = emptyList()
    private val _songs = MutableStateFlow<List<Song>>(emptyList())
    /** Visible library (custom tags applied, hidden folders removed). Includes videos. */
    val songs: StateFlow<List<Song>> = _songs.asStateFlow()

    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()
    private var loaded = false
    private var reloadPending = false
    private var pendingQueueIds: List<Long> = emptyList()

    private val _libraryReady = MutableStateFlow(false)
    val libraryReady: StateFlow<Boolean> = _libraryReady.asStateFlow()

    private val _hidden = MutableStateFlow(prefs.getStringSet(KEY_HIDDEN, emptySet())?.toSet() ?: emptySet())
    val hiddenFolders: StateFlow<Set<String>> = _hidden.asStateFlow()

    val playlists: StateFlow<List<Playlist>> = PlaylistStore.playlists
    val stats: StateFlow<Map<Long, PlayStat>> = PlayStats.stats
    val tastes: StateFlow<Map<Long, Taste>> = TasteStore.tastes
    val pinnedSongs: StateFlow<List<Long>> = PinStore.songs
    val pinnedPlaylists: StateFlow<List<String>> = PinStore.playlists

    /** Look-and-feel settings live in their own class; the flows are re-exposed here for the UI. */
    private val settings = AppSettings(prefs)
    private val uplinkSettings = UplinkSettings(prefs)

    /** true = the new home overview, false = the "under the hood" library view. */
    val modernHome: StateFlow<Boolean> = settings.modernHome

    private val _audioOnly = MutableStateFlow(prefs.getBoolean(KEY_AUDIO_ONLY, false))
    /** Play videos without the picture (saves battery). */
    val audioOnly: StateFlow<Boolean> = _audioOnly.asStateFlow()

    /** Scene drawn behind the now-playing screen. */
    val backdrop: StateFlow<com.stellapp.disc.ui.Backdrop> = settings.backdrop

    /** Now Playing with the centre disc/video faded out, so the backdrop shows in full. */
    val clearView: StateFlow<Boolean> = settings.clearView

    /** What the big hero card on Home shows. */
    val heroMode: StateFlow<HeroMode> = settings.heroMode

    private val _ytSignedIn = MutableStateFlow(UplinkManager.hasCookies(app))
    val ytSignedIn: StateFlow<Boolean> = _ytSignedIn.asStateFlow()

    // ---------- player ----------
    private val _state = MutableStateFlow(PlayerState())
    val state: StateFlow<PlayerState> = _state.asStateFlow()

    private val _player = MutableStateFlow<Player?>(null)
    val player: StateFlow<Player?> = _player.asStateFlow()

    private val _videoFullscreen = MutableStateFlow(false)
    val videoFullscreen: StateFlow<Boolean> = _videoFullscreen.asStateFlow()

    // ---------- settings ----------
    val accentIndex: StateFlow<Int> = settings.accent
    val animateBackground: StateFlow<Boolean> = settings.animate
    val lyricsAuto: StateFlow<Boolean> = settings.lyricsAuto
    val onboarded: StateFlow<Boolean> = settings.onboarded
    val btAutoplay: StateFlow<Boolean> = settings.btAutoplay
    val pureBlack: StateFlow<Boolean> = settings.pureBlack
    val uiStyle: StateFlow<com.stellapp.disc.ui.theme.UiStyle> = settings.uiStyle
    val inkAccent: StateFlow<Int> = settings.inkAccent
    val inkDark: StateFlow<Boolean> = settings.inkDark
    val favourites: StateFlow<List<Long>> = FavStore.ids

    private val _wifiOnly = MutableStateFlow(UplinkManager.wifiOnly(app))
    val wifiOnly: StateFlow<Boolean> = _wifiOnly.asStateFlow()

    /** Something that can be undone for a few seconds (shown with an UNDO button). */
    data class Undo(val label: String, val action: () -> Unit, val id: Long = System.nanoTime())

    private val _undo = MutableStateFlow<Undo?>(null)
    val undo: StateFlow<Undo?> = _undo.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    /** A short note to show at the bottom of the screen. */
    val message: StateFlow<String?> = _message.asStateFlow()

    private val lyricsRepo = LyricsRepository(app, viewModelScope) { post(it) }
    val lyricsVersion: StateFlow<Int> = lyricsRepo.version

    private val transfer = LibraryTransfer(
        ctx = app,
        scope = viewModelScope,
        settings = settings,
        allSongs = { rawSongs.map { MetaStore.apply(it) } },
        rawSongs = { rawSongs },
        visibleSongs = { _songs.value },
        songById = { songById[it.toString()] },
        setFade = { PlaybackExtras.setFade(it) },
        post = { post(it) },
    )

    // ---------- sharing ----------
    private val _sharedSwap = MutableStateFlow<String?>(null)
    val sharedSwap: StateFlow<String?> = _sharedSwap.asStateFlow()

    private val _sharedUrl = MutableStateFlow<String?>(null)
    val sharedUrl: StateFlow<String?> = _sharedUrl.asStateFlow()

    private var controller: MediaController? = null
    private var songById: Map<String, Song> = emptyMap()
    private val streams = HashMap<String, Song>()
    /** Radio stations played this session, by station id. */
    private val radioStations = HashMap<String, com.stellapp.disc.radio.RadioStation>()
    private var nextStreamId = -2_000_000L
    private var cachedQueue: List<QueueEntry> = emptyList()

    init {
        com.stellapp.disc.radio.RadioStore.init(app)
        viewModelScope.launch {
            UplinkManager.finished.collect { batch ->
                if (batch.queue) pendingQueueIds = pendingQueueIds + batch.songIds
                loadLibrary(force = true)
            }
        }
        viewModelScope.launch {
            MetaStore.overrides.collect { if (loaded) publish() }
        }
        // A saved YouTube sign-in that can't be unlocked any more: say so, rather than failing quietly.
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) { UplinkManager.verifySignIn(ctx) }
            if (!ok) {
                _ytSignedIn.value = false
                post("Your YouTube sign-in was reset by a system change. Sign in again in Settings → Uplink.")
            }
        }

        viewModelScope.launch {
            val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
            val c = try {
                MediaController.Builder(app, token).buildAsync().await()
            } catch (e: Exception) {
                return@launch
            }
            controller = c
            _player.value = c
            pendingPlay?.let { (q, f) -> pendingPlay = null; playFromSearch(c, q, f) }
            applyAudioOnly(c)
            c.addListener(object : Player.Listener {
                override fun onEvents(player: Player, events: Player.Events) {
                    if (events.contains(Player.EVENT_MEDIA_ITEM_TRANSITION) && player.playWhenReady) {
                        // Streams and radio have made-up negative ids: they don't count as plays.
                        player.currentMediaItem?.mediaId?.toLongOrNull()?.takeIf { it >= 0 }?.let { PlayStats.record(it) }
                    }
                    if (events.contains(Player.EVENT_IS_PLAYING_CHANGED) && player.isPlaying) {
                        currentRadioId()?.let { com.stellapp.disc.radio.RadioStore.worked(it) }
                    }
                    sync(
                        rebuildQueue = events.containsAny(
                            Player.EVENT_TIMELINE_CHANGED,
                            Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,
                        )
                    )
                }

                override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                    // A station that keeps failing is hidden from the directory after a few tries.
                    currentRadioId()?.let {
                        com.stellapp.disc.radio.RadioStore.failed(it)
                        post("This station isn't answering right now")
                    }
                }
            })
            sync(rebuildQueue = true)

            while (isActive) {
                if (c.isPlaying) {
                    _state.update {
                        it.copy(
                            positionMs = c.currentPosition.coerceAtLeast(0L),
                            durationMs = c.duration.takeIf { d -> d > 0 } ?: it.durationMs,
                        )
                    }
                }
                delay(250)
            }
        }
    }

    // ================= library =================

    fun hasVideoAccess(): Boolean {
        val perm = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_VIDEO else Manifest.permission.READ_EXTERNAL_STORAGE
        return ContextCompat.checkSelfPermission(ctx, perm) == PackageManager.PERMISSION_GRANTED
    }

    fun loadLibrary(force: Boolean = false) {
        if (loaded && !force) return
        if (_loading.value) {
            if (force) reloadPending = true
            return
        }
        viewModelScope.launch {
            _loading.value = true
            rawSongs = try {
                MusicRepository.loadSongs(ctx, allVideos = hasVideoAccess())
            } catch (e: Exception) {
                emptyList()
            }
            loaded = true
            publish()
            _loading.value = false
            _libraryReady.value = true

            if (pendingQueueIds.isNotEmpty()) {
                val ids = pendingQueueIds
                pendingQueueIds = emptyList()
                enqueueSongs(ids)
            }
            if (reloadPending) {
                reloadPending = false
                loadLibrary(force = true)
            }
        }
    }

    private fun publish() {
        val hidden = _hidden.value
        MusicVideos.load(ctx)
        val all = rawSongs.map { MetaStore.apply(it) }.map { if (it.isVideo && MusicVideos.counts(it)) it.copy(asMusic = true) else it }
        songById = all.associateBy { it.id.toString() }
        _songs.value = all.filter { it.folder !in hidden }
        Rotation.resumeIfSaved(ctx, _songs.value.filter { it.playsAsMusic && !it.isStream }.map { it.toMediaItem() })
        sync(rebuildQueue = true)
    }

    fun hideFolder(folder: String) {
        val next = _hidden.value + folder
        _hidden.value = next
        prefs.edit().putStringSet(KEY_HIDDEN, next).apply()
        publish()
        post("Folder hidden. Unhide it in Settings.")
    }

    fun unhideFolder(folder: String) {
        val next = _hidden.value - folder
        _hidden.value = next
        prefs.edit().putStringSet(KEY_HIDDEN, next).apply()
        publish()
    }

    /** After the system deleted files: drop them from playlists and rescan. */
    fun afterDelete(ids: List<Long>) {
        playlists.value.forEach { p -> ids.forEach { id -> if (id in p.songIds) PlaylistStore.removeSong(p.id, id) } }
        FavStore.remove(ids)
        loadLibrary(force = true)
        post("Deleted ${ids.size} file(s)")
    }

    // ================= playback =================

    /** Plays [list] starting at [index]. Pass [shuffle] to force shuffle on/off; null keeps the current setting. */
    fun playList(list: List<Song>, index: Int, shuffle: Boolean? = null) {
        val c = controller ?: return
        if (list.isEmpty()) return
        Rotation.stop(ctx)
        shuffle?.let { c.shuffleModeEnabled = it }
        c.setMediaItems(list.map { it.toMediaItem() }, index.coerceIn(0, list.lastIndex), 0L)
        c.prepare()
        c.play()
    }

    /**
     * A single song picked on its own (not "play playlist"): play it, then keep going with a
     * random rotation from the rest of the music library. No rules, just a random shuffle.
     */
    fun playSong(song: Song) {
        if (song.isStream || !song.playsAsMusic) {
            playList(listOf(song), 0)
            return
        }
        val c = controller ?: return
        // A rolling queue of 150 random songs: after song 50 the oldest drops off and a new one
        // is dealt onto the end, cycling through the whole library (see playback/Rotation.kt).
        val library = _songs.value.filter { it.playsAsMusic && !it.isStream && it.id != song.id }.map { it.toMediaItem() }
        val items = Rotation.start(ctx, song.toMediaItem(), library)
        c.shuffleModeEnabled = false
        c.setMediaItems(items, 0, 0L)
        c.prepare()
        c.play()
    }

    /** Plays [first], then the rest of [list] in a fresh random order. */
    fun playShuffledFrom(list: List<Song>, first: Song) {
        val rest = list.filter { it.id != first.id }.shuffled()
        playList(listOf(first) + rest, 0, shuffle = false)
    }

    fun shuffleAll(list: List<Song>) {
        if (list.isEmpty()) return
        playList(list, Random.nextInt(list.size), shuffle = true)
    }

    fun enqueueSongs(ids: List<Long>) {
        val c = controller ?: return
        val list = ids.mapNotNull { songById[it.toString()] }
        if (list.isEmpty()) return
        if (c.mediaItemCount == 0) playList(list, 0) else c.addMediaItems(list.map { it.toMediaItem() })
    }

    fun playNext(song: Song) {
        val c = controller ?: return
        if (c.mediaItemCount == 0) {
            playList(listOf(song), 0)
        } else {
            c.addMediaItem((c.currentMediaItemIndex + 1).coerceAtMost(c.mediaItemCount), song.toMediaItem())
        }
    }

    fun togglePlay() {
        val c = controller ?: return
        if (c.isPlaying) {
            c.pause()
        } else {
            if (c.playbackState == Player.STATE_IDLE) c.prepare()
            if (c.playbackState == Player.STATE_ENDED) c.seekToDefaultPosition()
            c.play()
        }
    }

    fun next() { controller?.seekToNext() }

    fun previous() { controller?.seekToPrevious() }

    /** Swipe on Now Playing: jump a whole track. Returns false when there's nothing that way. */
    fun swipeTrack(forward: Boolean): Boolean {
        val c = controller ?: return false
        return if (forward) {
            if (!c.hasNextMediaItem()) return false
            c.seekToNextMediaItem()
            true
        } else {
            if (!c.hasPreviousMediaItem()) {
                c.seekTo(0L)
                return false
            }
            c.seekToPreviousMediaItem()
            true
        }
    }

    fun seekTo(positionMs: Long) {
        val c = controller ?: return
        c.seekTo(positionMs)
        _state.update { it.copy(positionMs = positionMs) }
    }

    fun seekBy(deltaMs: Long) {
        val c = controller ?: return
        val dur = c.duration.takeIf { it > 0 } ?: Long.MAX_VALUE
        seekTo((c.currentPosition + deltaMs).coerceIn(0L, dur))
    }

    fun toggleShuffle() {
        val c = controller ?: return
        if (Rotation.active && !c.shuffleModeEnabled) post("Already random. Reshuffled the songs coming up.")
        c.shuffleModeEnabled = !c.shuffleModeEnabled
    }

    fun cycleRepeat() {
        val c = controller ?: return
        c.repeatMode = when (c.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    fun playQueueIndex(index: Int) {
        val c = controller ?: return
        c.seekToDefaultPosition(index)
        c.play()
    }

    fun moveQueueItem(from: Int, to: Int) {
        val c = controller ?: return
        if (from !in 0 until c.mediaItemCount || to !in 0 until c.mediaItemCount) return
        c.moveMediaItem(from, to)
    }

    fun removeQueueItem(index: Int) {
        val c = controller ?: return
        if (index !in 0 until c.mediaItemCount) return
        val item = c.getMediaItemAt(index)
        // Remember its neighbours, so undo puts it back in the right spot even if the queue moved on.
        val before = if (index > 0) c.getMediaItemAt(index - 1).mediaId else null
        val after = if (index + 1 < c.mediaItemCount) c.getMediaItemAt(index + 1).mediaId else null
        c.removeMediaItem(index)
        offerUndo("Removed from the queue") {
            controller?.let { cc ->
                val ids = (0 until cc.mediaItemCount).map { cc.getMediaItemAt(it).mediaId }
                cc.addMediaItem(UndoPlacement.position(ids, before, after, index), item)
            }
        }
    }

    fun setSpeed(speed: Float) {
        controller?.setPlaybackSpeed(speed)
        _state.update { it.copy(speed = speed) }
    }

    /** Pitch without changing speed (1.0 = normal). */
    fun setPitch(pitch: Float) {
        val c = controller ?: return
        val p = pitch.coerceIn(0.5f, 2f)
        c.playbackParameters = androidx.media3.common.PlaybackParameters(c.playbackParameters.speed, p)
        _state.update { it.copy(pitch = p) }
    }

    /** Loads one of your saved sounds, including its speed and pitch. */
    fun applySound(p: com.stellapp.disc.playback.AudioFx.SoundPreset) {
        com.stellapp.disc.playback.AudioFx.applyCustom(p)
        controller?.let { c ->
            c.playbackParameters = androidx.media3.common.PlaybackParameters(p.speed.coerceIn(0.25f, 3f), p.pitch.coerceIn(0.5f, 2f))
        }
        _state.update { it.copy(speed = p.speed, pitch = p.pitch) }
        post("Sound \"${p.name}\" loaded")
    }

    fun saveSound(name: String) {
        com.stellapp.disc.playback.AudioFx.saveCustom(name, _state.value.speed, _state.value.pitch)
        post("Saved \"${name.trim().ifBlank { "My sound" }.take(24)}\"")
    }

    fun setSubtitles(on: Boolean) {
        val c = controller ?: return
        c.trackSelectionParameters = c.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !on)
            .build()
        _state.update { it.copy(subtitlesOn = on) }
    }

    fun setAudioOnly(on: Boolean) {
        _audioOnly.value = on
        prefs.edit().putBoolean(KEY_AUDIO_ONLY, on).apply()
        controller?.let { applyAudioOnly(it) }
    }

    private fun applyAudioOnly(c: MediaController) {
        c.trackSelectionParameters = c.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, _audioOnly.value)
            .build()
    }

    fun setModernHome(on: Boolean) = settings.setModernHome(on)
    fun setBackdrop(b: com.stellapp.disc.ui.Backdrop) = settings.setBackdrop(b)
    fun setClearView(on: Boolean) = settings.setClearView(on)
    fun setHeroMode(m: HeroMode) = settings.setHeroMode(m)
    val heroHidden: StateFlow<Boolean> = settings.heroHidden
    val heroList: StateFlow<String> = settings.heroList
    fun setHeroHidden(on: Boolean) = settings.setHeroHidden(on)
    fun setHeroList(key: String) = settings.setHeroList(key)

    fun togglePinSong(id: Long) = PinStore.toggleSong(id)

    /** Count one video (or its whole folder) as music, so it joins shuffle mixes. */
    fun setVideoAsMusic(song: Song, on: Boolean, wholeFolder: Boolean = false) {
        if (wholeFolder) MusicVideos.setFolder(ctx, song.folder, on) else MusicVideos.setOne(ctx, song.id, on)
        publish()
        post(
            when {
                wholeFolder && on -> "Videos in \"${song.folder.substringAfterLast('/')}\" now count as music"
                wholeFolder -> "That folder's videos are videos again"
                on -> "This video now counts as music"
                else -> "This video no longer counts as music"
            }
        )
    }
    fun togglePinPlaylist(id: String) = PinStore.togglePlaylist(id)

    fun importYtCookies(uri: Uri) {
        viewModelScope.launch {
            val error = UplinkManager.importCookies(ctx, uri)
            _ytSignedIn.value = UplinkManager.hasCookies(ctx)
            post(error ?: "YouTube sign-in saved. Uplink will use it.")
        }
    }

    fun clearYtCookies() {
        UplinkManager.clearCookies(ctx)
        try {
            android.webkit.CookieManager.getInstance().removeAllCookies(null)
        } catch (_: Exception) {
        }
        _ytSignedIn.value = false
        post("Signed out of YouTube")
    }

    /** From the in-app sign-in screen: the browser's YouTube cookies. */
    fun saveYtSignIn(rawCookies: String) {
        if (rawCookies.isBlank()) {
            post("No YouTube sign-in found")
            return
        }
        UplinkManager.saveCookies(ctx, com.stellapp.disc.ui.toNetscapeCookies(rawCookies))
        _ytSignedIn.value = true
        post("Signed in. Uplink will use your YouTube account.")
    }

    // ----- yt-dlp engine -----
    val hasJsRuntime: Boolean get() = UplinkManager.jsRuntimePath(ctx) != null

    private val _nightly = MutableStateFlow(UplinkManager.useNightly(app))
    val nightly: StateFlow<Boolean> = _nightly.asStateFlow()

    fun setNightly(on: Boolean) {
        UplinkManager.setNightly(ctx, on)
        _nightly.value = on
    }

    fun ytdlpGlobalOptions(): String = UplinkManager.globalOptions(ctx)

    fun setYtdlpGlobalOptions(text: String) {
        UplinkManager.setGlobalOptions(ctx, text.trim())
        val unsafe = UplinkManager.unsafeOptions(ctx, text)
        post(
            if (unsafe.isEmpty()) "Saved. These options now apply to every download."
            else "Saved, but ${unsafe.joinToString()} will be ignored (blocked for safety${if (UplinkManager.strictOptions(ctx)) ", or not on the strict list" else ""})."
        )
    }

    fun setVideoFullscreen(on: Boolean) {
        _videoFullscreen.value = on
    }

    // sleep timer & fades live in the playback service
    fun setSleep(minutes: Int) = PlaybackExtras.setSleep(minutes)
    fun setSleepEndOfTrack() = PlaybackExtras.setSleepEndOfTrack()
    fun cancelSleep() = PlaybackExtras.cancelSleep()
    fun setFade(seconds: Int) = PlaybackExtras.setFade(seconds)

    // ================= streams =================

    // ================= radio =================

    /** Tunes in to [st]. Live radio replaces the queue, like any stream. */
    fun playRadio(st: com.stellapp.disc.radio.RadioStation) {
        val id = nextStreamId--
        val s = Song(
            id = id,
            uri = Uri.parse(st.url),
            title = st.name,
            artist = st.subtitle,
            album = "Radio",
            albumId = -1L,
            durationMs = 0L,
            track = 0,
            dateAdded = 0L,
            streamPage = st.homepage ?: st.url,
            artUrl = st.favicon?.takeIf { it.startsWith("https://", true) },
            streamMime = if (st.hls) androidx.media3.common.MimeTypes.APPLICATION_M3U8 else null,
            radioId = st.id,
        )
        streams[id.toString()] = s
        radioStations[st.id] = st
        com.stellapp.disc.radio.RadioStore.played(st)
        playList(listOf(s), 0)
        viewModelScope.launch { com.stellapp.disc.radio.RadioDirectory.countPlay(st) }
    }

    private fun currentRadioId(): String? = controller?.currentMediaItem?.mediaId?.let { lookup(it) }?.radioId

    /** The station that's on, if radio is playing. */
    fun currentStation(): com.stellapp.disc.radio.RadioStation? = currentRadioId()?.let { radioStations[it] }

    /** Opens Uplink with a search for the song the station is playing. */
    fun findLiveSong() {
        val title = _state.value.liveTitle ?: return
        _sharedUrl.value = "ytsearch1:" + title.replace(Regex("\\s+"), " ").trim()
    }

    fun playStream(info: StreamInfo) {
        val id = nextStreamId--
        val s = Song(
            id = id,
            uri = Uri.parse(info.url),
            title = info.title,
            artist = info.artist,
            album = "Stream",
            albumId = -1L,
            durationMs = info.durationMs,
            track = 0,
            dateAdded = 0L,
            isVideo = info.isVideo,
            streamPage = info.page,
            artUrl = info.thumbnail,
            streamMime = info.mime,
        )
        streams[id.toString()] = s
        playList(listOf(s), 0)
    }

    /** Downloads the stream that's playing, using the saved Uplink format of the right kind. */
    fun saveStream(song: Song) {
        val page = song.streamPage ?: return
        val p = loadUplinkPrefs()
        val format = when {
            song.isVideo && p.format.isVideo -> p.format
            song.isVideo -> DlFormat.MP4
            !p.format.isVideo -> p.format
            else -> DlFormat.MP3
        }
        startDownload(
            DownloadOptions(
                url = page,
                format = format,
                audioKbps = p.audioKbps,
                maxHeight = p.maxHeight,
                wholePlaylist = false,
                embed = p.embed,
                target = PlaylistTarget.None,
                queueWhenDone = false,
                extraArgs = "",
                subtitles = p.subtitles,
                subLangs = p.subLangs,
            ),
            remember = false,
        )
        post("Saving \"${song.title}\" with Uplink…")
    }

    // ================= playlists =================

    fun createPlaylist(name: String): String = PlaylistStore.create(name)
    fun renamePlaylist(id: String, name: String) = PlaylistStore.rename(id, name)
    fun deletePlaylist(id: String) {
        val p = playlists.value.firstOrNull { it.id == id } ?: return
        PlaylistStore.delete(id)
        offerUndo("Deleted \"${p.name}\"") { PlaylistStore.restore(p) }
    }
    fun addToPlaylist(id: String, songIds: List<Long>) = PlaylistStore.addSongs(id, songIds)
    fun removeFromPlaylist(id: String, songId: Long) {
        val before = playlists.value.firstOrNull { it.id == id }?.songIds ?: return
        PlaylistStore.removeSong(id, songId)
        offerUndo("Removed from the playlist") { PlaylistStore.setSongs(id, before) }
    }

    fun removeManyFromPlaylist(id: String, songIds: Collection<Long>) {
        val before = playlists.value.firstOrNull { it.id == id }?.songIds ?: return
        PlaylistStore.setSongs(id, before - songIds.toSet())
        offerUndo("Removed ${songIds.size} from the playlist") { PlaylistStore.setSongs(id, before) }
    }

    // ================= favourites =================

    fun isFavourite(id: Long) = FavStore.isFav(id)

    fun toggleFavourite(song: Song) {
        if (song.isStream) return
        post(if (FavStore.toggle(song.id)) "♥ Added to Favourites" else "Removed from Favourites")
    }

    fun favouriteMany(ids: Collection<Long>) {
        FavStore.set(ids.toList() + FavStore.ids.value)
        post("♥ Added ${ids.size} to Favourites")
    }

    // ================= undo =================

    private fun offerUndo(label: String, action: () -> Unit) {
        _undo.value = Undo(label, action)
    }

    fun runUndo() {
        _undo.value?.action?.invoke()
        _undo.value = null
    }

    fun dismissUndo(id: Long) {
        if (_undo.value?.id == id) _undo.value = null
    }

    fun setBtAutoplay(on: Boolean) = settings.setBtAutoplay(on)
    fun setPureBlack(on: Boolean) = settings.setPureBlack(on)
    fun setUiStyle(style: com.stellapp.disc.ui.theme.UiStyle) = settings.setUiStyle(style)
    fun setInkAccent(index: Int) = settings.setInkAccent(index)
    fun setInkDark(on: Boolean) = settings.setInkDark(on)

    private val _strictOptions = MutableStateFlow(UplinkManager.strictOptions(app))
    val strictOptions: StateFlow<Boolean> = _strictOptions.asStateFlow()

    fun setStrictOptions(on: Boolean) {
        UplinkManager.setStrictOptions(ctx, on)
        _strictOptions.value = on
    }

    private val _solverFromGithub = MutableStateFlow(UplinkManager.solverFromGithub(app))
    val solverFromGithub: StateFlow<Boolean> = _solverFromGithub.asStateFlow()

    fun setSolverFromGithub(on: Boolean) {
        UplinkManager.setSolverFromGithub(ctx, on)
        _solverFromGithub.value = on
    }

    private val _assistantDownloads = MutableStateFlow(UplinkManager.assistantDownloads(app))
    val assistantDownloads: StateFlow<Boolean> = _assistantDownloads.asStateFlow()

    fun setAssistantDownloads(on: Boolean) {
        UplinkManager.setAssistantDownloads(ctx, on)
        _assistantDownloads.value = on
    }

    fun setWifiOnly(on: Boolean) {
        UplinkManager.setWifiOnly(ctx, on)
        _wifiOnly.value = on
    }

    // ================= tag editor =================

    fun setMeta(song: Song, title: String, artist: String, album: String) {
        val raw = rawSongs.firstOrNull { it.id == song.id } ?: song
        MetaStore.set(
            song.id,
            MetaOverride(
                title = title.trim().takeIf { it.isNotBlank() && it != raw.title },
                artist = artist.trim().takeIf { it.isNotBlank() && it != raw.artist },
                album = album.trim().takeIf { it.isNotBlank() && it != raw.album },
            ),
        )
        post("Info saved")
    }

    fun resetMeta(song: Song) {
        MetaStore.clear(song.id)
        MetaStore.clearCover(song.artKey)
        post("Back to the file's own info")
    }

    fun setCover(song: Song, uri: Uri) {
        viewModelScope.launch {
            val ok = MetaStore.setCover(ctx, song.artKey, uri)
            post(if (ok) "Cover updated" else "Couldn't use that image")
        }
    }

    // ================= lyrics =================

    suspend fun loadLyrics(song: Song, allowOnline: Boolean): Lyrics? = lyricsRepo.load(song, allowOnline)
    fun findLyricsOnline(song: Song) = lyricsRepo.findOnline(song)
    fun saveLyrics(song: Song, text: String) = lyricsRepo.save(song, text)
    suspend fun searchLyrics(title: String, artist: String): List<com.stellapp.disc.lyrics.LyricsHit> = lyricsRepo.searchManual(title, artist)
    fun importLyrics(song: Song, uri: Uri) = lyricsRepo.import(song, uri)
    fun removeLyrics(song: Song) = lyricsRepo.remove(song)

    // ================= backup & M3U =================

    fun exportBackup(uri: Uri) = transfer.exportBackup(uri)
    fun importBackup(uri: Uri) = transfer.importBackup(uri)

    // ---------- move to a new phone ----------

    /** Everything the old phone sends besides the files themselves. */
    fun moveExtras(): com.stellapp.disc.swap.MoveExtras = com.stellapp.disc.swap.MoveExtras(
        backup = { transfer.buildBackupText() },
        playlists = PlaylistStore.playlists.value.map { it.name to it.songIds },
        favIds = FavStore.ids.value.toSet(),
        plays = com.stellapp.disc.data.PlayStats.stats.value.mapValues { it.value.count },
    )

    /** On the new phone, after the files arrive: rescan, then restore playlists and settings. */
    fun restoreMovedBackup(text: String) {
        transfer.importBackupText(text) {
            withContext(Dispatchers.IO) {
                rawSongs = try {
                    MusicRepository.loadSongs(ctx, allVideos = hasVideoAccess())
                } catch (e: Exception) {
                    rawSongs
                }
            }
            loaded = true
            publish()
        }
    }
    fun exportM3u(playlistId: String, uri: Uri) = transfer.exportM3u(playlistId, uri)
    fun importM3u(uri: Uri, fileName: String?) = transfer.importM3u(uri, fileName)

    // ================= uplink & sharing =================

    fun handleShare(intent: Intent?) {
        if (intent?.action != Intent.ACTION_SEND) return
        val text = intent.getStringExtra(Intent.EXTRA_TEXT) ?: return
        if (ShareText.looksLikeList(text)) {
            _sharedSwap.value = text
            return
        }
        val url = Regex("""https?://\S+""").find(text)?.value ?: return
        _sharedUrl.value = url
    }

    /**
     * "Download Midnight City by M83" from Stella (action com.stellapp.disc.action.UPLINK): a link, or words to
     * search YouTube for, as music or video at an Autopilot quality. With "Let assistants start downloads" on
     * it goes straight into the queue; otherwise Uplink opens filled in and you tap Download.
     */
    fun handleUplinkRequest(intent: Intent?) {
        if (intent?.action != ACTION_UPLINK) return
        val link = intent.getStringExtra("url")?.trim().orEmpty()
        val words = intent.getStringExtra("query")?.trim().orEmpty()
        val url = when {
            link.startsWith("http://") || link.startsWith("https://") -> link
            words.isNotEmpty() -> "ytsearch1:" + words.take(200)
            else -> return
        }
        val saved = uplinkSettings.load()
        val video = when (intent.getStringExtra("kind")?.lowercase()) {
            "video" -> true
            "music", "audio" -> false
            else -> saved.simpleVideo
        }
        val quality = when (intent.getStringExtra("quality")?.lowercase()) {
            "best" -> com.stellapp.disc.uplink.SimpleQuality.BEST
            "balanced" -> com.stellapp.disc.uplink.SimpleQuality.BALANCED
            "saver", "data saver", "data_saver" -> com.stellapp.disc.uplink.SimpleQuality.SAVER
            else -> saved.simpleQuality
        }
        val play = intent.getBooleanExtra("queue_when_done", false)
        if (!UplinkManager.assistantDownloads(ctx)) {
            uplinkSettings.saveSimple(true, video, quality)   // Uplink opens on Autopilot with these choices
            _sharedUrl.value = url
            post("Check the details and tap Download")
            return
        }
        val preset = com.stellapp.disc.uplink.simplePreset(video, quality)
        startDownload(DownloadOptions(
            url = url, format = preset.format, audioKbps = preset.kbps, maxHeight = preset.maxHeight,
            wholePlaylist = com.stellapp.disc.uplink.LinkKind.of(url) == com.stellapp.disc.uplink.LinkKind.COLLECTION,
            embed = true, target = com.stellapp.disc.uplink.PlaylistTarget.None, queueWhenDone = play,
            extraArgs = "", subtitles = saved.subtitles, subLangs = saved.subLangs, skipExisting = true,
        ), remember = false)
        post("Uplink: downloading " + (if (words.isNotEmpty() && link.isEmpty()) "\"$words\"" else "the link") +
            (if (play) ", then adding it to your queue" else ""))
    }

    /** A play request waiting for the player to connect (the app was just opened to play something). */
    private var pendingPlay: Pair<String, String?>? = null

    /**
     * "Play X" from Stella or another assistant (android.media.action.MEDIA_PLAY_FROM_SEARCH): the player
     * service looks the request up in the library (see PlaybackService.onAddMediaItems) and plays it.
     */
    fun handlePlayRequest(intent: Intent?) {
        if (intent?.action != android.provider.MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH) return
        val query = intent.getStringExtra(android.app.SearchManager.QUERY).orEmpty()
        val focus = intent.getStringExtra(android.provider.MediaStore.EXTRA_MEDIA_FOCUS)
        val c = controller
        if (c == null) pendingPlay = query to focus else playFromSearch(c, query, focus)
    }

    private fun playFromSearch(c: MediaController, query: String, focus: String?) {
        val extras = android.os.Bundle().apply { if (focus != null) putString(android.provider.MediaStore.EXTRA_MEDIA_FOCUS, focus) }
        val item = androidx.media3.common.MediaItem.Builder()
            .setRequestMetadata(androidx.media3.common.MediaItem.RequestMetadata.Builder()
                .setSearchQuery(query).setExtras(extras).build())
            .build()
        c.setMediaItems(listOf(item))
        c.prepare()
        c.play()
        post(if (query.isBlank()) "Shuffling your library" else "Looking for \"$query\"…")
    }

    fun consumeSharedSwap() { _sharedSwap.value = null }

    fun consumeSharedUrl() { _sharedUrl.value = null }

    fun loadUplinkPrefs(): UplinkPrefs = uplinkSettings.load()
    fun saveUplinkSimple(simpleMode: Boolean, video: Boolean, quality: com.stellapp.disc.uplink.SimpleQuality) =
        uplinkSettings.saveSimple(simpleMode, video, quality)

    fun startDownload(options: DownloadOptions, remember: Boolean = true) {
        if (remember) uplinkSettings.save(options)
        val unsafe = UplinkManager.unsafeOptions(ctx, options.extraArgs)
        if (unsafe.isNotEmpty()) post("Skipping ${unsafe.joinToString()}: blocked for safety${if (UplinkManager.strictOptions(ctx)) " (strict options are on)" else ""}.")
        UplinkManager.enqueue(ctx, options)
    }

    // ================= settings =================

    fun setAccent(index: Int) = settings.setAccent(index)
    fun setAnimateBackground(on: Boolean) = settings.setAnimate(on)
    fun setLyricsAuto(on: Boolean) = settings.setLyricsAuto(on)
    fun setOnboarded() = settings.setOnboarded()

    fun post(text: String) {
        _message.value = text
    }

    fun consumeMessage() {
        _message.value = null
    }

    // ================= internals =================

    private fun lookup(mediaId: String): Song? = songById[mediaId] ?: streams[mediaId]

    private fun sync(rebuildQueue: Boolean) {
        val c = controller ?: return
        if (rebuildQueue) cachedQueue = buildQueue(c)
        val current = c.currentMediaItem?.let { lookup(it.mediaId) ?: it.toSong() }
        val size = c.videoSize
        // Radio stations send the current song in their stream (ICY); Media3 puts it in the metadata.
        val liveTitle = if (current?.isRadio == true) {
            val m = c.mediaMetadata
            val t = m.title?.toString()?.trim().orEmpty()
            val a = m.artist?.toString()?.trim().orEmpty()
            when {
                t.isEmpty() || t == current.title -> null
                a.isNotEmpty() && a != current.artist -> "$a - $t"
                else -> t
            }
        } else null
        _state.value = PlayerState(
            current = current,
            isPlaying = c.isPlaying,
            positionMs = c.currentPosition.coerceAtLeast(0L),
            durationMs = c.duration.takeIf { it > 0 } ?: (current?.durationMs ?: 0L),
            shuffle = c.shuffleModeEnabled,
            repeatMode = c.repeatMode,
            queue = cachedQueue,
            currentIndex = c.currentMediaItemIndex,
            speed = c.playbackParameters.speed,
            pitch = c.playbackParameters.pitch,
            videoWidth = size.width,
            videoHeight = size.height,
            hasSubtitles = c.currentTracks.containsType(C.TRACK_TYPE_TEXT),
            subtitlesOn = C.TRACK_TYPE_TEXT !in c.trackSelectionParameters.disabledTrackTypes,
            rotating = Rotation.active,
            liveTitle = liveTitle,
        )
    }

    private fun buildQueue(c: MediaController): List<QueueEntry> {
        val timeline = c.currentTimeline
        if (timeline.isEmpty) return emptyList()
        val out = ArrayList<QueueEntry>(timeline.windowCount)
        var i = timeline.getFirstWindowIndex(c.shuffleModeEnabled)
        while (i != C.INDEX_UNSET && out.size < timeline.windowCount) {
            if (i < c.mediaItemCount) {
                val item = c.getMediaItemAt(i)
                out += QueueEntry(i, lookup(item.mediaId) ?: item.toSong())
            }
            i = timeline.getNextWindowIndex(i, Player.REPEAT_MODE_OFF, c.shuffleModeEnabled)
        }
        return out
    }

    override fun onCleared() {
        _player.value = null
        controller?.release()
        controller = null
        super.onCleared()
    }

    private companion object {
        const val KEY_AUDIO_ONLY = "audio_only"
        const val KEY_HIDDEN = "hidden_folders"
        const val ACTION_UPLINK = "com.stellapp.disc.action.UPLINK"
    }
}

/** What the Home hero card represents. */
enum class HeroMode(val label: String, val blurb: String) {
    TOP_PICK("Top pick", "Learned from when and how you listen"),
    MOST_PLAYED("Most played", "Your most played song of all time"),
    PLAYLIST("Playlist", "A pinned or favourite playlist"),
    RARE("Rare listen", "Something you've played only once or twice"),
    FORGOTTEN("Forgotten gem", "Loved once, not heard in a while"),
    FRESH("Fresh arrival", "Newest addition to your library"),
    RANDOM("Random", "A surprise every time you open Home"),
    HOURLY("Hourly pick", "A new song every hour, on the hour"),
    TIME_OF_DAY("Time-of-day pick", "What you usually play at this time of day"),
    CHOSEN_LIST("From a playlist", "A random song from a playlist you choose; play shuffles the whole list"),
}
