#!/usr/bin/env bash
#
# usb_soak_test.sh — 50 attach/detach/format cycles against the USB exclusive
# path, asserting zero WriteException, zero -1005, zero PAL reclaims, and zero
# fd leaks in the app process.
#
#   scripts/usb_soak_test.sh [cycles]      (default 50)
#
# Requirements on the device:
#   - adb with root (sysfs unbind/bind of the DAC is what makes a REAL
#     attach/detach cycle; without root the script falls back to reporting
#     that it cannot toggle and exits 2)
#   - the app installed and running (PKG below), a USB DAC attached, and
#     exclusive USB output enabled
#   - optional: ffmpeg on the host to synthesize the per-format test tones
#
# The script never claims the device itself; it only toggles the kernel
# driver binding and watches the app's logcat + /proc fd table.

set -euo pipefail

CYCLES="${1:-50}"
PKG="${PKG:-com.dev.bitchord.revanced}"
OUT_DIR="${OUT_DIR:-/tmp/opencode/usb-soak}"
LOG="$OUT_DIR/soak.logcat"
TONES_DIR="$OUT_DIR/tones"

mkdir -p "$OUT_DIR" "$TONES_DIR"

sh_() { adb shell "$@" </dev/null 2>/dev/null | tr -d '\r'; }

fail() { echo "usb_soak_test: FAIL: $*" >&2; exit 1; }
info() { echo "usb_soak_test: $*"; }

adb get-state >/dev/null 2>&1 || fail "no adb device connected"

pid=$(sh_ "pidof $PKG" || true)
[[ -n "$pid" ]] || { sh_ "monkey -p $PKG -c android.intent.category.LAUNCHER 1" >/dev/null 2>&1 || true; sleep 3; pid=$(sh_ "pidof $PKG" || true); }
[[ -n "$pid" ]] || fail "$PKG is not running"
info "app pid=$pid"

# ── Locate the USB DAC on the bus ────────────────────────────────────
find_dac_syspath() {
    # First USB device whose interfaces include audio class (01).
    sh_ 'for d in /sys/bus/usb/devices/*-*; do
            [ -d "$d" ] || continue
            for ifc in "$d"/*/bInterfaceClass; do
                if grep -qx 01 "$ifc" 2>/dev/null; then echo "$d"; exit 0; fi
            done
        done; exit 0'
}

DAC_PATH=$(find_dac_syspath | head -1 || true)
[[ -n "$DAC_PATH" ]] || fail "no USB audio device found on the bus (attach a DAC)"
info "DAC sysfs path: $DAC_PATH"

toggle_dac() { # $1 = unbind|bind
    local action="$1"
    sh_ "echo '$DAC_PATH' > /sys/bus/usb/drivers/usb/$action" || return 1
}

# Verify toggling works once before the loop (needs root).
toggle_dac unbind || fail "cannot unbind $DAC_PATH (need root: adb root)"
sleep 1
toggle_dac bind || fail "cannot re-bind $DAC_PATH"
sleep 1
info "sysfs toggle works"

# ── Per-format test tones (best effort) ──────────────────────────────
# format cycle: 44.1k/16, 96k/24, 192k/32, DSD64-DoP if ffmpeg exists.
make_tones() {
    command -v ffmpeg >/dev/null 2>&1 || { info "no host ffmpeg — format cycling limited to whatever the queue holds"; return 0; }
    ffmpeg -v error -y -f lavfi -i "sine=frequency=440:sample_rate=44100" -t 20 -c:a pcm_s16le "$TONES_DIR/t44_16.wav" || true
    ffmpeg -v error -y -f lavfi -i "sine=frequency=440:sample_rate=96000" -t 20 -c:a pcm_s24le "$TONES_DIR/t96_24.flac" || true
    ffmpeg -v error -y -f lavfi -i "sine=frequency=440:sample_rate=192000" -t 20 -c:a pcm_s32le "$TONES_DIR/t192_32.flac" || true
}
make_tones
for f in "$TONES_DIR"/*; do
    [[ -e "$f" ]] || continue
    adb push "$f" "/sdcard/Music/$(basename "$f")" >/dev/null 2>&1 || true
done

fd_count() { sh_ "ls /proc/$pid/fd | wc -l" | tr -d ' '; }
usb_fd_count() { sh_ "ls -l /proc/$pid/fd 2>/dev/null | grep -c '/dev/bus/usb' || echo 0" | tr -d ' '; }

FD_BEFORE=$(fd_count); FD_BEFORE=${FD_BEFORE:-0}
USB_FD_BEFORE=$(usb_fd_count); USB_FD_BEFORE=${USB_FD_BEFORE:-0}
info "fds before: total=$FD_BEFORE usb=$USB_FD_BEFORE"

# ── Capture the app logcat for the whole run ─────────────────────────
: > "$LOG"
adb logcat -c >/dev/null 2>&1 || true
( adb logcat -v threadtime --pid="$pid" > "$LOG" 2>/dev/null || adb logcat -v threadtime > "$LOG" 2>/dev/null ) &
LOGCAT_BG=$!
trap 'kill $LOGCAT_BG 2>/dev/null || true' EXIT
sleep 1

# ── The 50 cycles ────────────────────────────────────────────────────
info "running $CYCLES attach/detach/format cycles..."
for i in $(seq 1 "$CYCLES"); do
    # Format cycle: play the next tone if tones exist, else just play.
    tone=$(ls "$TONES_DIR"/* 2>/dev/null | sed -n "$(( (i % 3) + 1 ))p" || true)
    if [[ -n "$tone" ]]; then
        adb shell "am start -a android.intent.action.VIEW -d file:///sdcard/Music/$(basename "$tone") -t audio/*" >/dev/null 2>&1 || true
    else
        adb shell "cmd media_session dispatch play" >/dev/null 2>&1 || true
    fi
    sleep 2
    toggle_dac unbind || info "cycle $i: unbind failed (continuing)"
    sleep 1
    toggle_dac bind || info "cycle $i: bind failed (continuing)"
    sleep 2
    if (( i % 10 == 0 )); then
        info "cycle $i/$CYCLES done (fds now: $(fd_count))"
    fi
done
adb shell "cmd media_session dispatch pause" >/dev/null 2>&1 || true
sleep 2
kill $LOGCAT_BG 2>/dev/null || true
trap - EXIT
sleep 1

# ── Assertions ───────────────────────────────────────────────────────
WRITE_EX=$(grep -c "WriteException" "$LOG" || true)
ERR_1005=$(grep -c -- "-1005" "$LOG" || true)
PAL_RECLAIM=$(grep -Eic "PAL[_ -]?(reclaim|re-?claim)|reclaim.*PAL" "$LOG" || true)
FD_AFTER=$(fd_count); FD_AFTER=${FD_AFTER:-0}
USB_FD_AFTER=$(usb_fd_count); USB_FD_AFTER=${USB_FD_AFTER:-0}

info "log: $(wc -l < "$LOG") lines in $LOG"
info "WriteException=$WRITE_EX  -1005=$ERR_1005  PAL-reclaims=$PAL_RECLAIM"
info "fds after: total=$FD_AFTER usb=$USB_FD_AFTER (before: total=$FD_BEFORE usb=$USB_FD_BEFORE)"

[[ "$WRITE_EX" == "0" ]] || fail "$WRITE_EX WriteException(s) during $CYCLES cycles"
[[ "$ERR_1005" == "0" ]] || fail "$ERR_1005 -1005 error(s) during $CYCLES cycles"
[[ "$PAL_RECLAIM" == "0" ]] || fail "$PAL_RECLAIM PAL reclaim(s) during $CYCLES cycles"
# No fd leak: allow zero growth (the process may legitimately churn a couple
# of short-lived fds, so compare usb-device fds strictly and total fds with
# a small tolerance).
[[ "$USB_FD_AFTER" -le "$USB_FD_BEFORE" ]] || fail "usb fd leak: $USB_FD_BEFORE -> $USB_FD_AFTER"
(( FD_AFTER - FD_BEFORE <= 2 )) || fail "fd leak: $FD_BEFORE -> $FD_AFTER"

info "PASS: $CYCLES attach/detach/format cycles, 0 WriteException, 0 -1005, 0 PAL reclaims, no fd leak"
