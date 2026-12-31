<div align="center">

<img src="fastlane/metadata/android/en-US/images/icon.png" alt="" width="128" height="128">

# Top 2000

An unofficial, open-source Android companion for the **NPO Radio 2 Top 2000**, the yearly
countdown of 2000 songs broadcast from Christmas Day to New Year's Eve.

<a href="https://github.com/Agroqirax/Top2000/releases/latest"><img src=".github/badges/get-it-on-github.png" alt="Get it on GitHub" height="80"></a>
<a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22nl.agroqirax.top2000%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2FAgroqirax%2FTop2000%22%2C%22author%22%3A%22Agroqirax%22%2C%22name%22%3A%22Top%202000%22%7D"><img src=".github/badges/get-it-on-obtainium.png" alt="Get it on Obtainium" height="80"></a>

<img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1.png" alt="The list, with the player at the song on air" width="19%">
<img src="fastlane/metadata/android/en-US/images/phoneScreenshots/2.png" alt="Lyrics that follow the song" width="19%">
<img src="fastlane/metadata/android/en-US/images/phoneScreenshots/3.png" alt="Song page" width="19%">
<img src="fastlane/metadata/android/en-US/images/phoneScreenshots/5.png" alt="Artist page" width="19%">
<img src="fastlane/metadata/android/en-US/images/phoneScreenshots/6.png" alt="Songs compared over the years" width="19%">

</div>

> **Not affiliated with NPO or NPO Radio 2.** This app uses NPO Radio 2's public website data
> and audio stream; chart data, covers and texts belong to their owners.

## Install

Download the APK from the [latest release](https://github.com/Agroqirax/Top2000/releases/latest),
or add the app to [Obtainium](https://obtainium.imranr.dev) with the badge above to get updates. Android 8.0 or newer.

Signing key certificate hash:

```sha256
5A:BC:B4:F1:E5:39:A4:3A:D9:27:AC:47:AF:57:BE:49:3A:46:96:C5:F9:93:96:3B:97:2B:4C:5A:2A:B9:CD:1D
```

## Features

- **One page**: the list with the player in it, at the song on air, with live audio and video; tap
  the cover to play or pause. Scrolled away, it stays in reach as one row at the bottom. In
  landscape, on phones and tablets, it sits beside the list.
- **The list**: every edition since 1999 as a timeline with day and hour headers, following the
  song on air during the broadcast, and the planned time for each song. Filter it on favourites,
  new songs, re-entries, risers, fallers and songs that dropped out.
- **Favourites**: get a notification shortly before a favourite is played. Import favourites
  (in Settings) from a playlist export (CSV from Spotify/Exportify, YouTube Music, TuneMyMusic or any
  spreadsheet) or paste a list.
- **Songs and artists**: release year, position over the years, the story behind the song from
  nporadio2.nl, a 30-second preview, and links to YouTube Music, Spotify and other
  apps. Compare multiple songs.
- **Mute the ads**: optionally fades out the ads around the hour, and the news between them too. The
  app recognises the jingles before and after the ads on the device, in the sound it already
  downloads (turn it on under _Settings → Listening_).
- **Media controls**: the notification and lock screen show the song's progress and a heart to
  add the song on air to your favourites. Tapping them opens the player.
- **Android TV**: living-room mode, with the song on air in large type and lyrics or what's next. It
  keeps the screen on and works with a remote.
- **Lyrics** that follow along with the broadcast. Tap the line being sung to fine-tune the timing,
  also when you're listening on a TV or radio instead of in the app: that timing is kept separately.
- **Quick Settings tile** and **widgets** for now playing and a countdown to a song.
- **Material You** design for phones and tablets.
- **Links**: Top 2000 statistics pages and song pages on nporadio2.nl, and vote lists shared
  from npo.nl, can open in the app (on Android 12+, enable this under _Settings → NPO links_)
- **Share to the app**: NPO links, song links from YouTube (Music), Spotify, Apple Music, Deezer,
  TIDAL and Shazam open the song, and artist links the artist; playlist files (CSV, or text with
  one "Artist - Title" per line) open the import.

## Privacy and network use

No account, ads, analytics or Google Play Services. Every edition up to 2025 ships with the
app, so it works offline and asks NPO for as little as possible:

| What                                  | When                                                                                                                                                                                         |
| ------------------------------------- | -------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| New edition (e.g. 2026)               | From mid-November: a daily check, and on app start at most every 6 hours, until the list is out. Then at most every 6 hours until the broadcast ends, downloading only if it changed (ETag). |
| Now playing & livestream              | Only while the app is open or the stream plays, timed to song changes                                                                                                                        |
| Song page                             | When you open a song, then cached for a month                                                                                                                                                |
| Shared vote list                      | When you open one                                                                                                                                                                            |
| Shared song or artist link            | When you share one: one request to that service, to learn which song or artist it is                                                                                                         |
| Song preview                          | Only when you tap play on a song's cover                                                                                                                                                     |
| Lyrics ([LRCLIB](https://lrclib.net)) | When you open them, or living-room mode shows them; only the song's title, artist and length are sent                                                                                       |
| Covers                                | Once, then cached on the device                                                                                                                                                              |

Requests carry a generic `Top2000-Android/<version>` user agent. Playlist files you import are
read on the device and never uploaded.

## Building

Requirements: Android SDK with platform 37.2. Gradle downloads a suitable JDK.

```sh
./gradlew installDebug          # build and install on a connected device
./gradlew :core:test            # fast JVM tests (parsing, matching, schedule, links)
```

The project has three modules:

- `core`: plain Kotlin with no Android dependencies. It holds the NPO data formats, track
  merging across editions, schedule prediction, CSV import and song matching, and deep-link
  parsing.
- `seedtool`: a command-line tool that builds `app/src/main/assets/seed/seed.json.gz` from all
  finished editions. Run it with `./gradlew :seedtool:run` once a year after the broadcast, once
  Wikipedia's list has the new edition (for the release years). Once the new list is out and
  Wikipedia has its column, `--args="--include-current"` bundles it too, so new songs get their
  release years before the broadcast; the app keeps refreshing it from NPO until it's over. It asks NPO for one edition per
  second, makes one request to Wikipedia, and caches responses in `seedtool/cache/`.
- `app`: the Android app (Compose, Room, Media3, Glance, WorkManager).

Store listing texts and graphics live in `fastlane/metadata/android` (the F-Droid layout). The icon,
feature graphic and TV banner are drawn in `fastlane/src`; `fastlane/src/render.sh` renders them
(it needs `rsvg-convert` and ImageMagick).

Settings has debug options, shown from the start in debug builds; in a release, tap _About_ at the
bottom of Settings seven times to show them. They include _time travel_, which makes the app act as if it's a moment you pick (e.g. during the
broadcast) to test the player, notifications and widgets outside of December.

## License

[GNU General Public License v3.0 or later](LICENSE).

Icons are [Material Symbols](https://fonts.google.com/icons) (Apache License 2.0), except the
app icon and the TV banner, which were drawn for this app. The logos of
streaming services come from [Simple Icons](https://simpleicons.org) (CC0 1.0) and are trademarks
of their owners. The "Get it on GitHub" badge is by flocke for F-Droid
([CC BY-SA 3.0](https://creativecommons.org/licenses/by-sa/3.0/)); the "Get it on Obtainium" badge comes
from [Obtainium](https://github.com/ImranR98/Obtainium) (GPL-3.0). Lyrics come from [LRCLIB](https://lrclib.net); the app credits the source with
each song. Release years come from the Dutch Wikipedia page
[Lijst van Radio 2-Top 2000's](https://nl.wikipedia.org/wiki/Lijst_van_Radio_2-Top_2000%27s)
([CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/)); they are bundled with the app,
which never contacts Wikipedia itself.
