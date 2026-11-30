#!/usr/bin/env bash
#
# verify_on_device.sh — on-device gate for the Worker 7A reference chain
# (branch Exclusive-V2). Read-only: it only runs adb shell reads (getprop,
# getconf, stat, ls, readlink, logcat, dumpsys) and never installs, pushes,
# or mutates anything on the device.
#
# Checks:
#   1. device reachable, arm64-v8a ABI, kernel page size reported
#   2. staged reference host APKs under files/reference are read-only (0444)
#   3. files/Plugins/*.so entries are symlinks resolving to the packaged
#      libhiby_plugin_* targets in nativeLibraryDir
#   4. engine/router/arbiter/PAWS/HiBy subsystems produced logcat lines
#   5. ALSA (/proc/asound) and AudioFlinger (dumpsys audio) state captured
#   6. FAIL-CLOSED: logcat must not contain WriteException, -1005, VA_DRIFT,
#      PAWS_ERR_, "Writable dex", "avc denied execute", UnsatisfiedLinkError
#
# Exit codes: 0 = all checks passed, 1 = at least one check failed,
#             2 = no usable device / adb missing.
#
# Env overrides: PKG (default com.music.bitchord), ADB (default adb),
#                SERIAL (adb -s target), LOG_DIR (default $TMPDIR/auris-verify-logs).

set -euo pipefail

PKG="${PKG:-com.music.bitchord}"
ADB_BIN="${ADB:-adb}"
LOG_DIR="${LOG_DIR:-${TMPDIR:-/tmp}/auris-verify-logs}"
SERIAL_ARG=()
if [[ -n "${SERIAL:-}" ]]; then
    SERIAL_ARG=(-s "$SERIAL")
fi

FAILURES=0

note() { printf '[info] %s\n' "$*"; }
pass() { printf '[PASS] %s\n' "$*"; }
fail() { printf '[FAIL] %s\n' "$*"; FAILURES=$((FAILURES + 1)); }

adb_cmd() { "$ADB_BIN" "${SERIAL_ARG[@]}" "$@"; }
# One pre-quoted command string; the device shell re-parses it, so paths with
# spaces must be single-quoted inside the string by the caller.
sh_() { adb_cmd shell "$*" </dev/null | tr -d '\r'; }

if ! command -v "$ADB_BIN" >/dev/null 2>&1; then
    echo "verify_on_device.sh: adb binary '$ADB_BIN' not found" >&2
    exit 2
fi

STATE="$(adb_cmd get-state 2>/dev/null || true)"
if [[ "$STATE" != "device" ]]; then
    echo "verify_on_device.sh: no device in state 'device' (got '${STATE:-none}')" >&2
    exit 2
fi
note "device: $(sh_ 'getprop ro.product.model') / API $(sh_ 'getprop ro.build.version.sdk')"

# --- 1. ABI and page size ---------------------------------------------------
ABI="$(sh_ 'getprop ro.product.cpu.abi' || true)"
ABILIST="$(sh_ 'getprop ro.product.cpu.abilist' || true)"
MACHINE="$(sh_ 'uname -m' || true)"
PAGE_SIZE="$(sh_ 'getconf PAGE_SIZE' 2>/dev/null || sh_ 'getconf PAGESIZE' 2>/dev/null || echo unknown)"
note "ro.product.cpu.abi=$ABI abilist=$ABILIST uname -m=$MACHINE page_size=$PAGE_SIZE"
if [[ "$ABI" == "arm64-v8a" && "$MACHINE" == "aarch64" ]]; then
    pass "ABI arm64-v8a / aarch64"
else
    fail "expected arm64-v8a + aarch64, got abi='$ABI' machine='$MACHINE'"
fi
case "$PAGE_SIZE" in
    4096|16384) pass "kernel page size $PAGE_SIZE" ;;
    *) fail "kernel page size not reported as 4096/16384 (got '$PAGE_SIZE')" ;;
esac

# --- 2. read-only reference host APKs ---------------------------------------
REF_DIR="/data/data/$PKG/files/reference"
APK_NAMES="$(sh_ "ls -1 '$REF_DIR' 2>/dev/null" | grep '\.apk$' || true)"
if [[ -z "$APK_NAMES" ]]; then
    fail "no host APKs staged under $REF_DIR"
else
    while IFS= read -r apk; do
        [[ -n "$apk" ]] || continue
        mode="$(sh_ "stat -c %a '$REF_DIR/$apk'" 2>/dev/null || true)"
        if [[ ! "$mode" =~ ^[0-7]{3,4}$ ]]; then
            fail "cannot stat host APK: $REF_DIR/$apk (mode '$mode')"
        elif [[ "$((8#$mode & 8#222))" -eq 0 ]]; then
            pass "host APK read-only: $apk (mode $mode)"
        else
            fail "host APK writable: $apk (mode $mode, want no write bits / 0444)"
        fi
    done <<< "$APK_NAMES"
    note "staged host APKs: $(echo "$APK_NAMES" | tr '\n' ' ')"
fi

# --- 3. HiBy plugin symlinks -------------------------------------------------
PLUGINS_DIR="/data/data/$PKG/files/Plugins"
declare -A PLUGIN_TARGETS=(
    ["Balance.so"]="libhiby_plugin_balance.so"
    ["EFOSVirtualizer V1.86.so"]="libhiby_plugin_efos_virtualizer.so"
    ["EFOSpatializer V1.62.so"]="libhiby_plugin_efos_spatializer.so"
    ["Sound Field.so"]="libhiby_plugin_sound_field.so"
)
for link_name in "${!PLUGIN_TARGETS[@]}"; do
    link="$PLUGINS_DIR/$link_name"
    want_target="${PLUGIN_TARGETS[$link_name]}"
    if ! sh_ "test -L '$link'"; then
        fail "plugin entry is not a symlink: $link"
        continue
    fi
    target="$(sh_ "readlink '$link'" 2>/dev/null || true)"
    if [[ -z "$target" || "$target" != /* ]]; then
        fail "plugin symlink has empty/non-absolute target: $link -> '$target'"
        continue
    fi
    if [[ "$(basename "$target")" != "$want_target" ]]; then
        fail "plugin symlink target mismatch: $link -> '$target' (want $want_target)"
        continue
    fi
    if sh_ "test -f '$target'"; then
        pass "plugin symlink ok: $link_name -> $target"
    else
        fail "plugin symlink dangles: $link -> '$target'"
    fi
done

# --- 4. engine / router / arbiter / PAWS / HiBy logcat lines -----------------
mkdir -p "$LOG_DIR"
if adb_cmd logcat -d -b all </dev/null 2>/dev/null | tr -d '\r' > "$LOG_DIR/logcat-all.txt" && [[ -s "$LOG_DIR/logcat-all.txt" ]]; then
    LOGCAT_FILE="$LOG_DIR/logcat-all.txt"
else
    adb_cmd logcat -d </dev/null 2>/dev/null | tr -d '\r' > "$LOG_DIR/logcat-all.txt" || true
    LOGCAT_FILE="$LOG_DIR/logcat-all.txt"
fi
note "logcat dump saved to $LOGCAT_FILE ($(wc -l < "$LOGCAT_FILE") lines)"
SUBSYSTEM_RE='ReferenceEngine|Engine|Router|Arbiter|PAWS|Paws|HiBy|HIBY|hiby|auriscore|AurisCore'
SUBSYSTEM_HITS="$(grep -cE "$SUBSYSTEM_RE" "$LOGCAT_FILE" || true)"
if [[ "${SUBSYSTEM_HITS:-0}" -gt 0 ]]; then
    pass "engine/router/arbiter/PAWS/HiBy log lines present ($SUBSYSTEM_HITS)"
    grep -E "$SUBSYSTEM_RE" "$LOGCAT_FILE" | tail -n 20 | sed 's/^/[info]   /'
else
    fail "no engine/router/arbiter/PAWS/HiBy log lines in logcat"
fi

# --- 5. ALSA / AudioFlinger isolation state ----------------------------------
AUDIO_DUMP="$(sh_ 'dumpsys audio' 2>/dev/null || true)"
printf '%s\n' "$AUDIO_DUMP" > "$LOG_DIR/dumpsys-audio.txt"
if [[ -n "$AUDIO_DUMP" ]]; then
    pass "AudioFlinger responded to dumpsys audio ($(printf '%s\n' "$AUDIO_DUMP" | wc -l) lines, saved)"
else
    fail "dumpsys audio returned nothing"
fi
PKG_AUDIO_LINES="$(printf '%s\n' "$AUDIO_DUMP" | grep -F "$PKG" || true)"
if [[ -n "$PKG_AUDIO_LINES" ]]; then
    pass "AudioFlinger shows tracks for $PKG:"
    printf '%s\n' "$PKG_AUDIO_LINES" | head -n 10 | sed 's/^/[info]   /'
else
    note "AudioFlinger shows no active tracks for $PKG (nothing playing at capture time)"
fi
USB_LINES="$(printf '%s\n' "$AUDIO_DUMP" | grep -iE 'usb' | head -n 20 || true)"
if [[ -n "$USB_LINES" ]]; then
    note "USB audio devices reported by AudioFlinger:"
    printf '%s\n' "$USB_LINES" | sed 's/^/[info]   /'
else
    note "no USB devices listed in dumpsys audio"
fi
ASOUND="$(sh_ 'ls /proc/asound 2>/dev/null' || true)"
if [[ -n "$ASOUND" ]]; then
    pass "ALSA present (/proc/asound): $(echo "$ASOUND" | tr '\n' ' ')"
else
    note "no /proc/asound entries (USB-only path or ALSA hidden)"
fi
CARDS="$(sh_ 'cat /proc/asound/cards 2>/dev/null' || true)"
[[ -z "$CARDS" ]] || printf '%s\n' "$CARDS" | sed 's/^/[info] alsa card: /'

# --- 6. fail-closed grep over the captured logcat ---------------------------
declare -a BAD_PATTERNS=(
    "WriteException"
    "-1005"
    "VA_DRIFT"
    "PAWS_ERR_"
    "Writable dex"
    "avc denied execute"
    "UnsatisfiedLinkError"
)
BAD_TOTAL=0
for pattern in "${BAD_PATTERNS[@]}"; do
    hits="$(grep -F -c -- "$pattern" "$LOGCAT_FILE" || true)"
    hits="${hits:-0}"
    if [[ "$hits" -gt 0 ]]; then
        BAD_TOTAL=$((BAD_TOTAL + hits))
        fail "fail-closed pattern '$pattern' found $hits time(s) in logcat:"
        grep -F -- "$pattern" "$LOGCAT_FILE" | tail -n 10 | sed 's/^/[info]   /'
    else
        pass "fail-closed: no '$pattern' in logcat"
    fi
done

# --- summary -----------------------------------------------------------------
echo
if [[ "$FAILURES" -gt 0 ]]; then
    echo "verify_on_device.sh: $FAILURES check(s) FAILED (logcat: $LOGCAT_FILE)" >&2
    exit 1
fi
pass "all checks passed (logs in $LOG_DIR)"
exit 0
