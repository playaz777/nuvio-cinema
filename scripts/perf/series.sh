#!/bin/bash
# series.sh <pkg> <component> <label> <runs> : cold starts + navigation benches, sequential on purpose
export ANDROID_SERIAL=${ANDROID_SERIAL:?set ANDROID_SERIAL to the device}
P=$1; C=$2; L=$3; N=$4
for i in $(seq 1 $N); do
  adb shell am force-stop $P; sleep 2
  echo "$L run$i $(adb shell am start -W -n $C | grep TotalTime | tr -d '\r')"
  sleep 12; timeout 90 "$(dirname "$0")"/bench.sh $P ${L}_$i >/dev/null
done
python3 -I "$(dirname "$0")"/ft.py $P ${NUVIO_PERF_OUT:-/tmp/nuvio-perf}/${L}_*.pftrace
adb shell dumpsys meminfo $P | grep -E "TOTAL PSS"
