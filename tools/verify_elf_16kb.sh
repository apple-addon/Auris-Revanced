#!/bin/sh
# Verify every arm64-v8a .so packaged in the APK has 16 KB LOAD alignment,
# RELRO and BIND_NOW. Exits non-zero on the first failure.
set -eu
APK="${1:-app/build/outputs/apk/dev/debug/app-dev-arm64-v8a-debug.apk}"
[ -f "$APK" ] || { echo "APK not found: $APK" >&2; exit 2; }
TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT
unzip -q "$APK" 'lib/arm64-v8a/*.so' -d "$TMP"
FAIL=0
for so in "$TMP"/lib/arm64-v8a/*.so; do
  name="$(basename "$so")"
  align="$(readelf -lW "$so" | awk '/LOAD/{print $NF}' | sort -u | tr '\n' ' ')"
  relro="$(readelf -lW "$so" | grep -c 'GNU_RELRO' || true)"
  bind="$(readelf -dW "$so" | grep -c 'BIND_NOW' || true)"
  ok=1
  case "$align" in *0x4000*) ;; *) ok=0 ;; esac
  [ "$relro" -ge 1 ] || ok=0
  [ "$bind" -ge 1 ] || ok=0
  if [ "$ok" -eq 1 ]; then
    printf 'PASS %-40s align=%s relro=%s bind_now=%s\n' "$name" "$align" "$relro" "$bind"
  else
    printf 'FAIL %-40s align=%s relro=%s bind_now=%s\n' "$name" "$align" "$relro" "$bind" >&2
    FAIL=1
  fi
done
[ "$FAIL" -eq 0 ] || exit 1
echo "16 KB / RELRO / BIND_NOW: all packed arm64 libs PASS"
