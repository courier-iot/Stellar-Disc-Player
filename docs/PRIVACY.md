# ✦ Stellar Disc privacy

Stellar Disc has no account, no analytics, no ads and no Google services. It doesn't collect anything about you, and
the developer never receives anything from the app.

## What stays on your phone

Your library, playlists, favourites, play counts and listening habits, lyrics, tag edits, settings and your YouTube
sign-in. None of it goes to Android's cloud backup. A backup is a file you create and keep yourself.

## When the app goes online

| What | Where it connects | What it sends |
|---|---|---|
| Lyrics look-up (when you ask, or with *Find lyrics online automatically* on) | lrclib.net, then lyrics.ovh | The song's title, artist, album and length |
| Update check (once a day) | api.github.com | Nothing but the request for the latest release |
| Uplink downloads and streams | The site you shared or typed | What that site needs to send the file; your YouTube sign-in only to YouTube |
| yt-dlp engine updates (when you tap *Update yt-dlp*) | github.com | Nothing |
| Swap and moving phones | The other phone, on your own Wi-Fi or hotspot | The tracks and data you chose, end-to-end encrypted |

The lyrics and update look-ups go through a guard that only lets them reach those exact sites, over HTTPS. The whole
app refuses plain-http connections and trusts only the certificates built into your phone.

## Swap and moving phones

- The encryption key travels only inside the QR code, never over the network.
- Each phone that scans the code shows a 6-digit pairing code. The sharing phone shows the same code and asks you to
  **Allow** or **Deny**, and nothing is sent until you allow it.
- Wrong codes are locked out after a few tries, and sharing switches itself off when nobody's using it.

## Sharing with other apps

- **Hub Connect S** (off by default): when you switch it on, Stellar Disc tells Hub Connect S on the same phone which
  song started and whether you finished or skipped it. Only titles and artists are shared, and only with that app.
- **Voice assistants** can ask Stellar Disc to play something from your library. They learn nothing beyond what they
  asked for.

## Reporting a problem

Crash notes stay on your phone. If you choose *Report it*, the app opens a pre-filled GitHub issue in your browser
with paths, links and file names removed. Nothing is sent until you press Submit, and the issue is public.

## Questions

Open an issue at [github.com/courier-iot/Stellar-Disc-Player/issues](https://github.com/courier-iot/Stellar-Disc-Player/issues).
