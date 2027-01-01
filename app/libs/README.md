The binary ffmpeg extension was build with following decoders:

```
ENABLED_DECODERS=(vorbis opus flac alac pcm_mulaw pcm_alaw mp3 amrnb amrwb aac ac3 eac3 dca mlp truehd)
```

Complete [build instructions](https://github.com/androidx/media/blob/release/libraries/decoder_ffmpeg/README.md).

To assemble ``.aar``:

```
./gradlew :extension-ffmpeg:bundleReleaseAar
```

## Change in `lib-exoplayer-release.aar`

`scripts/patch_exoplayer_frame_release.py` lowers the limit in `VideoFrameReleaseControl` from 50 ms to 40 ms,
so a 24 fps frame isn't handed over while the one before it is still waiting. Run it again after replacing the
library; `VideoFrameHandOverTest` fails if it is missing.
