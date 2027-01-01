# Handoff: Nuvio Cinema

An unofficial fork of NuvioTV 1.2.0 (GPL-3.0) for the Chromecast with Google TV 4K. The owner wants it to be
exceptionally smooth, fast and cinematic, while keeping every official feature: account sync, profiles, add-ons,
catalogues, search, history, Continue Watching, libraries, Trakt, Simkl, subtitles, audio tracks, auto next episode.

## Where it stands
| Item | State |
|---|---|
| Release build | Signed release APKs build; see the releases page |
| Tests | `ui/cinema`, `updater`, home and player unit tests run for every release |
| App on a device | Installed on the Chromecast and signed in with the QR code. Row movement, position restore, poster expansion, badges, long press, Back, load more and a real in-app update (cinema.6 to cinema.7) checked |
| Not checked yet | Collection folders, TalkBack, sound sync, HDR |
| Performance | Home screen measured against official 1.2.0: [PERFORMANCE_REPORT.md](PERFORMANCE_REPORT.md) |
| Left for later | Checking on the Chromecast that cinema.8 stops the skipped frames in 23.976 fps video (built, not published; see the report), stutter when the detail, search and library pages open, TalkBack, hero parallax |

## What was changed
- `app/src/main/java/com/nuvio/tv/ui/cinema/`: new home rows, drawn with RenderNodes inside one Compose node.
  - `CinemaHomeRows.kt`: Composable, key handling, frame loop, mapping of Home's models to cards
  - `CinemaRowsRenderer.kt`: drawing and focus animation. `CinemaArt.kt`: 48 MB hardware-bitmap cache and loader
  - `CinemaScene.kt`, `Spring.kt`: row state and interruptible springs
- `ui/screens/home/ModernHomeContent.kt`: uses the new rows, and falls back to upstream's `ModernHomeRowsList` for
  Android 9 and older, right-to-left layouts, the WIDE Continue Watching style and trailers playing inside a card.
- `NuvioApplication.kt`: trims the artwork cache on memory pressure and when the player opens.
- `PlayerSettingsDataStore.kt`: refresh-rate matching defaults to `START_STOP` (upstream: off).
- `baseline-prof.txt`: rules for `ui/cinema`. `renderbench/`: the renderer comparison app.
- `app/build.gradle.kts`: package `com.nuviocinema.tv`, armeabi-v7a by default, in-app updates from this repository only, prebuilt
  `libdovi_bridge.so` (source noted in `app/src/main/jniLibs/README.md`).

## Setup
1. Restore from the Drive folder, or run `git clone nuvio-cinema.bundle -b nuvio-cinema`.
2. `local.properties` is not in git. It needs `sdk.dir`, the four `NUVIO_RELEASE_*` signing values, the three `DOVI_*`
   flags (all `true`), `NUVIO_SUPABASE_URL` and `NUVIO_SUPABASE_ANON_KEY`. The last two are published for third-party
   clients at https://nuvio.tv/docs/server-api. The
   original signing key may be missing from the backup. No build signed with it was ever installed or released, so
   create a new one with `keytool`, set the four signing values to match, and have the owner back it up privately.
3. Trakt, Simkl and TMDB keys are not set, so features that need them are expected not to work until the owner
   supplies their own. Do not extract keys from the official APK.
4. Build: `./gradlew :app:assembleFullRelease`. It was given a 3.6 GB heap and took over 20 minutes on a phone; a PC
   is better. In PocketForge, use `pocketforge-backup/build-scripts/g.sh`: `/root/.gradle` was emptied and running
   builds were killed around session ends.

## Next steps, in order
1. **Tests and APK.** Run `:app:testFullReleaseUnitTest --tests 'com.nuvio.tv.ui.cinema.*'`, then the existing home and
   player tests, then `:app:assembleFullRelease`.
2. **Install and sign in.** The owner signs in with the TV QR code; never ask for their password. They want tests on
   their real account and add-ons, not a guest profile. QR sign-in uses endpoints the public docs do not list, so
   confirm it works with the published key; the docs do cover email sign-in.
3. **Check the new home rows:** focus and position restore, back, sidebar, long press, load more, Continue Watching,
   collection folders, poster expansion, watched and library badges, TalkBack text, scroll to top.
4. **Measure against official 1.2.0** with `scripts/perf/` (`ANDROID_SERIAL` and `TRACE_PROCESSOR` must be set), on the same
   account, content and compile state. Compile state matters a lot: official missed about 20% of frames with `verify`
   but 4.5-6.1% with `speed-profile` (`cmd package compile -m speed-profile -f <package>`).
5. **Fix what the traces show.** Suspected, not proven: upstream sets `.allowHardware(false)` in
   `NuvioApplication.newImageLoader`, so posters may upload as textures while drawing.
6. **Playback:** check dropped frames, A/V sync, buffering, refresh-rate switching, HDR and recovery. Upstream already has
   error recovery and diagnostics (`PlayerPlaybackAnalyticsDiagnostics.kt`), so measure before changing it. HDR-to-SDR tone
   mapping has not been investigated. Pause catalogue work while the player is open (`PlayerSessionTracker`).
7. **Polish:** page transitions (`NuvioNavHost.kt`, now 350 ms fades), subtle hero parallax, detail, search and library.
8. **Write `docs/PERFORMANCE_REPORT.md`,** separating measured results from unverified targets. Raw results: `docs/perf/`.
9. **Deliver** the source and the signed release APK.

## Targets (none verified for this fork)
60 FPS with under 1% missed frames, input response under 50 ms, cached navigation under 100 ms, cold start under 2 s, idle
memory under 150 MB where feasible, minimal dropped video frames.

## Known limits of the new rows
Animated focus GIFs on collection folders are not drawn, and the focus-ring style setting has no effect.

## Rules
- Nuvio Legacy on the Chromecast holds the owner's real data: never clear or uninstall it.
- Real-account sync writes to the server. Do not edit or delete the owner's add-ons, library or history while testing.
- HDMI-CEC is on. Turning it off stops the TV putting the Chromecast to sleep; ask first, and restore it afterwards.
- Do not commit `local.properties` or the signing key. Nothing has been pushed; the owner wants a GitHub repository.
- Keep the GPL-3.0 licence and attribution. Nuvio's docs say no rights to its name or branding are granted, so settle the
  app name before distributing it.
- Give the owner short, regular updates during long builds, and never present a target as a measured result.
