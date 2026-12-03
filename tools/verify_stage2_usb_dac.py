#!/usr/bin/env python3
"""Stage 2 physical USB DAC gate runner.

Requires the debug APK, a granted Shanling UA4 (or another UAC2 DAC), and the
ADB wrapper in $ADB. Runs the on-device probe scenarios and prints a scorecard.
The 10-minute soak and the physical yank are separate flags/actions.
"""
from __future__ import annotations

import argparse
import json
import os
import secrets
import subprocess
import sys
import time

ADB = os.environ.get("ADB", "/tmp/opencode/adbdev")
PKG = os.environ.get("AURIS_PACKAGE", "com.dev.bitchord.revanced")
REMOTE = f"/sdcard/Android/data/{PKG}/files/paws_selftest"
LOCAL = os.environ.get("AURIS_STAGE2_DIR", "/tmp/opencode/stage2_probe")
ROWS: list[dict] = []


def check(name: str, ok: bool, detail: str) -> None:
    ROWS.append({"gate": name, "status": "PASS" if ok else "FAIL", "detail": detail})
    print(f"{name:46s} {'PASS' if ok else 'FAIL'}  {detail}")


def adb(*args: str, timeout: int = 60) -> subprocess.CompletedProcess:
    return subprocess.run([ADB, *args], text=True, capture_output=True, timeout=timeout)


def run(scenario: str, json_name: str, extras: list[str] | None = None, wait: int = 45) -> dict:
    token = f"{scenario}-{time.time_ns()}-{secrets.randbelow(1000)}"
    adb("shell", "rm", "-f", f"{REMOTE}/done.txt")
    adb("shell", "am", "force-stop", PKG)
    cmd = [
        "shell", "am", "broadcast", "--include-stopped-packages",
        "-a", "com.music.bitchord.PAWS_SELFTEST", "-p", PKG,
        "--es", "scenario", scenario, "--es", "token", token,
    ]
    cmd.extend(extras or [])
    adb(*cmd, timeout=90)
    deadline = time.time() + wait
    while time.time() < deadline:
        time.sleep(1)
        result = adb("shell", "cat", f"{REMOTE}/done.txt", timeout=15)
        line = result.stdout.strip().splitlines()[0] if result.stdout.strip() else ""
        if line.startswith(f"{scenario} {token} "):
            break
    else:
        raise RuntimeError(f"{scenario}: done timeout")
    os.makedirs(LOCAL, exist_ok=True)
    adb("pull", f"{REMOTE}/{json_name}", os.path.join(LOCAL, json_name), timeout=90)
    with open(os.path.join(LOCAL, json_name), encoding="utf-8") as handle:
        return json.load(handle)


def replay(rate: int, bits: int, seconds: int = 1) -> dict:
    return run(
        "usb_play",
        f"usb_play_{rate}_{bits}.json",
        ["--ei", "rate", str(rate), "--ei", "bits", str(bits),
         "--ei", "seconds", str(seconds)],
    )


def gate0() -> dict:
    data = run("usb_descriptors", "usb_descriptors.json")
    check("Gate 0 DAC identity", data.get("name") == "Shanling UA4" and
          data.get("vendorId") == 0x20B1 and data.get("productId") == 0x3026,
          f"{data.get('name')} {data.get('vendorId'):04x}:{data.get('productId'):04x}")
    check("Gate 0 UAC2 / clock / feedback", data.get("uacVersion") == 200 and
          data.get("clockSourceId") == 5 and data.get("endpointFeedback") == 129 and
          data.get("feedbackPacketSize") == 4,
          f"uac={data.get('uacVersion')} clock={data.get('clockSourceId')} "
          f"feedback=0x{data.get('endpointFeedback', 0):02x}/{data.get('feedbackPacketSize')}B")
    alts = {alt["bBitResolution"]: alt for alt in data.get("alts", [])}
    check("Gate 0 alt formats", alts.get(16, {}).get("bSubframeSize") == 2 and
          alts.get(24, {}).get("bSubframeSize") == 3 and
          alts.get(32, {}).get("bSubframeSize") == 4,
          "S16_LE / S24_3LE / S32_LE present")
    check("Gate 0 Feature Unit", data.get("featureAttached") is True and
          data.get("featureUnitId") == 3 and data.get("featureMinDb") == -63.5 and
          data.get("featureMaxDb") == 0.0,
          f"FU{data.get('featureUnitId')} {data.get('featureMinDb')}..{data.get('featureMaxDb')} dB "
          f"res={data.get('featureResDb')} dB")
    raw_dsd = any(alt.get("rawDsd") for alt in data.get("alts", []))
    raw_alts = [alt for alt in data.get("alts", []) if alt.get("rawDsd")]
    check("Gate 0 DSD/DoP descriptors",
          any(alt.get("alt") == 4 and alt.get("rawFormats") == 0x80000000 for alt in raw_alts)
              and 705_600 in data.get("supportedRates", []),
          f"raw alt(s)={[(a['alt'], hex(a['rawFormats'])) for a in raw_alts]}, "
          f"705600={'705600' in [str(r) for r in data.get('supportedRates', [])]}, "
          f"GET_RANGE={data.get('clockRangeBytes')}B")
    return data


def gate1() -> None:
    cases = [(44_100, 16)]
    cases += [(rate, 24) for rate in
              (32_000, 44_100, 48_000, 64_000, 88_200, 96_000, 128_000,
               176_400, 192_000, 256_000, 352_800, 384_000, 512_000, 705_600, 768_000)]
    cases += [(rate, 32) for rate in (44_100, 48_000, 96_000, 384_000, 768_000)]
    worst = 0.0
    failures = []
    for rate, bits in cases:
        data = replay(rate, bits)
        ppm = abs(float(data.get("feedbackPpm", 999.0)))
        worst = max(worst, ppm)
        good = (
            data.get("hashMatch") is True and
            data.get("readbackRate") == rate and
            data.get("feedbackCount", 0) > 0 and
            ppm <= 100.0 and
            data.get("xrunCount") == 0 and
            data.get("transportStrikes") == 0 and
            data.get("detached") is False
        )
        if not good:
            failures.append(f"{rate}/{bits}")
    check("Gate 1 integer PCM matrix", not failures,
          f"{len(cases) - len(failures)}/{len(cases)} exact, worst feedback {worst:.1f} ppm"
          + (f", failed {failures}" if failures else ""))


def gate2() -> None:
    data = run("usb_volume", "usb_volume.json", ["--ei", "rate", "48000"])
    levels = data.get("levels", [])
    good = len(levels) == 5 and all(
        level.get("set") is True and level.get("hashMatch") is True for level in levels
    )
    check("Gate 2 Feature Unit volume", good and data.get("xrunCount") == 0,
          f"FU{data.get('featureUnitId')} levels="
          + ",".join(f"{level.get('readbackDb')}dB" for level in levels)
          + f" xrun={data.get('xrunCount')}")


def gate3() -> None:
    data = run("usb_processed", "usb_processed.json",
               ["--ei", "sourceRate", "44100", "--ei", "targetRate", "96000",
                "--ei", "seconds", "4"])
    transitions = data.get("transitionMs", [])
    good = (
        data.get("activeRate") == 96_000 and data.get("wireBits") == 24 and
        data.get("clockMatched") is True and data.get("hardwareVolume") is True and
        data.get("feedbackCount", 0) > 0 and
        abs(float(data.get("feedbackRateHz", 0)) / 96_000 - 1.0) * 1e6 <= 100.0 and
        data.get("xrunCount") == 0 and data.get("transportStrikes") == 0 and
        data.get("toggleCycles") == 10 and len(transitions) == 10 and
        max(transitions) < 30 and not data.get("lastFailure")
    )
    check("Gate 3 unified DSP -> SoX -> dither -> USB", good,
          f"rate={data.get('activeRate')} wire={data.get('wireBits')} "
          f"feedback={data.get('feedbackRateHz'):.1f}Hz "
          f"toggles={data.get('toggleCycles')} max={max(transitions) if transitions else -1}ms "
          f"peak={data.get('outputPeak'):.3f} xrun={data.get('xrunCount')}")
    ext = run("usb_processed", "usb_processed.json",
              ["--ei", "sourceRate", "44100", "--ei", "targetRate", "44100",
               "--ei", "seconds", "4", "--ez", "extended", "true"])
    check("Gate 3 Extended Range over USB",
          ext.get("extended") is True and ext.get("outputPeak", 2.0) <= 0.9662 and
          ext.get("xrunCount") == 0 and ext.get("transportStrikes") == 0 and
          not ext.get("lastFailure"),
          f"peak={ext.get('outputPeak'):.6f} xrun={ext.get('xrunCount')} "
          f"strikes={ext.get('transportStrikes')}")


def gate4() -> None:
    data = run("usb_rates", "usb_rates.json", wait=60)
    results = data.get("results", [])
    bad = [item for item in results if not (
        item.get("hashMatch") is True and item.get("readbackRate") == item.get("rate") and
        item.get("xrunCount") == 0 and item.get("transportStrikes") == 0 and
        item.get("detached") is False
    )]
    check("Gate 4 rapid rate switching", len(results) >= 10 and not bad,
          f"{len(results)} transitions, exact={len(results) - len(bad)}, "
          f"strikes={sum(int(r.get('transportStrikes', 0)) for r in results)}, "
          f"xruns={sum(int(r.get('xrunCount', 0)) for r in results)}")


def gate5() -> None:
    good = []
    for rate in (176_400, 352_800):
        data = run("usb_dop", f"usb_dop_{rate}_24.json",
                   ["--ei", "rate", str(rate), "--ei", "seconds", "2"])
        ok = (data.get("hashMatch") is True and data.get("xrunCount") == 0 and
              data.get("transportStrikes") == 0 and data.get("readbackRate") == rate)
        good.append(ok)
    check("Gate 5 DoP PCM24", all(good), "176.4 kHz / 352.8 kHz lock, exact DoP payload")
    native = []
    for dsd, carrier in ((2_822_400, 88_200), (5_644_800, 176_400),
                         (11_289_600, 352_800), (22_579_200, 705_600)):
        data = run("usb_dsd", f"usb_dsd_{dsd}.json",
                   ["--ei", "dsdRate", str(dsd), "--ei", "seconds", "2"])
        ok = (data.get("rawDsd") is True and data.get("alt") == 4 and
              data.get("hashMatch") is True and data.get("xrunCount") == 0 and
              data.get("transportStrikes") == 0 and
              data.get("readbackRate") == carrier)
        native.append(ok)
    check("Gate 5 Native DSD_U32_BE", all(native),
          "DSD64/128/256/512 -> alt4 at 88.2/176.4/352.8/705.6 kHz, exact payload")


def gate6() -> None:
    data = run("usb_os_bitperfect", "usb_os_bitperfect.json")
    active = data.get("thirdActive") or data.get("firstActive") or data.get("secondActive")
    clean_fallback = bool(data.get("firstDetail") or data.get("secondDetail")) and \
        data.get("afterClearBehavior") == -1
    check("Gate 6 Android 14+ mixer fallback", bool(active) or clean_fallback,
          "active" if active else f"unavailable, clean fallback ({data.get('thirdDetail')})")


def soak(seconds: int) -> None:
    adb("shell", "rm", "-f", f"{REMOTE}/done.txt")
    adb("shell", "am", "force-stop", PKG)
    token = f"soak-{time.time_ns()}"
    adb("shell", "am", "start-foreground-service", "-n",
        f"{PKG}/com.music.bitchord.playback.reference.paws.Stage2SoakService",
        "--ei", "seconds", str(seconds), "--es", "token", token, timeout=20)
    time.sleep(seconds + 25)
    os.makedirs(LOCAL, exist_ok=True)
    adb("pull", f"{REMOTE}/usb_soak.json", os.path.join(LOCAL, "usb_soak.json"), timeout=90)
    with open(os.path.join(LOCAL, "usb_soak.json"), encoding="utf-8") as handle:
        data = json.load(handle)
    check("Gate 7 10-minute soak", data.get("xrunCount") == 0 and
          data.get("transportStrikes") == 0 and data.get("detached") is False,
          f"{data.get('seconds')}s frames={data.get('framesWritten')} "
          f"feedback={data.get('feedbackRateHz'):.1f}Hz xrun={data.get('xrunCount')}")


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--soak", type=int, default=0,
                        help="also run the screen-off soak for N seconds (600 = gate)")
    parser.add_argument("--skip-matrix", action="store_true")
    args = parser.parse_args()
    gate0()
    if not args.skip_matrix:
        gate1()
    gate2()
    gate3()
    gate4()
    gate5()
    gate6()
    if args.soak:
        soak(args.soak)
    failures = sum(1 for row in ROWS if row["status"] != "PASS")
    print(f"\n{len(ROWS) - failures}/{len(ROWS)} gates PASS")
    return 1 if failures else 0


if __name__ == "__main__":
    sys.exit(main())
