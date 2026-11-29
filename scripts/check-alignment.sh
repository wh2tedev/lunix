#!/usr/bin/env bash
# Checks the native libraries actually packaged in an APK for 16 KB segment alignment.
set -euo pipefail
work=$(mktemp -d); trap 'rm -rf "$work"' EXIT
unzip -q "$1" 'lib/arm64-v8a/*' -d "$work"
status=0
for lib in "$work"/lib/arm64-v8a/*.so; do
  name=$(basename "$lib")
  min=
  for a in $(readelf -lW "$lib" | awk '$1=="LOAD"{print $NF}'); do
    if [ -z "$min" ] || (( a < min )); then min=$((a)); fi
  done
  echo "$name: $min"
  if (( min < 16384 )); then
    echo "::warning::$name is not 16 KB aligned"
    [ "$name" = libtermux.so ] && status=1
  fi
done
exit $status
