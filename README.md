<div align="center">

<br/>

<img src="Logo.png" alt="Appix app icon" width="160" />

# Appix

### A lossless-first Android music player

<br/>

[**Features**](#features) · [**Sources**](#sources) · [**Build from source**](#build-from-source)

</div>

> [!NOTE]
> Appix is not affiliated with, endorsed by, or connected to YouTube, Google, Apple, Deezer, Tidal, or any other service mentioned here.

---

## What Appix is

A free Android music player built around **lossless-first playback**. It plays your local library, streaming sources you add yourself, and Apple catalogue browsing, with downloads, lyrics, scrobbling and Discord presence.

Android only. No ads, no telemetry, no account required, no "Pro" tier.

## Features

### Interface
- **Apple Music–style layout** — full-bleed Now Playing, large artwork, and a seeded palette that follows the current cover.
- **Folding glass navigation** — one bar that folds as you scroll, with a search pill that docks on top of the keyboard.
- **Customisation hub** — pin colours for buttons, seekbar, text and lyrics, or leave them on Automatic.
- **Light and dark themes**, reduced motion, and Home/Library layout toggles.

### Listening
- **Flow** — an endless personal mix that unlocks at 16 favourites, trains on skips and bans, refreshes hourly, and never autoplays until you press play.
- **Classipod** — a full iPod Classic theme with click-wheel navigation and Cover Flow.
- **Automix V2** — DJ-style transitions with beat locking, entrance rescoring and vocal gating.
- **Sing** — karaoke mode that turns the lead vocal down so you can sing over the track.
- **Honest lossless numbers** — stats and Discord presence report the decoded PCM rate, never a container guess.

### Library & downloads
- **Downloads play at your chosen quality when online**, with the downloaded file kept as the offline fallback.
- **Instant downloads screen** — snapshot first paint, batched verification, single-song cache updates.
- **Save cover art** from any song menu.

## Sources

Appix ranks sources itself: the ones you add first, then opt-in providers, then the fallback. Every row has a health check and reports stream refusals instead of failing silently.

**Anything you add yourself stays yours**: it is listed under its own name or host, and it can always be deleted.

## Build from source

Built for Android.

```bash
# JDK 21 and the Android SDK are required.
./gradlew :app:assembleDevDebug        # debug build
./gradlew :app:assembleDevRelease      # minified, R8-optimised release build
```

A signed, installable release APK is produced by the **Flow Debug APK** workflow (Actions → Run workflow).

## License

Appix is free software under the **GNU General Public License v3.0**. See [LICENSE](LICENSE).

## Disclaimer

Appix is an independent music player. It is **not** associated with Google LLC, YouTube Music, Apple, Deezer, Tidal, or any of their parent companies.

- **No media hosting.** Appix does not host, upload or store copyrighted music. It is an interface to local storage and to user-authenticated or public APIs.
- **Fair use.** Provided for personal research, educational and fair-use purposes. You are responsible for complying with your local copyright law and the terms of any service you connect.
- **No warranty.** Provided as is, without warranty of any kind.
