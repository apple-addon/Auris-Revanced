#!/bin/sh
# Stage 2 USB DAC verification. Run only with a DAC attached and the debug APK
# installed. It never touches private app data; it reads system state and the
# app's own trace tag.
set -eu
ADB="${ADB:-/tmp/opencode/adbdev}"
PKG="${PKG:-com.dev.bitchord.revanced}"
echo "== USB DAC presence =="
$ADB shell cat /proc/asound/cards
$ADB shell dumpsys media.audio_flinger | grep -iE "usb|card|sample rate|format" | head -40
echo "== Audio routes =="
$ADB shell dumpsys audio | grep -iE "usb|device|route" | head -40
echo "== App trace: start playback, then inspect =="
$ADB logcat -c
$ADB shell am force-stop "$PKG"
$ADB shell am start -W -n "$PKG/com.music.bitchord.MainActivity" >/dev/null
sleep 3
$ADB shell cmd media_session dispatch play
sleep 8
$ADB logcat -d -v time | grep -E "PAWS.SESSION|PAWS.AUDIO|AUDIO_OUT|exclusive|usb|AurisDsp|FATAL" | tail -120
echo "== Rate switch probe (manual source files required) =="
echo "Play 44.1, 96, 48 and 192 kHz tracks and confirm the app trace rate and /proc/asound card rate."
echo "== Soak probe =="
echo "Run: $ADB shell dumpsys media.audio_flinger | grep -i xrun"
echo "STAGE2 script completed checks; inspect output for 'exclusive USB active', rate, and xrun=0."
