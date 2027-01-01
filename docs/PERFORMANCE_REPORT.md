# Performance report

Only measured results are listed as results. Targets are listed separately at the end.

## Home screen movement, 1 January 2027

Nuvio Cinema 1.2.0-cinema.2 against official NuvioTV 1.2.0. Three runs per cell, shown in the order they ran.

**Device:** Chromecast with Google TV (4K), Android 14, output 3840x2160 at 59.94 Hz, app interface drawn at 1920x1080. Both apps used the same signed-in account and the same start screen.

| | Official 1.2.0 | Cinema.2 |
|---|---|---|
| **As installed** (compile state `verify`) | | |
| Missed frames, normal | 31.6 / 26.7 / 26.2% | 9.9 / 7.9 / 7.4% |
| Missed frames, fast | 63.8 / 62.3 / 61.5% | 7.4 / 5.2 / 6.7% |
| Frames drawn, normal | 412 / 427 / 435 | 696 / 687 / 685 |
| Frames drawn, fast | 163 / 175 / 174 | 404 / 401 / 387 |
| Median frame duration, normal | 29.7 / 27.7 / 26.0 ms | 23.2 / 22.7 / 22.8 ms |
| Median frame duration, fast | 38.3 / 41.3 / 39.5 ms | 23.1 / 23.0 / 23.0 ms |
| Cold start, before normal | 1849 / 1924 / 1808 ms | 1665 / 2169 / 1765 ms |
| Cold start, before fast | 1604 / 1754 / 1594 ms | 1668 / 1581 / 1777 ms |
| Memory (PSS), normal / fast, one reading each | 259 / 198 MB | 256 / 210 MB |
| **Optimized** (compile state `speed-profile`) | | |
| Missed frames, normal | 9.6 / 8.4 / 7.7% | 1.3 / 0.5 / 0.4% |
| Missed frames, fast | 9.9 / 10.6 / 11.2% | 1.5 / 1.9 / 1.7% |
| Frames drawn, normal | 594 / 560 / 582 | 773 / 761 / 763 |
| Frames drawn, fast | 372 / 376 / 375 | 409 / 416 / 414 |
| Median frame duration, normal | 31.8 / 26.2 / 24.6 ms | 37.9 / 23.9 / 38.2 ms |
| Median frame duration, fast | 28.7 / 26.1 / 26.3 ms | 37.8 / 36.0 / 39.4 ms |
| Cold start, before normal | 1256 / 694 / 679 ms | 1545 / 728 / 700 ms |
| Cold start, before fast | 682 / 674 / 972 ms | 737 / 682 / 1364 ms |
| Memory (PSS), normal / fast, one reading each | 290 / 223 MB | 264 / 209 MB |

### Where official is equal or better

- Cold start: no clear difference as installed. Optimized, official was equal or slightly quicker in every run position.
- Median frame duration once optimized: lower in official in five of six run positions. Most of the Cinema frames examined were marked "Buffer Stuffing", meaning finished frames wait in a queue, which may add input delay. Input delay was not measured.
- Memory: official was lower in the as-installed fast set, Cinema in the other three. These are single readings.

### Method

- A missed frame is one Android's FrameTimeline marks "App Deadline Missed", divided by the frames the app drew. It is not a share of all screen refreshes.
- Normal movement is `scripts/perf/bench.sh`. Fast movement is 70 single presses at about 14 a second, then bursts that imitate a held button.
- Before each run the app was force-stopped and relaunched, then left for 9 seconds before a perfetto trace. Cold start is `TotalTime` from `am start -W`.
- "Optimized" means `cmd package compile -m speed-profile -f <package>`.
- Order: official as installed, Cinema as installed, official optimized, Cinema optimized. Normal before fast each time.

### Limits

- The order was fixed, so Cinema always ran after official in the same compile state.
- Artwork caches were warm. Cinema had been used more that day; official was installed 5 minutes before its first run.
- The coverage of each app's compile profile was not compared.
- The apps draw different home rows, so this compares the apps, not identical drawing work.
- Whether the TV panel was on was not recorded.
- One device, home screen only. Playback, search, details screens and other devices were not tested.

The notes from the test are in [perf/2027-01-01-cinema2-vs-official.txt](perf/2027-01-01-cinema2-vs-official.txt).

## Start-up, cinema.6 against cinema.5, 1 January 2027

cinema.6 starts building the backend client while the application is being created. Before that, the main thread waited for it at every launch: 160 to 610 ms in the launches examined. Times are `TotalTime` from `am start -W`.

| | cinema.5 | cinema.6 |
|---|---|---|
| As installed (`verify`) | 2552 / 2298 / 2460 / 2549 / 2193 ms | 1477 / 1420 / 1457 / 1386 / 1437 ms |
| Optimized (`speed-profile`) | median 1107 ms over 8 | 2118 / 1009 / 999 ms |

- The as-installed gain is clear, about 1 second. All cinema.5 runs came first, so part of it may be run order.
- Optimized, there were only three cinema.6 runs, and the first came right after compiling. That does not show a clear change.
- In an earlier alternated test of 8 optimized starts each, cinema.4 had a median of 1058 ms and official 1.2.0 had 1196 ms.
- cinema.7 has the same start-up code as cinema.6. It was not measured again.

## Button delay, 1 January 2027

Time from a key press arriving in Android to the next frame on screen, medians per run, optimized. It leaves out the remote's radio and the TV panel.

| | Official 1.2.0 | cinema.4 |
|---|---|---|
| Single presses | 59 / 58 ms | 34 / 30 ms |
| Rapid presses | 45 / 46 ms | 45 / 32 ms |

## Playback, cinema.7, 1 January 2027

Two 2160p HEVC files, read from SurfaceFlinger's record of the video layer during normal viewing. Official 1.2.0 was not measured.

| | 60 fps file | 23.976 fps file |
|---|---|---|
| Display refresh rate | switched from 59.94 to 60.00 Hz | switched from 59.94 to 23.976 Hz |
| Sample | 973 frames in 16.2 s | 721 frames in 30.6 s, about 735 expected |
| Late frames | none | 14 gaps of two frame periods |

An earlier 26.9 s sample of the 23.976 fps file had 13 such gaps. The buffer held 34 to 39 s of video, so the network is an unlikely cause. The skips follow the frame count: almost all of about 180 logged ones fall on the same two of every six frames. That points to when the player hands frames over (up to 50 ms early, which is 1.2 refreshes at 23.976 Hz), not to decoding or the network. cinema.8 lowers that limit to 40 ms. Whether it removes the skips has not been measured yet.

## Tried and removed

Finished frames often wait one extra refresh in the queue while the home rows move. cinema.5 and cinema.6 tried to clear that by leaving out a frame. Neither lowered the share of queued frames, so the change is not in cinema.7.

## Not done

- Playback: sound sync, HDR and recovery from errors have not been tested, and the change for the gaps at 23.976 fps (cinema.8) has not been checked on the device.
- Opening the detail, search and library pages still drops frames. In one run each, the longest frame was 146 to 232 ms. Part of that is shaders compiling the first time a page is opened after an install.
- Screen reader text has not been checked with TalkBack.

## Targets

| Target | Status on this device |
|---|---|
| Under 1% missed frames | Met in 2 of 3 optimized normal runs. Not met in fast movement or as installed |
| Cold start under 2 s | Met by cinema.6 in 7 of 8 runs; the first start after compiling took 2.12 s |
| Idle memory under 150 MB | Not verified: readings were taken after movement, at 209-264 MB |
| Input response under 50 ms | Met on cinema.4 in this test: medians of 30-45 ms, without the remote and TV panel |
| Cached navigation under 100 ms | Not measured |
| Minimal dropped video frames | Met at 60 fps in one sample. Not met at 23.976 fps: about 2% of frames late |
