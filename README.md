# Nuvio Cinema for Chromecast with Google TV (4K)

> **Optimized for the Chromecast with Google TV (4K), the 2020 model.** It has not been tested on the HD model, the Google TV Streamer or other Android TV devices. Releases are 32-bit ARM (`armeabi-v7a`) builds.

An unofficial, independent fork of [NuvioTV](https://github.com/NuvioMedia/NuvioTV) 1.2.0. It is not made, endorsed or supported by the Nuvio team. Please don't report problems with this app to them.

- **Downloads:** [this repository's releases](https://github.com/playaz777/nuvio-cinema/releases)
- **Changes from upstream:** new home rows, refresh-rate matching on by default, its own package name (`com.nuviocinema.tv`) and its own update feed. See [docs/HANDOFF.md](docs/HANDOFF.md).
- **Licence:** GPL-3.0, the same as upstream. See [LICENSE](LICENSE).

## How it compares to official NuvioTV 1.2.0

Measured on one Chromecast with Google TV (4K) on 1 January 2027: Nuvio Cinema 1.2.0-cinema.2 against official 1.2.0, moving around the home screen, same account, 3 runs each. Ranges show the lowest and highest run.

| | Official 1.2.0 | Nuvio Cinema |
|---|---|---|
| **Just installed** | | |
| Missed frames, normal movement | 26.2–31.6% | **7.4–9.9%** |
| Missed frames, fast movement | 61.5–63.8% | **5.2–7.4%** |
| Cold start | 1.59–1.92 s | 1.58–2.17 s |
| **After Android has optimized the app** | | |
| Missed frames, normal movement | 7.7–9.6% | **0.4–1.3%** |
| Missed frames, fast movement | 9.9–11.2% | **1.5–1.9%** |
| Cold start | 0.67–1.26 s | 0.68–1.55 s |
| Median frame duration, normal movement (lower is better) | 24.6–31.8 ms | 23.9–38.2 ms |
| Median frame duration, fast movement (lower is better) | **26.1–28.7 ms** | 36.0–39.4 ms |

A missed frame is one the app finished too late, as a share of the frames it drew, not of all screen refreshes.

**Where Cinema is not better:** cold start is about the same or slightly slower, memory use is mixed, and once optimized its frames usually take longer from start to display. In a later test of cinema.4, the delay from a button press to the next frame was still no longer than official's (30–45 ms against 45–59 ms).

**Limits:** this is a small test on one device, and Cinema always ran after official. Playback, search and details screens were not compared. Later versions start faster when just installed: 1.39–1.48 s for cinema.6 against 2.19–2.55 s for cinema.5. See the [full report](docs/PERFORMANCE_REPORT.md) for the method and every run.

The original NuvioTV README follows.

---

<div align="center">

  <img src="assets/brand/app_logo_wordmark.png" alt="Nuvio" width="300" />

  <p>
    A free, open-source media app for your phone, your desktop, and the TV you already own.
    <br />
    Bring your own sources. Nuvio turns them into a library with artwork, ratings, subtitles, and your place saved on every screen.
  </p>

  [Website](https://nuvio.tv) · [GitHub releases](https://github.com/NuvioMedia/NuvioTV/releases/latest) · [Support Nuvio](https://nuvio.tv/support)

</div>

## Get Nuvio TV

- [Android TV on Google Play](https://play.google.com/store/apps/details?id=com.nuvio.app)
- [Android TV APK](https://github.com/NuvioMedia/NuvioTV/releases/latest)

## Build from source

```bash
git clone https://github.com/NuvioMedia/NuvioTV.git
cd NuvioTV
./gradlew :app:assembleFullDebug
```

Nuvio TV is built with Kotlin, Jetpack Compose, TV Material 3, and Media3. Development requires Android Studio, a JDK, and the Android SDK.

## License

[GNU General Public License v3.0](./LICENSE)
