#!/bin/bash
# bench.sh <package> <label> : identical D-pad script, FrameTimeline via perfetto. ~35 s
export ANDROID_SERIAL=${ANDROID_SERIAL:?set ANDROID_SERIAL to the device}
PKG=$1; L=$2; OUT=${NUVIO_PERF_OUT:-/tmp/nuvio-perf}; mkdir -p $OUT
cat > /tmp/cfg_$L <<C
buffers { size_kb: 32768 fill_policy: RING_BUFFER }
buffers { size_kb: 2048 fill_policy: RING_BUFFER }
data_sources { config { name: "android.surfaceflinger.frametimeline" target_buffer: 0 } }
data_sources { config { name: "linux.process_stats" target_buffer: 1 process_stats_config { scan_all_processes_on_start: true proc_stats_poll_ms: 1000 } } }
duration_ms: 24000
C
adb push /tmp/cfg_$L /data/local/tmp/cfg.txt >/dev/null
adb shell "dumpsys gfxinfo $PKG reset >/dev/null; (cat /data/local/tmp/cfg.txt | perfetto --txt -c - -o /data/misc/perfetto-traces/$L.pftrace >/dev/null 2>&1) & sleep 1
k(){ input keyevent \$1; sleep \$2; }
for i in 1 2 3 4 5 6 7 8; do k 22 0.25; done
for i in 1 2 3 4; do k 21 0.1; done
for i in 1 2 3 4; do k 20 0.45; done
for i in 1 2 3 4 5 6; do k 22 0.15; done
for i in 1 2 3 4; do k 19 0.45; done
input keyevent --longpress 22 22 22 22 22 22
wait"
adb pull /data/misc/perfetto-traces/$L.pftrace $OUT/ >/dev/null && adb shell rm /data/misc/perfetto-traces/$L.pftrace
adb shell "dumpsys gfxinfo $PKG" > $OUT/$L.gfx
grep -E 'Total frames|^Janky frames:|50th perc|90th perc|95th perc|99th perc|Slow UI|Slow issue|deadline missed:' $OUT/$L.gfx
ls -la $OUT/$L.pftrace
