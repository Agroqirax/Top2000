<div align="center">

<img src="fastlane/metadata/android/en-US/images/icon.png" alt="" width="128" height="128">

# Top 2000

An unofficial, open-source Android companion for the **NPO Radio 2 Top 2000**, the yearly
countdown of 2000 songs broadcast from Christmas Day to New Year's Eve.

<a href="https://github.com/Agroqirax/Top2000/releases/latest"><img src="https://raw.githubusercontent.com/Kunzisoft/Github-badge/main/get-it-on-github.png" alt="Get it on GitHub" height="80"></a>
<a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/Agroqirax/Top2000"><img src="https://raw.githubusercontent.com/ImranR98/Obtainium/main/assets/graphics/badge_obtainium.png" alt="Get it on Obtainium" height="80"></a>

<img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1.png" alt="Live: the song on air and what's next" width="19%">
<img src="fastlane/metadata/android/en-US/images/phoneScreenshots/2.png" alt="Full-screen player" width="19%">
<img src="fastlane/metadata/android/en-US/images/phoneScreenshots/4.png" alt="Lyrics that follow the song" width="19%">
<img src="fastlane/metadata/android/en-US/images/phoneScreenshots/6.png" alt="The list with planned times" width="19%">
<img src="fastlane/metadata/android/en-US/images/phoneScreenshots/8.png" alt="Statistics per edition" width="19%">

</div>

> **Not affiliated with NPO or NPO Radio 2.** This app uses NPO Radio 2's public website data
> and audio stream; chart data, covers and texts belong to their owners.

## Install

Download the APK from the [latest release](https://github.com/Agroqirax/Top2000/releases/latest),
or add the app to [Obtainium](https://obtainium.imranr.dev) with the badge above to get updates. Android 8.0 or newer.

## Features

- **Live**: the song on air now, with its position and what comes next, plus live audio and video in the app.
- **The list**: every edition since 1999 as a timeline with day and hour headers, a "now" marker
  during the broadcast, and the planned time for each song.
- **Favourites**: get a notification shortly before a favourite is played. Import favourites
  from a playlist export (CSV from Spotify/Exportify, YouTube Music, TuneMyMusic or any
  spreadsheet) or paste a list.
- **Songs and artists**: release year, position over the years, best/worst/average, streaks, the story behind
  the song from nporadio2.nl, a 30-second preview, and links to YouTube Music, Spotify and other
  apps.
- **Player**: tap the mini player for a full-screen player with tabs for the live list, the
  lyrics and more about the song. On tablets and in landscape, the player and the tabs sit side
  by side.
- **Media controls**: the notification and lock screen show the song's progress and a heart to
  add the song on air to your favourites. Tapping them opens the player.
- **Living-room mode**: the song on air in large type with lyrics or what's next, for a tablet
  or TV across the room. It keeps the screen on and works with a remote.
- **Lyrics** that follow along while you listen or watch live, synced to the moment the stream
  switches songs; tap the line being sung to fine-tune.
- **Statistics** per edition: risers and fallers, new songs and re-entries, drop-outs, the
  artists with the most songs, songs that were in every edition, and songs per decade. Compare multiple songs.
- **Quick Settings tile** and **widgets** for now playing and a countdown to a song.
- **Material You** design for phones and tablets.
- **Links**: Top 2000 statistics pages and song pages on nporadio2.nl, and vote lists shared
  from npo.nl, can open in the app (on Android 12+, enable this under _Settings → NPO links_)

## Privacy and network use

No account, ads, analytics or Google Play Services. Every edition up to 2025 ships with the
app, so it works offline and asks NPO for as little as possible:

| What                                  | When                                                                                                                                                                                         |
| ------------------------------------- | -------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| New edition (e.g. 2026)               | From mid-November: a daily check, and on app start at most every 6 hours, until the list is out. Then at most every 6 hours until the broadcast ends, downloading only if it changed (ETag). |
| Now playing & livestream              | Only while the app is open or the stream plays, timed to song changes                                                                                                                        |
| Song page                             | When you open a song, then cached for a month                                                                                                                                                |
| Shared vote list                      | When you open one                                                                                                                                                                            |
| Song preview                          | Only when you tap play on a song's cover                                                                                                                                                     |
| Lyrics ([LRCLIB](https://lrclib.net)) | When the Lyrics tab or living-room mode shows them; only the song's title, artist and length are sent                                                                                        |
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
  Wikipedia's list has the new edition (for the release years). It asks NPO for one edition per
  second, makes one request to Wikipedia, and caches responses in `seedtool/cache/`.
- `app`: the Android app (Compose, Room, Media3, Glance, WorkManager).

Store listing texts and graphics live in `fastlane/metadata/android` (the F-Droid layout). The icon,
feature graphic and TV banner are drawn in `fastlane/src`; `fastlane/src/render.sh` renders them
(it needs `rsvg-convert` and ImageMagick).

Debug builds have hidden debug options: tap _About_ in Settings seven times to show them. They
include _time travel_, which makes the app act as if it's a moment you pick (e.g. during the 2025
broadcast) to test the live screen, notifications and widgets outside of December.

## License

[GNU General Public License v3.0 or later](LICENSE).

Icons are [Material Symbols](https://fonts.google.com/icons) (Apache License 2.0), except the
app icon, the full-screen icons and the TV banner, which were drawn for this app. The logos of
streaming services come from [Simple Icons](https://simpleicons.org) (CC0 1.0) and are trademarks
of their owners. Lyrics come from [LRCLIB](https://lrclib.net); the app credits the source with
each song. Release years come from the Dutch Wikipedia page
[Lijst van Radio 2-Top 2000's](https://nl.wikipedia.org/wiki/Lijst_van_Radio_2-Top_2000%27s)
([CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/)); they are bundled with the app,
which never contacts Wikipedia itself.
