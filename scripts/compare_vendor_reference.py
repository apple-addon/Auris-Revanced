#!/usr/bin/env python3
"""Compare Profile B/C/D SHA-256 render reports against the bypassed source.

Implements the report-side checks of docs/EXACTNESS.md (branch Exclusive-V2):

  B — single real vendor engine: at least `--min-runs` deterministic renders,
      all run-stable (identical raw-PCM SHA-256), and different from the
      bypassed source hash.
  C — original vendor reference: run-stable and equal to B's hash.
  D — serial cascade: run-stable, distinct from each single-engine render
      (B and C), and no run clips (linear peak <= 1.0).

Report schema (all four JSON files):

  {
    "schemaVersion": 1,
    "profile": "SOURCE" | "B" | "C" | "D",
    "label": "human-readable label",
    "runs": [
      {"index": 1, "pcmSha256": "<64 hex>", "frames": 441000,
       "peak": 0.9941, "rmsDbfs": -0.5}
    ]
  }

The source report may instead carry a top-level "pcmSha256" (or "sha256" /
"sourceSha256") with no runs. "peak" is required on every D run and optional
elsewhere. Hashes are lowercase-normalized 64-char hex.

Exit codes:
  0  all checks passed
  2  usage, IO, or schema error (bad JSON, bad hash, missing runs/peak)
  3  profile B render equals the bypassed source (B must differ)
  4  profile B is not run-stable (fewer than --min-runs runs or hashes differ)
  5  profile C is not run-stable or its hash does not equal profile B's
  6  profile D is not distinct from the single-engine renders (B/C)
  7  profile D is not run-stable
  8  profile D clips (some run has peak > 1.0)

Stdlib only; nothing is executed or written besides stdout.
"""

from __future__ import annotations

import argparse
import json
import re
import sys
from pathlib import Path

EXIT_OK = 0
EXIT_USAGE = 2
EXIT_B_EQUALS_SOURCE = 3
EXIT_B_NOT_STABLE = 4
EXIT_C_NOT_EQUAL_B = 5
EXIT_D_NOT_DISTINCT = 6
EXIT_D_NOT_STABLE = 7
EXIT_D_CLIPPING = 8

SHA256_RE = re.compile(r"^[0-9a-fA-F]{64}$")
SOURCE_HASH_KEYS = ("pcmSha256", "sha256", "sourceSha256")


class SchemaError(Exception):
    """Raised for unreadable or malformed reports; maps to exit code 2."""


class StabilityError(Exception):
    """Raised when a profile's runs are missing or not run-stable.

    Carries the profile-specific exit code (4 for B, 5 for C, 7 for D).
    """

    def __init__(self, exit_code: int, message: str):
        super().__init__(message)
        self.exit_code = exit_code


def normalize_sha256(value: object, where: str) -> str:
    if not isinstance(value, str) or not SHA256_RE.match(value):
        raise SchemaError(f"{where}: expected a 64-char hex SHA-256 string, got {value!r}")
    return value.lower()


def load_json(path: Path) -> dict:
    try:
        text = path.read_text(encoding="utf-8")
    except OSError as error:
        raise SchemaError(f"cannot read {path}: {error}") from error
    try:
        data = json.loads(text)
    except json.JSONDecodeError as error:
        raise SchemaError(f"{path}: invalid JSON: {error}") from error
    if not isinstance(data, dict):
        raise SchemaError(f"{path}: top level must be a JSON object")
    return data


def report_label(path: Path, report: dict) -> str:
    profile = report.get("profile", "?")
    label = report.get("label", path.name)
    return f"{path.name} (profile={profile}, label={label!r})"


def runs_of(path: Path, report: dict) -> list[dict]:
    runs = report.get("runs")
    if not isinstance(runs, list) or not runs:
        raise SchemaError(f"{path}: missing non-empty 'runs' list")
    for index, run in enumerate(runs):
        if not isinstance(run, dict):
            raise SchemaError(f"{path}: runs[{index}] must be an object")
        normalize_sha256(run.get("pcmSha256"), f"{path}: runs[{index}].pcmSha256")
    return runs


def run_hashes(path: Path, report: dict) -> list[str]:
    return [normalize_sha256(run["pcmSha256"], f"{path}: run hash") for run in runs_of(path, report)]


def source_hash(path: Path, report: dict) -> str:
    """Source report hash: top-level key, else a single-run list."""
    for key in SOURCE_HASH_KEYS:
        if key in report:
            return normalize_sha256(report[key], f"{path}: {key}")
    hashes = run_hashes(path, report)
    if len(hashes) == 1:
        return hashes[0]
    raise SchemaError(f"{path}: source report needs a top-level pcmSha256/sha256/sourceSha256 or exactly one run")


def stable_hash(path: Path, report: dict, min_runs: int, stability_exit_code: int) -> tuple[str, list[str]]:
    """Require at least min_runs runs whose raw-PCM SHA-256 values all match."""
    hashes = run_hashes(path, report)
    if len(hashes) < min_runs:
        raise StabilityError(stability_exit_code, f"{path}: {len(hashes)} run(s), need at least --min-runs={min_runs}")
    if len(set(hashes)) != 1:
        raise StabilityError(stability_exit_code, f"{path}: runs are not run-stable: {sorted(set(hashes))}")
    return hashes[0], hashes


def run_peak(path: Path, run: dict, index: int) -> float:
    peak = run.get("peak")
    if not isinstance(peak, (int, float)) or isinstance(peak, bool):
        raise SchemaError(f"{path}: runs[{index}] is missing a numeric 'peak' (required for clipping checks)")
    return float(peak)


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(
        description="Compare Profile B/C/D SHA-256 render reports with the bypassed source "
        "(docs/EXACTNESS.md). Exit codes: 0 ok, 2 usage/schema, 3 B==source, "
        "4 B unstable, 5 C!=B, 6 D not distinct, 7 D unstable, 8 D clips.",
    )
    parser.add_argument("--source", required=True, type=Path, help="bypassed-source PCM SHA-256 report (JSON)")
    parser.add_argument("--b", required=True, type=Path, help="profile B single-engine report (JSON)")
    parser.add_argument("--c", required=True, type=Path, help="profile C original-vendor-reference report (JSON)")
    parser.add_argument("--d", required=True, type=Path, help="profile D serial-cascade report (JSON)")
    parser.add_argument(
        "--min-runs",
        type=int,
        default=2,
        help="minimum renders per profile for run-stability (docs/EXACTNESS.md uses ten; default 2)",
    )
    args = parser.parse_args(argv)
    if args.min_runs < 2:
        parser.error("--min-runs must be >= 2 (run-stability needs at least two runs)")

    try:
        source_report = load_json(args.source)
        b_report = load_json(args.b)
        c_report = load_json(args.c)
        d_report = load_json(args.d)
        src = source_hash(args.source, source_report)
    except SchemaError as error:
        print(f"compare_vendor_reference: schema error: {error}", file=sys.stderr)
        return EXIT_USAGE

    try:
        b_hash, b_hashes = stable_hash(args.b, b_report, args.min_runs, EXIT_B_NOT_STABLE)
    except StabilityError as error:
        print(f"compare_vendor_reference: profile B not run-stable: {error}", file=sys.stderr)
        return error.exit_code
    try:
        c_hash, c_hashes = stable_hash(args.c, c_report, args.min_runs, EXIT_C_NOT_EQUAL_B)
    except StabilityError as error:
        print(f"compare_vendor_reference: profile C not run-stable: {error}", file=sys.stderr)
        return error.exit_code
    try:
        d_hash, d_hashes = stable_hash(args.d, d_report, args.min_runs, EXIT_D_NOT_STABLE)
        d_peaks = [run_peak(args.d, run, i) for i, run in enumerate(runs_of(args.d, d_report))]
    except (StabilityError, SchemaError) as error:
        code = error.exit_code if isinstance(error, StabilityError) else EXIT_USAGE
        print(f"compare_vendor_reference: profile D invalid: {error}", file=sys.stderr)
        return code

    print(f"source sha256 : {src}  ({report_label(args.source, source_report)})")
    print(f"profile B     : {b_hash}  ({len(b_hashes)} stable runs, {report_label(args.b, b_report)})")
    print(f"profile C     : {c_hash}  ({len(c_hashes)} stable runs, {report_label(args.c, c_report)})")
    print(f"profile D     : {d_hash}  ({len(d_hashes)} stable runs, max peak {max(d_peaks):.6f}, "
          f"{report_label(args.d, d_report)})")

    failures: list[tuple[int, str]] = []

    # B must differ from the bypassed source.
    if b_hash == src:
        failures.append((EXIT_B_EQUALS_SOURCE, f"FAIL profile B equals source sha256 {b_hash} (must differ)"))
    else:
        print(f"PASS profile B differs from source ({b_hash} != {src})")

    # C must equal B (Auris single-engine render == original vendor render).
    if c_hash != b_hash:
        failures.append((EXIT_C_NOT_EQUAL_B, f"FAIL profile C {c_hash} != profile B {b_hash}"))
    else:
        print(f"PASS profile C == profile B ({c_hash})")

    # D must be distinct from each single-engine render (B and C).
    if d_hash == b_hash or d_hash == c_hash:
        failures.append((EXIT_D_NOT_DISTINCT, f"FAIL profile D {d_hash} is not distinct from single-engine renders"))
    else:
        print(f"PASS profile D distinct from B and C ({d_hash})")

    # D must not clip in any run.
    if any(peak > 1.0 for peak in d_peaks):
        worst = max(d_peaks)
        failures.append((EXIT_D_CLIPPING, f"FAIL profile D clips: max run peak {worst:.6f} > 1.0"))
    else:
        print(f"PASS profile D no clipping (max run peak {max(d_peaks):.6f} <= 1.0)")

    if failures:
        for code, message in failures:
            print(message)
        print(f"compare_vendor_reference: {len(failures)} check(s) failed")
        return failures[0][0]
    print("compare_vendor_reference: all checks passed")
    return EXIT_OK


if __name__ == "__main__":
    sys.exit(main())
