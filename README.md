# Nuvio Cinema for Chromecast with Google TV (4K)

> **Optimized for the Chromecast with Google TV (4K), the 2020 model.** It has not been tested on the HD model, the Google TV Streamer or other Android TV devices. Releases are 32-bit ARM (`armeabi-v7a`) builds.

An unofficial, independent fork of [NuvioTV](https://github.com/NuvioMedia/NuvioTV) 1.2.0. It is not made, endorsed or supported by the Nuvio team. Please don't report problems with this app to them.

- **Downloads:** [this repository's releases](https://github.com/playaz777/nuvio-cinema/releases)
- **Changes from upstream:** new home rows, refresh-rate matching on by default, its own package name (`com.nuviocinema.tv`) and its own update feed. See [docs/HANDOFF.md](docs/HANDOFF.md).
- **Licence:** GPL-3.0, the same as upstream. See [LICENSE](LICENSE).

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
