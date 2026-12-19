package com.stellapp.disc.ui

/** Shown once after each update. Keep the newest version first. */
object WhatsNew {
    val notes: Map<String, String> = linkedMapOf(
        "3.8.0" to """
            ADDED
            • 📻 Radio (Home → RADIO): one directory merged from Radio Browser, SomaFM and Icecast.
              Search, pick a genre, or tap 📍 NEAR ME for stations from your country
            • Favourites ★, recently played, and YOUR LINKS: paste a stream link or a .pls / .m3u
              playlist link from a station's website
            • While a station plays: ● ON AIR, the song it's playing right now, ☆ SAVE STATION, and
              ⇣ FIND THIS SONG to look it up in Uplink
            • Stations that keep failing hide themselves from the directory

            CHANGED
            • Lyrics scroll in one smooth, timed glide. The current line grows without changing
              the layout, so the list no longer jumps or bounces
            • Radio favourites and your links are included in backups
        """.trimIndent(),
        "3.7.0" to """
            ADDED
            • Queue counter: during a random rotation the queue shows how many songs you've played and
              how many are ahead, and Now Playing says ∞ ROTATION
            • Swap pairing code: each phone that scans your QR code shows a 6-digit code. Your phone
              shows the same code and asks you to Allow or Deny before anything is sent
            • Network lockdown: lyrics and update checks may only reach lrclib.net, lyrics.ovh and
              GitHub, plain-http traffic is off, and only your phone's built-in certificates are trusted

            CHANGED
            • Lyrics: the line being sung is lit up and sits a third of the way down, other lines fade
              with distance, the card is darker so the backdrop doesn't fight the words, and the
              buttons wrap instead of running off the edge
            • Both phones need this version to Swap or move
        """.trimIndent(),
        "3.6.1" to """
            CHANGED
            • The random rotation keeps rolling with shuffle on: shuffle now reshuffles the songs
              coming up instead of pausing the rotation
            • If a rotation ever reaches the end, it refills and keeps playing
            • A rotation that already ran to the end catches up the next time you open the app
            • Clear view hides while lyrics are open
        """.trimIndent(),
        "3.6.0" to """
            ADDED
            • Videos count as music: Uplink videos join shuffle mixes, and any other video (or a whole
              folder) can too. Long-press it and pick Count as music
            • Home hero card: Hourly pick, Time-of-day pick, From a playlist (a random song, then the
              whole list shuffled), and Hide the hero card
            • Charcoal paper for Ink & Screentone: grey paper and pale ink for night-time
            • Lyrics: lyrics.ovh as a backup when lrclib.net has nothing, and ⌕ SEARCH to fix the title
              or artist and pick the right match yourself
            • FX rack: surround, loudness, reverb, left/right balance, pitch and speed, as fold-down
              cards side by side. Save your own sounds next to the built-in presets

            CHANGED
            • Settings is now a hub: Visuals, Audio, FX rack, Uplink, Archive and System, each with
              fold-out groups
            • Player backdrops sit in an even grid with two-line names
            • Uplink's Live feed button has room to breathe
        """.trimIndent(),
        "3.2.1" to """
            CHANGED
            • Moving phones: the old phone now waits up to an hour while you choose, instead of 10 minutes
            • The "already have it?" check is much faster on big libraries
        """.trimIndent(),
        "3.2.0" to """
            ADDED
            • Move to a new phone: send your music, videos, playlists and settings over Wi-Fi
            • The new phone shows a storage bar and lets you pick: all, music, videos, by album,
              artist or playlist, or Fit to space
            • New theme: Ink & Screentone, a manga page in red, blue or black ink (Settings → Look)
            • Uplink Autopilot: choose Music or Video, then Best, Balanced or Data saver
            • Failed downloads now say what went wrong in plain words
            • Swap tells you when a VPN is blocking it

            REMOVED
            • FLAC and WAV (sites only send compressed audio, so they just made bigger files)

            CHANGED
            • The engine spool-up screen no longer cuts off its text
            • Settings → Uplink engine shows one status line; tinkering switches live in Engine room
            • New Uplink wording to match the cockpit
        """.trimIndent(),
        "3.1.2" to """
            CHANGED
            • Swap over a phone hotspot: connects even when Android says the hotspot has "no internet"
            • The sharing phone lists all its network addresses, so the other phone finds the right one
            • One mini player stays at the bottom of every music page instead of each page drawing its own
        """.trimIndent(),
        "3.1.1" to """
            CHANGED
            • Fixed: Nearby Swap couldn't connect to the other phone at all
            • If a connection still fails, the error now says why for each address it tried
        """.trimIndent(),
        "3.1.0" to """
            ADDED
            • Share a playlist from its page: tap ⇄ SHARE or the share icon for its QR code or links
            • Swap → Send one of yours: pick any playlist to share
            • The mini player now also shows on playlist, mix and search pages

            REMOVED
            • The top-left button on the home screen (use ▤ FULL LIBRARY instead)
        """.trimIndent(),
        "3.0.2" to """
            CHANGED
            • Downloader engine updated: newer yt-dlp, Python 3.12 and FFmpeg 7.1
            • Uplink now works on phones that use 16 KB memory pages
            • The JavaScript runtime for YouTube now comes with the engine itself
        """.trimIndent(),
        "3.0.1" to """
            CHANGED
            • Fixed: fullscreen video went black after rotating the phone
        """.trimIndent(),
        "3.0.0" to """
            ADDED
            • ♥ and shuffle buttons on the media notification and lock screen
            • The home screen widget resizes: small, wide and large, with a ♥ button
            • Pure black backgrounds for OLED screens (Settings → Look)
            • A–Z letter rail on the Songs list: drag it to jump (A–Z and Artist sorts)
            • Settings → Gestures & tips lists every swipe and shortcut
            • Launch screen with the disc, and a themed icon for Android 13+ home screens

            CHANGED
            • Friendlier screens when there's no music, playlists, favourites or downloads yet
            • The welcome tour covers swipes and favourites
            • Fullscreen video no longer shows a frozen second picture after rotating
        """.trimIndent(),
        "2.9.0" to """
            ADDED
            • Swap transfers are encrypted; the key is only in the QR code (both phones need v2.9)
            • Backups now include favourites, pins, play counts, listening history, lyrics, tag edits and source links, matched by song on a new phone
            • Settings → Uplink engine: "Strict yt-dlp options" and a GitHub fallback for YouTube's solver scripts
            • Clear messages when the downloader can't start (for example on phones with 16 KB memory pages)

            CHANGED
            • yt-dlp uses the solver built into its official release instead of downloading scripts at run time
            • If your YouTube sign-in gets reset by a system update, the app tells you instead of failing quietly
            • The random rotation keeps refilling even when playback starts without opening the app
            • Deleting several files works on Android 10
            • Leftover partial downloads are cleaned up every time the app starts
            • Undo puts a queue item back next to its old neighbours
        """.trimIndent(),
        "2.8.0" to """
            ADDED
            • Favourites: tap ♥ in Now Playing or a song's menu; they collect in a Favourites playlist
            • Volume levelling (Settings → Sound) so quiet and loud tracks play at a similar volume
            • Long tracks (20 min+) remember where you stopped
            • Bluetooth auto-play (Settings → Sound)
            • Undo after removing from the queue or a playlist, or deleting a playlist
            • Select several songs at once in the library (SELECT)
            • Uplink spots whether a link is a playlist or a single track and picks the right mode
            • Uplink "Wi-Fi only" downloads
            • Listening stats (Settings → Stats)
            • Gestures: swipe down to close Now Playing, swipe up on the disc for lyrics, double-tap to play/pause, long-press for the queue, slide the right edge for volume, swipe the mini player to skip or up to open
            • This "What's new" sheet

            CHANGED
            • Your YouTube sign-in is now encrypted on the phone
            • Nothing is sent to Android's cloud backup any more (use Settings → Backup)
            • yt-dlp options that can run programs are blocked
            • Swap turns itself off after 10 idle minutes, blocks repeated wrong codes, and resumes transfers if Wi-Fi drops
            • Crash reports leave out file names and paths
            • Deleted files go to your phone's trash (Android 11+)
        """.trimIndent(),
        "2.7.0" to """
            ADDED
            • A rolling 150-song random rotation
            • Downloads resume after the app closes
            • Landscape layout, predictive back, haptics

            CHANGED
            • Better battery use, Android 15 support, smoother transitions
        """.trimIndent(),
    )

    fun forVersion(version: String): String? = notes[version]
}
