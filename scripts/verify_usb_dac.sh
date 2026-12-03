#!/bin/sh
# Stage 2 USB DAC verification. Run only with a DAC attached and the debug APK
# installed. It never touches private app data; it reads system state and the
# app's own trace tag.
set -u
ADB="${ADB:-/tmp/opencode/adbdev}"
PKG="${PKG:-com.dev.bitchord.revanced}"

echo "== ADB =="
$ADB devices -l

echo "== USB DAC descriptors (Android host manager) =="
$ADB shell dumpsys usb 2>/dev/null | sed -n '/host_manager=/,/num_connects/p' | head -220 || true

echo "== USB permissions =="
$ADB shell dumpsys usb 2>/dev/null | sed -n '/permissions_manager=/,/^  }/p' | head -40 || true

echo "== Kernel ALSA cards (may be denied on retail Android) =="
$ADB shell cat /proc/asound/cards 2>&1 || true

echo "== AudioFlinger / active outputs =="
$ADB shell dumpsys media.audio_flinger 2>/dev/null | grep -iE "usb|Shanling|Output thread|Standby|Underruns" | head -80 || true

echo "== Audio routes =="
$ADB shell dumpsys audio 2>/dev/null | grep -iE "usb_headset|Shanling|Connected devices" | head -40 || true

echo "== USB DAC capability probes (debug build) =="
echo "Run: $ADB shell am broadcast --include-stopped-packages \\"
echo "  -a com.music.bitchord.PAWS_SELFTEST -p $PKG \\"
echo "  --es scenario usb_descriptors --es token gate0"
echo "Then: $ADB shell cat /sdcard/Android/data/$PKG/files/paws_selftest/usb_descriptors.json"
echo "PCM: --es scenario usb_play --ei rate 48000 --ei bits 24 --ei seconds 2"
echo "DoP: --es scenario usb_dop --ei rate 176400 --ei seconds 2"
echo "Volume: --es scenario usb_volume --ei rate 48000"
echo "Processed: --es scenario usb_processed --ei sourceRate 44100 --ei targetRate 96000"
echo "Rate matrix: --es scenario usb_rates"
echo "OS fallback: --es scenario usb_os_bitperfect"
echo "Soak: $ADB shell am start-foreground-service -n $PKG/com.music.bitchord.playback.reference.paws.Stage2SoakService --ei seconds 600"
echo "Yank: --es scenario usb_yank"
echo "STAGE2 script completed static checks; parse the JSON probes for the pass/fail scorecard."
