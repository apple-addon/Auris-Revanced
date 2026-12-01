#!/usr/bin/env bash
# Rebuild the exact rebranded JNI host DEX archives from the supplied trees.
set -euo pipefail

ROOT=$(cd "$(dirname "$0")/.." && pwd)
WORK=${1:-/tmp/opencode/reference-host-build}
APKTOOL=${APKTOOL:-/tmp/opencode/tools/apktool.jar}
JAVA_HOME=${JAVA_HOME:-/tmp/opencode/jdk21}
PAWS_TREE=${PAWS_TREE:-/root/apks/paws_auris}
HIBY_TREE=${HIBY_TREE:-/root/apks/hibs_rebranded}
export JAVA_HOME PATH="$JAVA_HOME/bin:$PATH"

rm -rf "$WORK"
mkdir -p "$WORK"
cp -a "$PAWS_TREE" "$WORK/paws"
cp -a "$HIBY_TREE" "$WORK/hiby"
mkdir -p \
  "$WORK/paws/smali/com/auris/bridge" \
  "$WORK/paws/smali/com/maxmpz/audioplayer" \
  "$WORK/hiby/smali_classes3/com/hiby/music/sdk/bridge"
cp "$ROOT/native/reference_hosts/paws/com/auris/bridge/NativeLoader.smali" \
  "$WORK/paws/smali/com/auris/bridge/NativeLoader.smali"
cp "$ROOT/native/reference_hosts/paws/com/auris/bridge/RouteA.smali" \
  "$WORK/paws/smali/com/auris/bridge/RouteA.smali"
# Neutralize the output.cc CcWSServer/Cast runnable; the host only needs the
# native pull context, and the vendor Cast helper is incompatible with this
# app's Play Services.
cp "$ROOT/native/reference_hosts/paws/bk_noop.smali" \
  "$WORK/paws/smali/ׅ/bk.smali"
# Player-core callback handler expects the full core graph; the PCM host drops
# those callbacks instead of dereferencing unbuilt services.
cp "$ROOT/native/reference_hosts/paws/k21_noop.smali" \
  "$WORK/paws/smali/ׅ/k21.smali"
# The built-in plugin metadata XML lives in the app's resources at
# 0x7f140000 (xml/auraudio_builtin_plugins). The vendor constant pointed at its
# own 0x7f160021; retarget it so the classes-only host can register internal
# plugin services.
sed -i 's/const v12, 0x7f160021/const v12, 0x7f140000/' \
  "$WORK/paws/smali/com/auris/audioplayer/plugin/NativePluginManager.smali"
# The Java decoder-opened/ended callbacks need the full player track model
# (s21 -> r21 -> z22). The PCM host has no such track; drop the notifications.
python3 - "$WORK/paws/smali/com/auris/audioplayer/processing/Pipeline2.smali" <<'PYEOF'
import re, sys
p = sys.argv[1]
s = open(p).read()
for sig in ("callbackOnEnded(I)V", "callbackOnDecoderOpened("):
    m = re.search(r'\.method public final ' + re.escape(sig), s)
    if not m:
        continue
    start = m.start()
    end = s.find('.end method', start)
    if end < 0:
        continue
    end += len('.end method')
    sigline = s[m.start():s.find('\n', start)]
    s = s[:start] + sigline + '\n    .locals 0\n\n    return-void\n.end method' + s[end:]
open(p, 'w').write(s)
PYEOF
# Host-only descriptor compatibility shape; not a second DSP or playback path.
cp "$ROOT/native/reference_hosts/paws/com/maxmpz/audioplayer/Sync.smali" \
  "$WORK/paws/smali/com/maxmpz/audioplayer/Sync.smali"
cp "$ROOT/native/reference_hosts/hiby/com/hiby/music/sdk/bridge/NativeLoader.smali" \
  "$WORK/hiby/smali_classes3/com/hiby/music/sdk/bridge/NativeLoader.smali"

java -Xmx3g -jar "$APKTOOL" b -f -j 1 "$WORK/paws" -o "$WORK/paws.apk"
java -Xmx3g -jar "$APKTOOL" b -f -j 1 "$WORK/hiby" -o "$WORK/hiby.apk"

python3 - "$ROOT" "$WORK" <<'PY'
from pathlib import Path
from zipfile import ZipFile, ZIP_DEFLATED
import sys
root, work = map(Path, sys.argv[1:])
for name in ("paws", "hiby"):
    output = root / "app/src/main/assets/reference" / f"{name}_host.apk"
    output.parent.mkdir(parents=True, exist_ok=True)
    with ZipFile(work / f"{name}.apk") as source, ZipFile(output, "w", ZIP_DEFLATED, compresslevel=9) as target:
        for info in source.infolist():
            if info.filename.startswith("classes") and info.filename.endswith(".dex"):
                target.writestr(info.filename, source.read(info.filename))
        target.writestr("AndroidManifest.xml", source.read("AndroidManifest.xml"))
    print(f"{output}: {output.stat().st_size} bytes")
PY
