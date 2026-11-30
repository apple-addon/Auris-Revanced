#!/usr/bin/env python3
"""Verify ARM64 ELF packaging without loading target binaries on the host.

The parser below is intentionally stdlib-only: the default python3 in this
environment has no pyelftools, and Gradle must not install one or depend on a
hardcoded virtualenv. APK alignment uses the SDK's zipalign when present.
"""

from __future__ import annotations

import argparse
import hashlib
import json
import os
import re
import struct
import subprocess
import sys
import zipfile
from pathlib import Path


SO_NAME_RE = re.compile(r"^lib[A-Za-z0-9_.-]+\.so$")
SCRIPT_PROJECT_ROOT = Path(__file__).resolve().parents[1]
SYSTEM_LIBRARIES = {
    "libEGL.so",
    "libGLESv2.so",
    "libGLESv3.so",
    "libOpenMAXAL.so",
    "libOpenSLES.so",
    "libamidi.so",
    "libandroid.so",
    "libaaudio.so",
    "libbinder_ndk.so",
    "libcamera2ndk.so",
    "libc.so",
    "libc++_shared.so",
    "libdl.so",
    "libjnigraphics.so",
    "liblog.so",
    "libm.so",
    "libmediandk.so",
    "libnativewindow.so",
    "libneuralnetworks.so",
    "libsync.so",
    "libvulkan.so",
    "libz.so",
}
FIRST_PARTY_LIBRARIES = frozenset({
    "libauris_native_bridge.so",
    "libauris_native_outputs.so",
    "libbitchord_analysis.so",
    "libbitchord_dsd.so",
    "libbitchord_dst.so",
    "libbitchord_jamesdsp.so",
    "libdecent_usb_audio.so",
})
ELF_MACHINES = {183: "EM_AARCH64", 40: "EM_ARM", 62: "EM_X86_64", 3: "EM_386", 243: "EM_RISCV"}


def _u16(data: bytes, offset: int) -> int:
    return struct.unpack_from("<H", data, offset)[0]


def _u32(data: bytes, offset: int) -> int:
    return struct.unpack_from("<I", data, offset)[0]


def _cstring(data: bytes, offset: int) -> str:
    end = data.find(b"\x00", offset)
    if end < 0:
        raise ValueError("unterminated ELF string")
    return data[offset:end].decode("utf-8", errors="replace")


def _program_headers(data: bytes) -> tuple[int, list[tuple[int, int, int, int, int, int]]]:
    if len(data) < 64 or data[:4] != b"\x7fELF":
        raise ValueError("not an ELF file")
    elf_class = data[4]
    if data[5] != 1:
        raise ValueError("only little-endian ELF is supported")
    if elf_class == 2:
        fields = struct.unpack_from("<HHIQQQIHHHHHH", data, 16)
        machine, phoff, phentsize, phnum = fields[1], fields[4], fields[8], fields[9]
        fmt = "<IIQQQQQQ"
    elif elf_class == 1:
        fields = struct.unpack_from("<HHIIIIIHHHHHH", data, 16)
        machine, phoff, phentsize, phnum = fields[1], fields[4], fields[8], fields[9]
        fmt = "<IIIIIIII"
    else:
        raise ValueError(f"unsupported ELF class {elf_class}")
    headers = []
    for index in range(phnum):
        raw = struct.unpack_from(fmt, data, phoff + index * phentsize)
        if elf_class == 2:
            p_type, p_flags, p_offset, p_vaddr, _p_paddr, p_filesz, _p_memsz, p_align = raw
        else:
            p_type, p_offset, p_vaddr, _p_paddr, p_filesz, _p_memsz, p_flags, p_align = raw
        headers.append((p_type, p_flags, p_offset, p_vaddr, p_filesz, p_align))
    return machine, headers


def _vaddr_to_offset(headers: list[tuple[int, int, int, int, int, int]], vaddr: int) -> int | None:
    for p_type, _flags, p_offset, p_vaddr, p_filesz, _align in headers:
        if p_type == 1 and p_vaddr <= vaddr < p_vaddr + p_filesz:
            return p_offset + (vaddr - p_vaddr)
    return None


def _dynamic(data: bytes, machine: int, headers: list[tuple[int, int, int, int, int, int]]) -> dict:
    dynamic = next((h for h in headers if h[0] == 2), None)
    if dynamic is None:
        return {"needed": [], "soname": None, "bind_now": False, "flags_now": False}
    _type, _flags, offset, _vaddr, size, _align = dynamic
    elf64 = len(data) >= 64 and data[4] == 2
    fmt = "<qQ" if elf64 else "<iI"
    tags: list[tuple[int, int]] = []
    for pos in range(offset, offset + size, 16 if elf64 else 8):
        tag, value = struct.unpack_from(fmt, data, pos)
        if tag == 0:
            break
        tags.append((tag, value))
    strtab = next((v for t, v in tags if t == 5), None)
    strsz = next((v for t, v in tags if t == 10), 0)
    strings = b""
    if strtab is not None:
        str_offset = _vaddr_to_offset(headers, strtab)
        if str_offset is None and strtab < len(data):
            str_offset = strtab
        if str_offset is not None:
            strings = data[str_offset:str_offset + strsz]
    needed = [_cstring(strings, value) for t, value in tags if t == 1 and value < len(strings)]
    soname_value = next((v for t, v in tags if t == 14), None)
    soname = _cstring(strings, soname_value) if soname_value is not None and soname_value < len(strings) else None
    bind_now = any(t == 24 for t, _ in tags)
    flags = next((v for t, v in tags if t == 30), 0)
    flags1 = next((v for t, v in tags if t == 0x6FFFFFFB), 0)
    return {
        "needed": needed,
        "soname": soname,
        "bind_now": bind_now or bool(flags & 0x8) or bool(flags1 & 0x1),
        "flags_now": bool(flags1 & 0x1),
    }


def audit_elf(
    name: str,
    stream,
    packaged_names: set[str],
    *,
    ownership: str,
    provenance_status: str = "not_recorded",
) -> dict:
    digest = hashlib.sha256()
    data = bytearray()
    while chunk := stream.read(1024 * 1024):
        digest.update(chunk)
        data.extend(chunk)
    blob = bytes(data)
    machine, headers = _program_headers(blob)
    dynamic = _dynamic(blob, machine, headers)
    loads = [header for header in headers if header[0] == 1]
    needed = dynamic["needed"]
    unresolved = sorted(set(needed) - SYSTEM_LIBRARIES - packaged_names)
    return {
        "name": name,
        "sha256": digest.hexdigest(),
        "size_bytes": len(blob),
        "ownership": ownership,
        "provenance_status": provenance_status,
        "elf_class": 64 if blob[4] == 2 else 32,
        "machine": ELF_MACHINES.get(machine, str(machine)),
        "soname": dynamic["soname"],
        "load_alignments": [hex(header[5]) for header in loads],
        "aligned_16k": bool(loads) and all(header[5] == 0x4000 for header in loads),
        "gnu_relro": any(header[0] == 0x6474E552 for header in headers),
        "bind_now": dynamic["bind_now"],
        "flags_1_now": dynamic["flags_now"],
        "needed": needed,
        "unresolved_needed": unresolved,
        "libstdcpp_needed": "libstdc++.so" in needed,
    }


def classify(name: str) -> str:
    basename = name.rsplit("/", 1)[-1]
    return "first_party_compiled" if basename in FIRST_PARTY_LIBRARIES else "immutable_vendor"



def load_provenance(root: Path) -> tuple[dict[str, dict], dict[str, str]]:
    path = root / "docs/native_audit/provenance.json"
    if not path.is_file():
        return {}, {}
    data = json.loads(path.read_text(encoding="utf-8"))
    renames = dict(data.get("hibyPluginFileNames", {}))
    expected: dict[str, dict] = {}
    for artifact in data.get("artifacts", []):
        if artifact.get("scope") != "app":
            continue
        record_path = artifact["path"]
        if record_path.startswith("app/src/main/assets/Plugins/"):
            old_name = Path(record_path).name
            new_name = renames.get(old_name)
            if new_name is None:
                continue
            abi = Path(record_path).parent.name
            record_path = f"app/src/main/jniLibs/{abi}/{new_name}"
        expected[record_path] = artifact
    return expected, renames


def provenance_status_for(record: dict | None, digest: str, size: int) -> str:
    if record is None:
        return "not_recorded"
    if record.get("sha256") == digest and record.get("sizeBytes") == size:
        return "verified"
    return "mismatch"


def audit_directory(root: Path) -> tuple[list[dict], list[dict], list[str]]:
    failures: list[str] = []
    for path in sorted(root.glob("app/src/main/jniLibs/*/*.so")):
        if not SO_NAME_RE.match(path.name):
            failures.append(f"invalid jniLib filename: {path.relative_to(root)}")
    stale_plugins = sorted(root.glob("app/src/main/assets/Plugins/**/*.so"))
    failures += [f"obsolete writable plugin asset: {path.relative_to(root)}" for path in stale_plugins]

    packaged_names = {path.name for path in root.glob("app/src/main/jniLibs/*/*.so")}
    paths = sorted(root.glob("app/src/main/jniLibs/arm64-v8a/*.so"))
    # Include already-built first-party outputs when they exist, without asking
    # for a clean rebuild: source-only runs simply audit the checked-in prebuilts.
    built_patterns = (
        "app/build/intermediates/merged_native_libs/**/out/lib/arm64-v8a/*.so",
        "app/build/intermediates/stripped_native_libs/**/out/lib/arm64-v8a/*.so",
        "audio/decent-usb-audio-driver/build/intermediates/merged_native_libs/**/out/lib/arm64-v8a/*.so",
    )
    for pattern in built_patterns:
        paths += sorted(
            path for path in root.glob(pattern)
            if path.name in FIRST_PARTY_LIBRARIES and path not in paths
        )

    expected, _renames = load_provenance(root)
    results: list[dict] = []
    for path in paths:
        rel = str(path.relative_to(root))
        with path.open("rb") as stream:
            result = audit_elf(
                rel,
                stream,
                packaged_names,
                ownership=classify(rel),
                provenance_status="pending",
            )
        result["provenance_status"] = provenance_status_for(expected.get(rel), result["sha256"], result["size_bytes"])
        results.append(result)

    provenance: list[dict] = []
    for rel in sorted(expected):
        if not (rel.startswith("app/src/main/jniLibs/arm64-v8a/") or rel.startswith("app/src/main/assets/reference/")):
            continue
        record = expected[rel]
        target = root / rel
        if not target.is_file():
            failures.append(f"provenance artifact missing: {rel}")
            provenance.append({"path": rel, "status": "missing", "expected_sha256": record.get("sha256")})
            continue
        digest = hashlib.sha256(target.read_bytes()).hexdigest()
        status = provenance_status_for(record, digest, target.stat().st_size)
        if status != "verified":
            failures.append(f"provenance {status}: {rel}")
        provenance.append({
            "path": rel,
            "status": status,
            "expected_sha256": record.get("sha256"),
            "actual_sha256": digest,
        })
    return results, provenance, failures


def _axml_length(data: bytes, offset: int, wide: bool) -> tuple[int, int]:
    if wide:
        first = _u16(data, offset)
        if first & 0x8000:
            return ((first & 0x7FFF) << 16) | _u16(data, offset + 2), offset + 4
        return first, offset + 2
    first = data[offset]
    if first & 0x80:
        return ((first & 0x7F) << 8) | data[offset + 1], offset + 2
    return first, offset + 1


def _axml_strings(data: bytes, chunk_offset: int) -> list[str]:
    header_size = _u16(data, chunk_offset + 2)
    string_count = _u32(data, chunk_offset + 8)
    flags = _u32(data, chunk_offset + 16)
    strings_start = _u32(data, chunk_offset + 20)
    utf8 = bool(flags & 0x100)
    strings: list[str] = []
    for index in range(string_count):
        offset = _u32(data, chunk_offset + header_size + index * 4)
        pos = chunk_offset + strings_start + offset
        if utf8:
            _utf16_length, pos = _axml_length(data, pos, wide=False)
            byte_length, pos = _axml_length(data, pos, wide=False)
            strings.append(data[pos:pos + byte_length].decode("utf-8", errors="replace"))
        else:
            char_length, pos = _axml_length(data, pos, wide=True)
            strings.append(data[pos:pos + char_length * 2].decode("utf-16-le", errors="replace"))
    return strings


def merged_manifest_extract_native_libs(apk: zipfile.ZipFile) -> bool | None:
    data = apk.read("AndroidManifest.xml")
    if len(data) < 8 or _u16(data, 0) != 0x0003:
        raise ValueError("APK does not contain a binary XML manifest")
    strings: list[str] = []
    offset = _u16(data, 2)
    while offset + 8 <= len(data):
        chunk_type = _u16(data, offset)
        chunk_size = _u32(data, offset + 4)
        if chunk_size < 8 or offset + chunk_size > len(data):
            break
        if chunk_type == 0x0001:
            strings = _axml_strings(data, offset)
        elif chunk_type == 0x0102 and strings:
            name = strings[_u32(data, offset + 20)]
            if name == "application":
                attribute_start = _u16(data, offset + 24)
                attribute_count = _u16(data, offset + 28)
                attributes = offset + 16 + attribute_start
                for index in range(attribute_count):
                    base = attributes + index * 20
                    namespace = _u32(data, base)
                    attribute_name = strings[_u32(data, base + 4)]
                    data_type = data[base + 15]
                    value = _u32(data, base + 16)
                    ns = strings[namespace] if namespace != 0xFFFFFFFF and namespace < len(strings) else ""
                    if attribute_name == "extractNativeLibs" and ns.endswith("/android"):
                        if data_type == 0x12:
                            return bool(value)
                        raise ValueError("extractNativeLibs is not a boolean resource value")
        offset += chunk_size
    return None


def _version_key(path: Path) -> tuple[int, ...]:
    return tuple(int(part) if part.isdigit() else 0 for part in path.parent.name.split("."))


def find_sdk_tool(project: Path, tool: str, explicit: Path | None = None) -> Path | None:
    if explicit is not None:
        return explicit if explicit.is_file() else None
    roots: list[Path] = []
    local = project / "local.properties"
    if local.is_file():
        for line in local.read_text(encoding="utf-8").splitlines():
            if line.startswith("sdk.dir="):
                roots.append(Path(line.split("=", 1)[1].strip()))
    for variable in ("ANDROID_SDK_ROOT", "ANDROID_HOME"):
        value = os.environ.get(variable)
        if value:
            roots.append(Path(value))
    for root in roots:
        candidates = sorted((root / "build-tools").glob(f"*/{tool}"), key=_version_key) if (root / "build-tools").is_dir() else []
        if candidates:
            return candidates[-1]
    return None


def run_zipalign(project: Path, apk: Path, stored_so: bool, explicit: Path | None) -> tuple[dict, list[str]]:
    tool = find_sdk_tool(project, "zipalign", explicit)
    if tool is None:
        return {"zipalign_4": "unavailable"}, ["zipalign not found under the discovered Android SDK"]
    failures: list[str] = []
    commands = [[str(tool), "-c", "4", str(apk)]]
    if stored_so:
        commands.append([str(tool), "-c", "-P", "16", "4", str(apk)])
    report: dict = {"zipalign": str(tool)}
    for command in commands:
        completed = subprocess.run(command, text=True, capture_output=True, check=False)
        label = "zipalign_4" if "-P" not in command else "zipalign_16k_uncompressed_so"
        report[label] = "pass" if completed.returncode == 0 else "fail"
        if completed.returncode != 0:
            detail = (completed.stderr or completed.stdout).strip()
            failures.append(f"{label} failed: {detail or ' '.join(command)}")
    if not stored_so:
        report["zipalign_16k_uncompressed_so"] = "skipped_no_uncompressed_so"
    return report, failures


def audit_apk(
    project_root: Path,
    path: Path,
    zipalign: Path | None,
) -> tuple[list[dict], list[dict], dict, list[str]]:
    failures: list[str] = []
    with zipfile.ZipFile(path) as apk:
        infos = apk.infolist()
        names = {info.filename for info in infos}
        non_arm64 = sorted(
            name for name in names
            if name.startswith("lib/") and name.endswith(".so") and not name.startswith("lib/arm64-v8a/")
        )
        failures += [f"non-ARM64 native library in APK: {name}" for name in non_arm64]
        stale_plugins = sorted(name for name in names if name.startswith("assets/Plugins/") and name.endswith(".so"))
        failures += [f"obsolete writable plugin asset in APK: {name}" for name in stale_plugins]

        targets = sorted(name for name in names if name.startswith("lib/arm64-v8a/") and name.endswith(".so"))
        for name in targets:
            if not SO_NAME_RE.match(name.rsplit("/", 1)[-1]):
                failures.append(f"invalid APK jniLib filename: {name}")
        packaged_names = {name.rsplit("/", 1)[-1] for name in targets}
        expected, _renames = load_provenance(project_root)
        results: list[dict] = []
        for name in targets:
            source_key = f"app/src/main/jniLibs/arm64-v8a/{name.rsplit('/', 1)[-1]}"
            record = expected.get(source_key)
            with apk.open(name) as stream:
                result = audit_elf(
                    name,
                    stream,
                    packaged_names,
                    ownership=classify(name),
                    provenance_status="pending",
                )
            result["provenance_status"] = provenance_status_for(record, result["sha256"], result["size_bytes"])
            if record is not None and result["provenance_status"] != "verified":
                failures.append(f"APK provenance {result['provenance_status']}: {name}")
            results.append(result)

        for source_key in sorted(expected):
            if not source_key.startswith("app/src/main/jniLibs/arm64-v8a/") or not source_key.endswith(".so"):
                continue
            apk_name = f"lib/arm64-v8a/{Path(source_key).name}"
            if apk_name not in names:
                failures.append(f"expected APK native library missing: {apk_name}")

        provenance: list[dict] = []
        for source_key in sorted(expected):
            if not source_key.startswith("app/src/main/assets/reference/"):
                continue
            record = expected[source_key]
            apk_asset = source_key.removeprefix("app/src/main/")
            if apk_asset not in names:
                failures.append(f"provenance host APK missing from APK: {apk_asset}")
                provenance.append({"path": source_key, "status": "missing", "expected_sha256": record.get("sha256")})
                continue
            host_bytes = apk.read(apk_asset)
            digest = hashlib.sha256(host_bytes).hexdigest()
            status = provenance_status_for(record, digest, len(host_bytes))
            if status != "verified":
                failures.append(f"APK provenance {status}: {apk_asset}")
            provenance.append({
                "path": source_key,
                "apk_entry": apk_asset,
                "status": status,
                "expected_sha256": record.get("sha256"),
                "actual_sha256": digest,
            })

        try:
            extract_native_libs = merged_manifest_extract_native_libs(apk)
        except ValueError as error:
            extract_native_libs = None
            failures.append(f"merged manifest: {error}")
        if extract_native_libs is not True:
            failures.append(f"merged manifest extractNativeLibs={extract_native_libs!r}, expected true")
        stored_so = any(
            info.filename.startswith("lib/arm64-v8a/") and info.filename.endswith(".so") and info.compress_type == zipfile.ZIP_STORED
            for info in infos
        )

    zip_report, zip_failures = run_zipalign(project_root, path, stored_so, zipalign)
    failures += zip_failures
    apk_info = {
        "extract_native_libs": extract_native_libs,
        "stored_arm64_so_entries": stored_so,
        "non_arm64_native_entries": non_arm64,
        "plugin_asset_entries": stale_plugins,
        "zipalign": zip_report,
    }
    return results, provenance, apk_info, failures


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--project", type=Path, help="project root for a source-only audit")
    parser.add_argument("--apk", type=Path, help="packaged APK to audit; combine with --project for provenance")
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--zipalign", type=Path, help="optional explicit zipalign executable")
    args = parser.parse_args()
    if not args.project and not args.apk:
        parser.error("one of --project or --apk is required")

    project_root = args.project.resolve() if args.project else SCRIPT_PROJECT_ROOT
    apk_path = args.apk.resolve() if args.apk else None
    if args.apk and not apk_path.is_file():
        parser.error(f"APK not found: {apk_path}")

    if apk_path is not None:
        results, provenance, apk_info, failures = audit_apk(project_root, apk_path, args.zipalign)
        mode = "apk"
    else:
        results, provenance, failures = audit_directory(project_root)
        apk_info = None
        mode = "source"

    for result in results:
        if result["elf_class"] != 64 or result["machine"] != "EM_AARCH64":
            failures.append(f"{result['name']}: not an ARM64 ELF ({result['elf_class']}-bit {result['machine']})")
        if result["unresolved_needed"]:
            failures.append(f"{result['name']}: unresolved DT_NEEDED={result['unresolved_needed']}")
        if result["libstdcpp_needed"]:
            failures.append(f"{result['name']}: stale libstdc++.so")
        if result["ownership"] == "first_party_compiled":
            for requirement in ("aligned_16k", "gnu_relro", "bind_now"):
                if not result[requirement]:
                    failures.append(f"{result['name']}: first-party {requirement}=false")

    legacy = []
    if mode == "source":
        legacy += [str(path) for path in project_root.glob("app/src/main/jniLibs/*/libpowerampcore.so")]
        legacy += [str(path) for path in project_root.glob("app/src/main/java/com/maxmpz/**/*")]
    else:
        with zipfile.ZipFile(apk_path) as apk:
            legacy += [name for name in apk.namelist() if name.endswith("/libpowerampcore.so") or "/com/maxmpz/" in name]
    failures += [f"legacy payload: {name}" for name in legacy]

    report = {
        "mode": mode,
        "projectRoot": str(project_root),
        "source": str(project_root if mode == "source" else apk_path),
        "arm64_shared_object_count": len(results),
        "results": results,
        "provenance": provenance,
        "apk": apk_info,
        "legacy_payloads": legacy,
        "failures": failures,
    }
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
    print(f"ARM64 shared objects: {len(results)} ({mode})")
    for result in results:
        print(
            f"{result['name']}: {result['ownership']} provenance={result['provenance_status']} "
            f"align={','.join(result['load_alignments'])} RELRO={result['gnu_relro']} NOW={result['bind_now']} "
            f"libstdcpp={result['libstdcpp_needed']} needed={len(result['needed'])} sha256={result['sha256']}"
        )
    for entry in provenance:
        print(f"provenance {entry['status']}: {entry['path']}")
    if apk_info:
        print(f"merged manifest extractNativeLibs={apk_info['extract_native_libs']}")
        print(f"zipalign: {apk_info['zipalign']}")
    if failures:
        print("FAILURES:", file=sys.stderr)
        for failure in failures:
            print(f"- {failure}", file=sys.stderr)
        raise SystemExit(1)
    print("Native packaging verification: PASS")


if __name__ == "__main__":
    main()
