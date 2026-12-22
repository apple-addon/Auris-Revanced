#!/usr/bin/env python3
"""Deterministic exactness fixtures for Worker 7A (branch Exclusive-V2).

Stdlib-only WAV writer (no `wave`-module quirks: the RIFF header is packed
by hand so 24-bit output is byte-exact and reproducible). Every fixture uses
``random.Random(42)`` and fixed-point-free float math in a fixed evaluation
order, so the outputs are bit-identical on any CPython 3.x host.

Signal layout (identical content in all three fixtures, scaled per format):

  frame 0                 full-scale positive impulse, both channels
  frames 1 .. 5*sr        1 kHz sine at -0.5 dBFS, both channels
  frames 5*sr+1 .. N-1    -90 dBFS TPDF noise (sum of two U(-0.5, 0.5)),
                          independent draws for L and R

where N = 10*sr is the total frame count of the 10 s fixture.

Outputs (all NEW files, written under --out-dir):

  fixture_44100_s16_stereo.wav   44.1 kHz, 16-bit (2-byte) signed LE PCM
  fixture_96000_s24_stereo.wav   96 kHz, 24-bit (3-byte) signed LE PCM
  fixture_192000_s32_stereo.wav  192 kHz, 32-bit (4-byte) signed LE PCM
  expected_hashes.json           per fixture: raw-PCM SHA-256 of the `data`
                                 chunk only (WAV header excluded), whole-file
                                 SHA-256, file size, and the WAV format fields

``--check`` regenerates everything in memory and verifies the on-disk files
without writing anything (exit 0 = match, 1 = mismatch, 2 = missing files).
"""

from __future__ import annotations

import argparse
import hashlib
import json
import math
import random
import struct
import sys
from pathlib import Path

SCRIPT_PROJECT_ROOT = Path(__file__).resolve().parents[1]
DEFAULT_OUT_DIR = SCRIPT_PROJECT_ROOT / "app" / "src" / "test" / "resources" / "exact"

SEED = 42
DURATION_SECONDS = 10
SINE_SECONDS = 5
CHANNELS = 2
IMPULSE_FRAME = 0
SINE_HZ = 1000.0
SINE_DBFS = -0.5
NOISE_DBFS = -90.0

# (file name, sample rate, bytes per sample); 2/3/4-byte signed LE PCM.
FIXTURES = [
    ("fixture_44100_s16_stereo.wav", 44100, 2),
    ("fixture_96000_s24_stereo.wav", 96000, 3),
    ("fixture_192000_s32_stereo.wav", 192000, 4),
]

WAV_HEADER_SIZE = 44


def quantize(value: float, bytes_per_sample: int) -> int:
    """Round half away from zero and clamp into the signed range."""
    limit = 1 << (8 * bytes_per_sample - 1)
    if value >= 0.0:
        rounded = int(math.floor(value + 0.5))
    else:
        rounded = -int(math.floor(-value + 0.5))
    return max(-limit, min(limit - 1, rounded))


def pack_sample(value: int, bytes_per_sample: int) -> bytes:
    """Encode one signed sample as unsigned little-endian two's complement."""
    mask = (1 << (8 * bytes_per_sample)) - 1
    return (value & mask).to_bytes(bytes_per_sample, "little")


def wav_header(sample_rate: int, channels: int, bytes_per_sample: int, data_size: int) -> bytes:
    """Canonical 44-byte RIFF/WAVE header for uncompressed PCM (format tag 1)."""
    bits = 8 * bytes_per_sample
    block_align = channels * bytes_per_sample
    byte_rate = sample_rate * block_align
    return b"".join(
        [
            b"RIFF",
            struct.pack("<I", 36 + data_size),
            b"WAVE",
            b"fmt ",
            struct.pack("<IHHIIHH", 16, 1, channels, sample_rate, byte_rate, block_align, bits),
            b"data",
            struct.pack("<I", data_size),
        ]
    )


def generate_pcm(sample_rate: int, bytes_per_sample: int) -> bytes:
    """Build the raw interleaved stereo PCM payload (no WAV header).

    A fresh ``random.Random(SEED)`` per fixture keeps each file independent
    and reproducible; the draw order is fixed (L then R, noise segment only).
    """
    rng = random.Random(SEED)
    frames = DURATION_SECONDS * sample_rate
    sine_end = SINE_SECONDS * sample_rate  # frames 1..sine_end are the sine
    full_scale = float(1 << (8 * bytes_per_sample - 1))
    sine_amp = (10.0 ** (SINE_DBFS / 20.0)) * full_scale
    noise_amp = (10.0 ** (NOISE_DBFS / 20.0)) * full_scale
    pcm = bytearray()
    for frame in range(frames):
        if frame == IMPULSE_FRAME:
            left = right = quantize(full_scale, bytes_per_sample)
        elif frame <= sine_end:
            phase = 2.0 * math.pi * SINE_HZ * frame / sample_rate
            left = right = quantize(sine_amp * math.sin(phase), bytes_per_sample)
        else:
            left = quantize(noise_amp * ((rng.random() - 0.5) + (rng.random() - 0.5)), bytes_per_sample)
            right = quantize(noise_amp * ((rng.random() - 0.5) + (rng.random() - 0.5)), bytes_per_sample)
        pcm += pack_sample(left, bytes_per_sample)
        pcm += pack_sample(right, bytes_per_sample)
    return bytes(pcm)


def sha256_hex(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def build_fixture(name: str, sample_rate: int, bytes_per_sample: int) -> tuple[bytes, dict]:
    """Return (wav file bytes, expected_hashes.json entry for this fixture)."""
    pcm = generate_pcm(sample_rate, bytes_per_sample)
    header = wav_header(sample_rate, CHANNELS, bytes_per_sample, len(pcm))
    wav = header + pcm
    bits = 8 * bytes_per_sample
    entry = {
        "fileName": name,
        "resourcePath": f"app/src/test/resources/exact/{name}",
        "format": {
            "container": "WAV",
            "audioFormat": 1,
            "channels": CHANNELS,
            "sampleRate": sample_rate,
            "bitsPerSample": bits,
            "bytesPerSample": bytes_per_sample,
            "blockAlign": CHANNELS * bytes_per_sample,
            "byteRate": sample_rate * CHANNELS * bytes_per_sample,
            "headerSizeBytes": WAV_HEADER_SIZE,
        },
        "frames": DURATION_SECONDS * sample_rate,
        "durationSeconds": DURATION_SECONDS,
        "dataSizeBytes": len(pcm),
        "fileSizeBytes": len(wav),
        # Raw PCM SHA-256 with the WAV header excluded: hash of the data chunk.
        "pcmSha256": sha256_hex(pcm),
        "fileSha256": sha256_hex(wav),
    }
    return wav, entry


def build_report(entries: dict[str, dict]) -> dict:
    return {
        "schemaVersion": 1,
        "generator": "scripts/generate_exact_fixtures.py",
        "seed": SEED,
        "signal": {
            "durationSeconds": DURATION_SECONDS,
            "channels": CHANNELS,
            "impulseFrame": IMPULSE_FRAME,
            "impulse": "full-scale positive impulse on both channels",
            "sine": {
                "frequencyHz": SINE_HZ,
                "levelDbfs": SINE_DBFS,
                "frameRange": f"1..{SINE_SECONDS}*sampleRate (inclusive)",
                "channels": "identical on L and R",
            },
            "noise": {
                "levelDbfs": NOISE_DBFS,
                "distribution": "TPDF: u1 + u2 with u ~ U(-0.5, 0.5)",
                "frameRange": f"{SINE_SECONDS}*sampleRate+1..{DURATION_SECONDS}*sampleRate-1",
                "channels": "independent draws for L and R",
            },
            "quantization": "round half away from zero, clamp to signed range",
        },
        "fixtures": entries,
    }


def write_outputs(out_dir: Path) -> dict[str, dict]:
    """Generate every fixture plus expected_hashes.json; return the entries."""
    out_dir.mkdir(parents=True, exist_ok=True)
    entries: dict[str, dict] = {}
    for name, sample_rate, bytes_per_sample in FIXTURES:
        wav, entry = build_fixture(name, sample_rate, bytes_per_sample)
        (out_dir / name).write_bytes(wav)
        entries[name] = entry
        print(
            f"wrote {out_dir / name} "
            f"({entry['fileSizeBytes']} bytes, pcm sha256 {entry['pcmSha256']})"
        )
    report = build_report(entries)
    report_path = out_dir / "expected_hashes.json"
    report_path.write_text(json.dumps(report, indent=2, sort_keys=True) + "\n", encoding="utf-8")
    print(f"wrote {report_path}")
    return entries


def check_outputs(out_dir: Path) -> int:
    """Regenerate in memory and compare with on-disk outputs; write nothing."""
    failures = 0
    entries: dict[str, dict] = {}
    for name, sample_rate, bytes_per_sample in FIXTURES:
        wav, entry = build_fixture(name, sample_rate, bytes_per_sample)
        entries[name] = entry
        path = out_dir / name
        if not path.is_file():
            print(f"MISSING {path}")
            failures += 1
            continue
        actual = path.read_bytes()
        if actual == wav and sha256_hex(actual) == entry["fileSha256"]:
            print(f"OK      {path} (file sha256 {entry['fileSha256']})")
        else:
            print(f"MISMATCH {path} (expected file sha256 {entry['fileSha256']})")
            failures += 1
    report_path = out_dir / "expected_hashes.json"
    expected_text = json.dumps(build_report(entries), indent=2, sort_keys=True) + "\n"
    if not report_path.is_file():
        print(f"MISSING {report_path}")
        failures += 1
    elif report_path.read_text(encoding="utf-8") == expected_text:
        print(f"OK      {report_path}")
    else:
        print(f"MISMATCH {report_path}")
        failures += 1
    return 1 if failures else 0


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(
        description="Generate the deterministic Worker 7A exactness WAV fixtures "
        "and expected_hashes.json (seed=42, stdlib only)."
    )
    parser.add_argument(
        "--out-dir",
        type=Path,
        default=DEFAULT_OUT_DIR,
        help="output directory (default: app/src/test/resources/exact under the repo root)",
    )
    parser.add_argument(
        "--check",
        action="store_true",
        help="verify existing outputs against a fresh in-memory regeneration; write nothing",
    )
    args = parser.parse_args(argv)
    if args.check:
        return check_outputs(args.out_dir)
    write_outputs(args.out_dir)
    return 0


if __name__ == "__main__":
    sys.exit(main())
