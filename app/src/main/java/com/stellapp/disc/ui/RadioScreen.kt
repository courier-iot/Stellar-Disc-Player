package com.stellapp.disc.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stellapp.disc.PlayerViewModel
import com.stellapp.disc.radio.RadioDirectory
import com.stellapp.disc.radio.RadioQuery
import com.stellapp.disc.radio.RadioResolve
import com.stellapp.disc.radio.RadioSource
import com.stellapp.disc.radio.RadioStation
import com.stellapp.disc.radio.RadioStore
import com.stellapp.disc.ui.theme.Mono
import com.stellapp.disc.ui.theme.PanelSolid
import com.stellapp.disc.ui.theme.TextHi
import com.stellapp.disc.ui.theme.TextLo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.URL
import java.util.Locale
import javax.net.ssl.HttpsURLConnection

private enum class RadioTab(val label: String) { DISCOVER("DISCOVER"), FAVOURITES("★ FAVOURITES"), YOURS("YOUR LINKS"), RECENT("RECENT") }

private sealed interface RadioLoad {
    data object Loading : RadioLoad
    data class Ready(val stations: List<RadioStation>) : RadioLoad
    data object Failed : RadioLoad
}

/**
 * Radio: one directory merged from Radio Browser, SomaFM and Icecast, plus your favourites,
 * links you add yourself, and what you played recently.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun RadioScreen(vm: PlayerViewModel, animate: Boolean, onClose: () -> Unit, onOpenPlayer: () -> Unit) {
    val context = LocalContext.current
    val primary = MaterialTheme.colorScheme.primary
    val state by vm.state.collectAsStateWithLifecycle()
    val favourites by RadioStore.favourites.collectAsStateWithLifecycle()
    val mine by RadioStore.mine.collectAsStateWithLifecycle()
    val recent by RadioStore.recent.collectAsStateWithLifecycle()
    val fails by RadioStore.fails.collectAsStateWithLifecycle()
    BackHandler(onBack = onClose)

    var tab by rememberSaveable { mutableStateOf(RadioTab.DISCOVER) }
    var text by rememberSaveable { mutableStateOf("") }
    var tag by rememberSaveable { mutableStateOf("") }
    var nearMe by rememberSaveable { mutableStateOf(false) }
    var source by rememberSaveable { mutableStateOf<RadioSource?>(null) }
    var retry by remember { mutableStateOf(0) }
    var adding by remember { mutableStateOf(false) }
    var menuFor by remember { mutableStateOf<RadioStation?>(null) }
    val country = remember { Locale.getDefault().country.uppercase().takeIf { it.length == 2 } ?: "" }

    val tags by produceState(RadioDirectory.DEFAULT_TAGS) { value = RadioDirectory.topTags() }
    val load by produceState<RadioLoad>(RadioLoad.Loading, text, tag, nearMe, source, retry) {
        value = RadioLoad.Loading
        delay(if (text.isNotBlank()) 450 else 0) // wait for typing to settle
        val q = RadioQuery(text = text, tag = tag, countryCode = if (nearMe) country else "", source = source)
        value = try {
            RadioLoad.Ready(RadioDirectory.search(context.applicationContext, q))
        } catch (e: Exception) {
            RadioLoad.Failed
        }
    }

    val playingId = state.current?.radioId
    val onPlay: (RadioStation) -> Unit = { vm.playRadio(it) }

    Box(Modifier.fillMaxSize()) {
        Starfield(Modifier.fillMaxSize(), animate = animate, speed = 0.4f)
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Row(Modifier.padding(start = 4.dp, end = 12.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = TextHi)
                }
                Text("RADIO", style = neonTitleStyle(20), modifier = Modifier.weight(1f))
                if (playingId != null) {
                    NeonChip("● ON AIR", true, onOpenPlayer)
                    Spacer(Modifier.width(8.dp))
                }
                NeonChip("+ ADD", false) { adding = true }
            }

            Row(
                Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                RadioTab.entries.forEach { t -> NeonChip(t.label, tab == t) { tab = t } }
            }

            when (tab) {
                RadioTab.DISCOVER -> {
                    NeonTextField(
                        text,
                        { text = it },
                        placeholder = "Search stations or genres",
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                    Row(
                        Modifier
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        NeonChip("ALL", source == null) { source = null }
                        NeonChip("RADIO BROWSER", source == RadioSource.RADIO_BROWSER) { source = RadioSource.RADIO_BROWSER }
                        NeonChip("SOMAFM", source == RadioSource.SOMAFM) { source = RadioSource.SOMAFM }
                        NeonChip("ICECAST", source == RadioSource.ICECAST) { source = RadioSource.ICECAST }
                        if (country.isNotEmpty()) NeonChip("📍 NEAR ME · $country", nearMe) { nearMe = !nearMe }
                    }
                    Row(
                        Modifier
                            .horizontalScroll(rememberScrollState())
                            .padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        tags.forEach { t -> NeonChip(t.uppercase(), tag == t) { tag = if (tag == t) "" else t } }
                    }
                    when (val l = load) {
                        RadioLoad.Loading -> Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = primary)
                        }
                        RadioLoad.Failed -> EmptyState(
                            "📡", "NO SIGNAL",
                            "Couldn't reach the station directories. Check your connection and try again.",
                            actionLabel = "TRY AGAIN", onAction = { retry++ },
                        )
                        is RadioLoad.Ready -> {
                            val shown = remember(l.stations, fails, favourites) { l.stations.filterNot { RadioStore.unreliable(it) } }
                            val hidden = l.stations.size - shown.size
                            if (shown.isEmpty()) {
                                EmptyState(
                                    "📻", "NOTHING ON THIS BAND",
                                    if (source == RadioSource.ICECAST) "Icecast's list is big: it downloads once a day. Try another search." else "No stations match. Try another word, genre or source.",
                                )
                            } else {
                                StationList(
                                    shown, playingId, state.isPlaying, favourites, onPlay, { menuFor = it },
                                    footer = if (hidden > 0) "$hidden station(s) hidden because they kept failing." else
                                        "Directories: Radio Browser (radio-browser.info), SomaFM and Icecast (dir.xiph.org).",
                                )
                            }
                        }
                    }
                }
                RadioTab.FAVOURITES -> if (favourites.isEmpty()) EmptyState(
                    "★", "NO FAVOURITES YET",
                    "Tap the star on any station, or ☆ SAVE STATION while it plays.",
                ) else StationList(favourites, playingId, state.isPlaying, favourites, onPlay, { menuFor = it })
                RadioTab.YOURS -> if (mine.isEmpty()) EmptyState(
                    "🔗", "ADD YOUR OWN",
                    "Paste a stream link, or a .pls / .m3u playlist link from a station's website.",
                    actionLabel = "+ ADD A STATION", onAction = { adding = true },
                ) else StationList(mine, playingId, state.isPlaying, favourites, onPlay, { menuFor = it })
                RadioTab.RECENT -> if (recent.isEmpty()) EmptyState(
                    "⏱", "NOTHING YET",
                    "Stations you play show up here.",
                ) else StationList(recent, playingId, state.isPlaying, favourites, onPlay, { menuFor = it })
            }
        }
    }

    if (adding) AddStationDialog(
        onDismiss = { adding = false },
        onAdded = { st, play ->
            RadioStore.addMine(st)
            adding = false
            tab = RadioTab.YOURS
            if (play) vm.playRadio(st)
        },
    )

    menuFor?.let { st ->
        StationMenu(st, onDismiss = { menuFor = null }, context = context)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun StationList(
    stations: List<RadioStation>,
    playingId: String?,
    playing: Boolean,
    favourites: List<RadioStation>,
    onPlay: (RadioStation) -> Unit,
    onMenu: (RadioStation) -> Unit,
    footer: String? = null,
) {
    val favIds = remember(favourites) { favourites.map { it.id }.toSet() }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        items(stations, key = { it.id }) { st ->
            StationRow(
                st,
                active = st.id == playingId,
                playing = playing,
                favourite = st.id in favIds,
                onClick = { onPlay(st) },
                onLongClick = { onMenu(st) },
            )
        }
        if (footer != null) item {
            Text(
                footer,
                color = TextLo,
                fontSize = 11.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun StationRow(st: RadioStation, active: Boolean, playing: Boolean, favourite: Boolean, onClick: () -> Unit, onLongClick: () -> Unit) {
    val primary = MaterialTheme.colorScheme.primary
    Row(
        Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .background(if (active) primary.copy(alpha = 0.08f) else androidx.compose.ui.graphics.Color.Transparent)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StationLogo(st, Modifier.size(48.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                st.name,
                color = if (active) primary else TextHi,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(st.subtitle, color = TextLo, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(st.source.label.uppercase(), color = TextLo.copy(alpha = 0.7f), fontFamily = Mono, fontSize = 9.sp, letterSpacing = 2.sp)
        }
        if (active) EqualizerBars(playing, primary, Modifier.size(20.dp))
        IconButton(onClick = { RadioStore.toggleFavourite(st) }) {
            Text(if (favourite) "★" else "☆", color = if (favourite) primary else TextLo, fontSize = 20.sp)
        }
    }
}

/** A station's logo from its own website (https only), or a planet if it has none. */
@Composable
private fun StationLogo(st: RadioStation, modifier: Modifier) {
    val bmp by produceState(LogoCache.peek(st.favicon), st.favicon) {
        if (value == null) value = LogoCache.load(st.favicon)
    }
    Box(modifier.clip(RoundedCornerShape(10.dp))) {
        val b = bmp
        if (b != null) Image(b, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        else PlanetPlaceholder(st.id.hashCode().toLong(), Modifier.fillMaxSize())
    }
}

private object LogoCache {
    private val cache = LruCache<String, ImageBitmap>(120)
    private val missing = java.util.Collections.synchronizedSet(HashSet<String>())

    fun peek(url: String?): ImageBitmap? = url?.let { cache.get(it) }

    suspend fun load(url: String?): ImageBitmap? = withContext(Dispatchers.IO) {
        if (url == null || !url.startsWith("https://", true) || url in missing) return@withContext null
        cache.get(url)?.let { return@withContext it }
        val bmp = try {
            val conn = URL(url).openConnection() as HttpsURLConnection
            try {
                conn.connectTimeout = 5_000
                conn.readTimeout = 8_000
                conn.setRequestProperty("User-Agent", "StellarDisc")
                if (conn.responseCode != 200 || conn.contentLength > 1_000_000) null
                else {
                    val bytes = conn.inputStream.use { input ->
                        val out = java.io.ByteArrayOutputStream()
                        val buf = ByteArray(16 * 1024)
                        while (out.size() < 1_000_000) {
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                        }
                        out.toByteArray()
                    }
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                    var sample = 1
                    while (bounds.outWidth / (sample * 2) >= 128 && bounds.outHeight / (sample * 2) >= 128) sample *= 2
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
                }
            } finally {
                conn.disconnect()
            }
        } catch (e: Exception) {
            null
        }
        if (bmp == null) {
            missing += url
            null
        } else bmp.asImageBitmap().also { cache.put(url, it) }
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun StationMenu(st: RadioStation, onDismiss: () -> Unit, context: Context) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = PanelSolid, contentColor = TextHi) {
        Text(st.name, style = neonTitleStyle(16), modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        if (st.description.isNotBlank()) Text(st.description, color = TextLo, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp))
        Spacer(Modifier.height(8.dp))
        SheetAction(if (RadioStore.isFavourite(st.id)) "★ Remove from favourites" else "☆ Add to favourites") {
            RadioStore.toggleFavourite(st)
            onDismiss()
        }
        st.homepage?.takeIf { it.startsWith("http") }?.let { home ->
            SheetAction("Open the station's website") {
                try {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(home)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (_: Exception) {
                }
                onDismiss()
            }
        }
        SheetAction("Copy stream link") {
            (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                .setPrimaryClip(ClipData.newPlainText("Stream", st.url))
            onDismiss()
        }
        if (st.source == RadioSource.MINE) {
            SheetAction("Remove this link", color = DangerRed) {
                RadioStore.removeMine(st.id)
                onDismiss()
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

/** Add your own station: a stream link or a .pls / .m3u link, a name, and an optional logo. */
@Composable
private fun AddStationDialog(onDismiss: () -> Unit, onAdded: (RadioStation, Boolean) -> Unit) {
    val primary = MaterialTheme.colorScheme.primary
    val scope = rememberCoroutineScope()
    var link by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var logo by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }

    fun go(play: Boolean) {
        if (busy) return
        busy = true
        problem = null
        scope.launch {
            when (val r = RadioResolve.fromLink(link, name, logo)) {
                is RadioResolve.Result.Ok -> onAdded(r.station, play)
                is RadioResolve.Result.Problem -> problem = r.message
            }
            busy = false
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .neonPanel(primary, glow = 20.dp, fill = PanelSolid)
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("ADD A STATION", style = neonTitleStyle(18))
            Text("A stream link, or a .pls / .m3u link from the station's website.", color = TextLo, fontSize = 12.sp)
            NeonTextField(link, { link = it }, placeholder = "https://… or http://…")
            NeonTextField(name, { name = it }, placeholder = "Name (optional)")
            NeonTextField(logo, { logo = it }, placeholder = "Logo link, https (optional)")
            problem?.let { Text(it, color = DangerRed, fontSize = 12.sp) }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                if (busy) CircularProgressIndicator(color = primary, modifier = Modifier.size(20.dp).padding(end = 8.dp))
                TextButton(onClick = onDismiss) { Text("CANCEL", color = TextLo, fontFamily = Mono, letterSpacing = 2.sp) }
                TextButton(onClick = { go(false) }) { Text("SAVE", color = primary, fontFamily = Mono, letterSpacing = 2.sp) }
                TextButton(onClick = { go(true) }) {
                    Text("SAVE & PLAY", color = primary, fontFamily = Mono, letterSpacing = 2.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
