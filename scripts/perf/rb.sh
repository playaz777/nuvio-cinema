#!/bin/bash
# rb.sh <run> : compose, canvas, gles back to back; checks the device stayed awake
export ANDROID_SERIAL=${ANDROID_SERIAL:?set ANDROID_SERIAL to the device}; P=com.nuviocinema.renderbench; touch /tmp/bench.lock; trap 'rm -f /tmp/bench.lock' EXIT
awake(){ adb shell dumpsys power | grep -q "mWakefulness=Awake"; }
for m in ${2:-compose canvas gles}; do
  awake || { echo "ABORT: device asleep"; exit 3; }
  adb shell "am force-stop $P; am start -W -n $P/.BenchActivity --es mode $m" >/dev/null; sleep 2.5
  timeout 10 adb exec-out screencap -p > ${NUVIO_PERF_OUT:-/tmp/nuvio-perf}/rb_$m.png
  adb shell dumpsys gfxinfo $P reset >/dev/null
  if [ $m = gles ]; then R="SurfaceView\[$P.*BLAST"; else R="$P/$P.BenchActivity#"; fi
  echo "$m #$1 $(timeout 50 "$(dirname "$0")"/cadence.sh "$R" rb_${m}_$1 | tail -1)"
  adb shell dumpsys gfxinfo $P | grep -E 'Total frames|^Janky frames:|50th perc|90th perc|99th perc|Slow UI' | tr -d '\r' | tr '\n' ';'; echo
  adb shell "dumpsys power | grep -o 'mWakefulness=.*'; dumpsys meminfo $P | grep 'TOTAL PSS'" | tr -s ' ' | tr '\n' ' '; echo
done
