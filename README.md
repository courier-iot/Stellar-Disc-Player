<div align="center">

<img src="store/icon.png" width="112" alt="Stellar Disc icon">

# ✦ Stellar Disc

### A music player from deep space.

Your songs, videos and playlists in one neon cockpit, or on a hand-inked manga page.<br>
It learns what you like, tunes in to radio from around the world, downloads with one tap and shares with friends over Wi-Fi.<br>
No ads. No account. No Google.

[![Latest release](https://img.shields.io/github/v/release/courier-iot/Stellar-Disc-Player?label=release&color=7c5cff)](https://github.com/courier-iot/Stellar-Disc-Player/releases/latest)
![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-3ddc84)
![No Google services](https://img.shields.io/badge/Google%20services-none-555555)
[![License: GPL-3.0](https://img.shields.io/badge/license-GPL--3.0-blue)](LICENSE)

**[Get started](#-get-started)** · **[What it does](#-what-stellar-disc-does)** · **[How it works](#-how-it-works)** · **[Changelog](CHANGELOG.md)**

</div>

---

## 💿 Meet Stellar Disc

> Tap one song you love. Stellar Disc plays it, then keeps going: a 150-song random rotation that deals new songs
> onto the end as you listen, cycling through your whole library before anything repeats.

Stellar Disc plays the music and videos already on your phone, and gets to know you as you go. It notices what you
finish, skip and replay, and builds mixes around that. When you want something new, share a link to it and **Uplink**
brings it in. When a friend wants your playlist, **Swap** sends it straight to their phone.

<div align="center">
<img src="store/screenshots/01-now-playing.png" width="300" alt="Now Playing with the moonlit city backdrop">
</div>

## ✨ What Stellar Disc does

<table>
<tr>
<td width="50%" valign="top">

**🎧 Made for your library**
Songs, albums, artists, folders and playlists, with a fast A–Z rail and search across everything. Videos can count
as music too, a single file or a whole folder.

**🧠 A home screen that learns**
Top picks and mixes such as *Late night rotation*, *On repeat* and *Forgotten in time*, shaped by what you play, skip
and finish. The hero card can pick by the hour, the time of day or from a playlist.

**∞ An endless rotation**
Tap any song and the queue never runs dry. The queue counter shows how many you've played and how many are ahead,
and shuffle reshuffles what's coming without stopping the loop.

**🎤 Lyrics that keep up**
From your files, `.lrc` files, lrclib.net or lyrics.ovh. Synced lyrics glide along with the line being sung lit up,
and a tap jumps there. Wrong match? Search by hand and pick the right one.

**👆 Gesture-first player**
Swipe the disc to skip, swipe up for lyrics, double-tap to pause, slide the right edge for volume. Every gesture is
in *Settings → Gestures & tips*.

</td>
<td width="50%" valign="top">

**📻 Radio from everywhere**
One directory built from Radio Browser, SomaFM and Icecast: search, pick a genre or tap *Near me*. Save favourites,
add any station's own link, and see the song that's on. Like it? *Find this song* sends it to Uplink.

**⬇️ Uplink: download with one tap**
Share a link from 1,000+ sites, pick *Music* or *Video* and *Best*, *Balanced* or *Data saver*. If something fails,
it tells you why in plain words. Power users get *Manual control*.

**📡 Swap: share with friends**
Show a QR code. On the same Wi-Fi, their phone checks what they already have and receives only the rest, end-to-end
encrypted. You compare a pairing code and tap Allow before anything is sent.

**📦 Move to a new phone**
Music, videos, playlists, favourites, play counts and settings, all in one go. You see whether it fits before
anything is sent.

**🎛️ The FX rack**
Equalizer and bass, surround, loudness, reverb, left/right balance, speed and pitch, volume levelling, crossfades and
a sleep timer. Save your own sounds beside the presets.

**🖼️ Two looks**
*Cyber*: animated space scenes, real NASA and Hubble imagery, or your own photo. *Ink & Screentone*: a manga page in
red, blue or black ink, on white or charcoal paper.

</td>
</tr>
</table>

### 🔌 Plays well with the rest of your phone

| | |
|---|---|
| **Radio** | Radio Browser · SomaFM · Icecast directory · any stream, `.pls` or `.m3u` link |
| **Controls** | Lock screen and notification (with ♥ and shuffle) · headphone and Bluetooth buttons · Bluetooth auto-play |
| **Home screen** | A resizable now-playing widget |
| **Voice** | "Play Bohemian Rhapsody", "play my Gym playlist" from Stella ([StellAI](https://github.com/courier-iot/StellAI)) and other assistants |
| **Stellar suite** | Shares what you're listening to with Hub Connect S, if you switch it on |
| **Files** | M3U import and export · full backups you keep yourself |

## 🔒 Private by design

- **Nothing to sign up for.** No account, no analytics, no ads, no Google services.
- **Only the sites it needs.** Lyric look-ups and the update check may only reach lrclib.net, lyrics.ovh and
  GitHub, over HTTPS. Plain-http traffic is switched off, and only your phone's built-in certificates are trusted.
- **Radio connects only where you tune.** The directories are fetched over HTTPS. A station's stream (and its
  logo, over HTTPS) comes from the station you picked; plain-http stations play over their own connection, which is
  the one exception to the http lockdown.
- **Swap needs your OK.** Transfers are end-to-end encrypted with a key that travels only inside the QR code. Each
  phone that scans it shows a pairing code, and nothing is sent until you tap Allow. Wrong codes get locked out, and
  sharing switches itself off when idle.
- **Your YouTube sign-in stays put.** It's encrypted with Android Keystore and never leaves the phone, not even in
  backups or transfers.
- **No cloud backup.** Backups are files you make and keep. [Full privacy notes](docs/PRIVACY.md).

## 🚀 Get started

**1. Download.** Open the [latest release](https://github.com/courier-iot/Stellar-Disc-Player/releases/latest) on your
phone and download `StellarDisc-vX.Y.Z.apk`, or install it from the Stellar app store.

**2. Install.** Open the file. If Android asks, allow installs from your browser (or the store).

**3. Allow access** to your music and videos, and to notifications for the playback controls.

**4. Press play.** Tap any song to start a rotation, or try *Settings → Gestures & tips* for the full tour.

The app checks for updates once a day and tells you when one is ready.

### 📱 What do I need?

| You have | Expect |
|---|---|
| A 64-bit phone on Android 9 or newer | Everything |
| A 64-bit phone on Android 8 | Everything except volume levelling and left/right balance |
| A 32-bit phone | Not supported (Uplink's engine is 64-bit only) |

## 🧩 How it works

```text
   You ── tap · swipe · voice ──►  🏠 Home   📚 Library   💿 Now Playing   🔗 Share sheet
                                              │
                                              ▼
   ┌──────────────────────────────── your phone ─────────────────────────────────┐
   │  Playback service (Media3): queue · ∞ rotation · FX rack · sleep · widget    │
   │      ├── Taste engine: plays, skips, finishes ──► mixes and hero picks       │
   │      ├── Uplink: yt-dlp + FFmpeg ──► Music/ and Movies/Stellar Disc          │
   │      ├── Lyrics: file tags · .lrc · lrclib.net · lyrics.ovh                  │
   │      └── Radio: Radio Browser · SomaFM · Icecast ──► live + now playing      │
   └──────────────────────────────────────────────────────────────────────────────┘
                                              │
              📡 Swap / Move ◄── QR code + pairing code + Allow ──► 📱 another phone
```

- **The rotation** keeps 150 songs queued. From song 51 on, each new song drops the oldest and deals a fresh one onto
  the end, so the queue never grows and never runs out.
- **Swap** runs a tiny encrypted server on your Wi-Fi or hotspot. The other phone talks to it directly, never through
  the internet.
- **Everything updates itself** from this repo's releases, and Android only installs an update signed with the same
  key.

## 📚 Documentation

| | |
|---|---|
| [Changelog](CHANGELOG.md) | What changed in each version |
| [Privacy](docs/PRIVACY.md) | What leaves your phone, and when |
| [Building from source](docs/BUILDING.md) | CI, signing and releases |
| [Store listing](store/listing.json) | The metadata the Stellar app store reads |

## 🧑‍💻 For developers

```text
app/src/main/java/com/stellapp/disc/
  playback/   service hooks, ∞ rotation, FX, queue store        swap/     Swap server and client, pairing, crypto
  ui/         Compose screens and both themes                   uplink/   yt-dlp engine, downloads, cookie vault
  data/       library, playlists, stats, taste, backups         lyrics/   lrclib.net, lyrics.ovh, LRC parsing
  radio/      directory merge, your links, .pls/.m3u, live stream connection
  net/        NetGuard: the app's own allowed web addresses
app/src/test/ unit tests (rotation, matching, Swap, pairing, network guard, errors…)
store/        icon, screenshots and listing.json for the Stellar app store
```

- Kotlin, Jetpack Compose and AndroidX Media3. minSdk 26, target 35, arm64-v8a.
- GitHub Actions runs the tests, builds and signs the APK, checks 16 KB page support and publishes a release
  `vX.Y.Z` for every upload to `main`. See [BUILDING.md](docs/BUILDING.md).

## 🐞 Found a bug?

Open **Credits & Support → Report a problem** in the app, or go straight to
[GitHub issues](https://github.com/courier-iot/Stellar-Disc-Player/issues). After a crash, **Report it** fills in
the issue with the version and the crash note, with paths, links and file names removed. Nothing is sent until you
press Submit.

## ⚖️ Responsible use and credits

Stellar Disc is a player and a downloader for content you have the right to keep. Only download or share what you
own or have permission to use.

Stellar Disc is free software under the [GNU GPL v3.0](LICENSE). It stands on the shoulders of
[yt-dlp](https://github.com/yt-dlp/yt-dlp), [youtubedl-android](https://github.com/yausername/youtubedl-android),
FFmpeg, Python, QuickJS, AndroidX Media3, Jetpack Compose and Glance, ZXing, and the
[Bangers](https://github.com/googlefonts/bangers) typeface (SIL OFL). Photo backdrops come from NASA, ESA/Hubble and
Unsplash, credited in the app under *Credits & Support*. Thank you. 💜

<div align="center">

**Your music, your phone, your rules.** ✦

</div>
