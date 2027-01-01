#!/bin/bash
# cadence.sh <layer-regex> <label>: same D-pad script; real present times of any layer (works for GL surfaces too)
export ANDROID_SERIAL=${ANDROID_SERIAL:?set ANDROID_SERIAL to the device}
OUT=${NUVIO_PERF_OUT:-/tmp/nuvio-perf}; L=$2
LAYER=$(adb shell dumpsys SurfaceFlinger --list | tr -d '\r' | grep -E "$1" | tail -1)
LAYER=$(echo "$LAYER" | sed -E 's/^RequestedLayerState\{//; s/ parentId=.*//; s/\}$//')
echo "layer: $LAYER"
adb shell "dumpsys SurfaceFlinger --latency-clear
(for i in \$(seq 1 17); do dumpsys SurfaceFlinger --latency '$LAYER'; sleep 0.9; done > /data/local/tmp/lat.txt) &
k(){ input keyevent \$1; sleep \$2; }
for i in 1 2 3 4 5 6 7 8; do k 22 0.25; done
for i in 1 2 3 4; do k 21 0.1; done
for i in 1 2 3 4; do k 20 0.45; done
for i in 1 2 3 4 5 6; do k 22 0.15; done
for i in 1 2 3 4; do k 19 0.45; done
wait"
adb pull /data/local/tmp/lat.txt $OUT/$L.lat >/dev/null
python3 -I - $OUT/$L.lat <<'P'
import sys
s=set()
for l in open(sys.argv[1]):
    p=l.split()
    if len(p)==3 and 0<int(p[1])<2**62: s.add(int(p[1]))
t=sorted(s); V=16.683
d=[(b-a)/1e6 for a,b in zip(t,t[1:])]
m=[x for x in d if x<150]          # gaps >150 ms are idle, not jank
slots=sum(max(1,round(x/V)) for x in m); miss=slots-len(m)
m.sort()
if m: print(f"frames={len(t)} motion_intervals={len(m)} missed_vsyncs={miss} ({100*miss/slots:.1f}% of slots) late_frames={sum(x>25 for x in m)} p90={m[int(.9*len(m))]:.1f} p99={m[int(.99*len(m))]:.1f} max={m[-1]:.1f} ms")
else: print('no data',len(t))
P
