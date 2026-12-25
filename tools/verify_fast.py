#!/usr/bin/env python3
"""The sound at the USB DAC in 5 to 10 minutes: verify_all_controls.py and the
parts of measure_controls.py whose code changes, with the phone doing all points
in one go instead of one adb call after another.

  exact   what must reach the DAC bit for bit, and what must change it (28 points)
  eq, knobs, character, combo   the DAC's bytes against the maths of the control
  limiter, fades, dac           peaks, fade lengths, the DAC's own volume

    ADB_SERVER_SOCKET=tcp:127.0.0.1:5057 python3 tools/verify_fast.py --serial SERIAL [--group exact,eq,...]

Needs the devDebug build and the DAC. It leaves the settings changed: save the app's
data before and put it back after (it is meant to be run by a script that does).
The rest, when its code has changed, is a run of its own of about ten minutes:
--group reverb,rate,dither,dsd,matrix (every rate from 44.1 to 768 kHz at every depth).
"""
import argparse, hashlib, io, json, os, re, shlex, subprocess, sys, tarfile, tempfile, time
import numpy as np
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import measure_controls as M  # noqa: E402
import verify_all_controls as V  # noqa: E402
from measure_controls import broadcast, decode, LIN, SR, REMOTE_IN, PACKAGE  # noqa: E402

T0 = time.time()
np.seterr(all="ignore")


class FastLab(M.SteadyLab):
    """One adb call a command instead of three and a poll."""
    def send(self, cmd, **extras):
        sh = f"logcat -c; {broadcast(cmd, **extras)} >/dev/null; for i in 1 2 3 4 5 6 7 8 9 10 11 12 13 14 15 16 17 18 19 20 21 22 23 24 25; do r=$(logcat -d -s AUDIO_LAB:I | grep -F 'AUDIO_LAB: {cmd} '); [ -n \"$r\" ] && break; sleep 0.2; done; echo \"$r\""
        for _ in range(4):
            m = re.findall(r"AUDIO_LAB: %s (\{.*\})\s*$" % cmd, self.adb("shell", sh).stdout.decode(errors="replace"), re.M)
            if m: return json.loads(m[-1])
        raise RuntimeError(f"no answer to {cmd}")

    def play_tape(self, lines):
        """Runs a long script on the phone by itself; a frozen link does not disturb it."""
        f = tempfile.mktemp(); open(f, "w").write("rm -f /data/local/tmp/tape.done\n(" + "\n".join(lines) + "\n) >/dev/null 2>&1\necho done > /data/local/tmp/tape.done\n"); secs = sum(float(l.split()[1]) for l in lines if l.startswith("sleep "))
        self.adb("push", f, "/data/local/tmp/tape.sh", timeout=60); os.remove(f)
        self.adb("shell", "rm -f /data/local/tmp/tape.done; setsid nohup sh /data/local/tmp/tape.sh </dev/null >/dev/null 2>&1 & sleep 0.3"); time.sleep(secs)
        for _ in range(int(secs) + 60):
            if b"done" in self.adb("shell", "cat /data/local/tmp/tape.done 2>/dev/null").stdout: return
            time.sleep(2)
        raise RuntimeError("the script on the phone did not end")

    def push_new(self, work, names):
        have = dict(reversed(l.split()) for l in self.adb("shell", f"cd {REMOTE_IN} && md5sum * 2>/dev/null").stdout.decode().splitlines() if len(l.split()) == 2)
        new = [n for n in names if have.get(n) != hashlib.md5(open(f"{work}/{n}", "rb").read()).hexdigest()]
        if new:
            subprocess.run(["tar", "czf", f"{work}/in.tgz", "-C", work, *new], check=True)
            self.adb("push", f"{work}/in.tgz", "/data/local/tmp/lab_in.tgz", timeout=400)
            self.adb("shell", f"cd {REMOTE_IN} && tar xzf /data/local/tmp/lab_in.tgz; rm /data/local/tmp/lab_in.tgz", timeout=-1)
        print(f"songs: {len(new)} new, {len(names) - len(new)} already there ({time.time() - T0:.0f} s)", flush=True)


class FastBench(M.Bench):
    def flush(s, again=True):
        todo, s.queue = s.queue, []
        for src in dict.fromkeys(c[1]["src"] for c in todo):
            part = [c for c in todo if c[1]["src"] == src]; s.play(src); redo = []
            for start in range(0, len(part), 45):
                chunk = part[start:start + 45]; sh = [f"run-as {PACKAGE} sh -c 'rm -f files/lab/cap_q*'"]
                for i, (_, _, st) in enumerate(chunk):
                    sh += [broadcast("set", json=json.dumps(st)), "sleep 0.6", broadcast("capture", bytes=1 << 24, waitMs=700, tag=f"q{i}"), "sleep 0.8"]
                s.lab.adb("shell", "(" + "; ".join(sh + ["sleep 0.4"]) + ") >/dev/null 2>&1", timeout=-1)
                t = s.fetch(); got = {m.name: t.extractfile(m).read() for m in t.getmembers()}
                for i, c in enumerate(chunk):
                    if f"cap_q{i}.bin" not in got: ok, d = False, "no capture"
                    else:
                        meta = json.loads(got[f"cap_q{i}.json"]); w, r = int(meta.get("wireBits") or 0), int(meta.get("rateHz") or 0)
                        ok, d = s._measure(decode(got[f"cap_q{i}.bin"], w) / 2.0 ** (w - 1), w, r, **c[1]) if w in (16, 24, 32) and r else (False, "DAC not running")
                    if not ok and again: redo.append(c); print(f"again: {c[0]}: {d}", flush=True)
                    else: s.row(c[0], ok, d + ("" if again else " (second try)" if ok else " (twice)"))
            if redo: s.queue = redo; s.flush(False)


def g_exact(b, files):
    """verify_all_controls.py's points, all in one script on the phone."""
    flat = dict(eqBands=[[f, 0, 1.0, "PEAK"] for f in (60, 250, 1000, 4000, 12000)], eqFlat=True, playerVolume=1.0, engine="UNIFIED_MASTER", **{"rs.dither": "NONE"})
    bp = dict(engine="PURE_BIT_PERFECT"); band = dict(eqEnabled=True, eqBandAt=[1000, 6])
    P = [(f"Hybrid, nothing on, {n}{x}", n, x, "exact", {}) for n, x in (("w16_44", ".wav"), ("w24_44", ".wav"), ("w24_96", ".wav"), ("w32_96", ".wav"), ("w16_44", ".flac"), ("w24_96", ".flac"), ("w16_44", ".m4a"), ("w24_96", ".m4a"))]
    P += [(f"Bit Perfect, {n}{x}", n, x, "exact", bp) for n, x in (("w16_44", ".m4a"), ("w24_96", ".flac"), ("w32_96", ".wav"))]
    P += [(f"Bit Perfect ignores the EQ, {n}{x}", n, x, "exact", {**bp, **band}) for n, x in (("w16_44", ".m4a"), ("w24_96", ".flac"), ("w16_44", ".m4a"))]
    P += [("Dither chosen, nothing on", "w16_44", ".m4a", "exact", {"rs.dither": "TRIANGULAR"})]
    P += [(c, "w16_44", ".m4a", "changed", st) for c, st in (("EQ band +6 dB", band), ("EQ preamp -3 dB", dict(eqEnabled=True, eqPreamp=-3)), ("Tone bass", {"eq.toneEnabled": True, "eq.bassGain": 0.5}), ("Stereo width", {"eq.stereoWidth": 0.5}),
          ("Reverb", {"eq.rev.enabled": True, "eq.rev.mix": 0.3}), ("Compressor", {"eq.comp.enabled": True, "eq.comp.thresholdDb": -60}), ("Sound character", {"mseb.enabled": True, "mseb.value": [0, 5]}),
          ("Software volume 50%", dict(playerVolume=0.5, **{"adv.usbSoftwareVolumeEnabled": True})))]
    P += [("EQ band +6 dB on 24-bit 96 kHz", "w24_96", ".flac", "changed", band), ("Mono", "w16_44", ".wav", "mono", {"eq.monoEnabled": True}), ("Balance full left", "w16_44", ".wav", "left", {"eq.balance": -1.0})]
    P += [("Mid-song: unchanged", "l16_44", ".m4a", "exact", {}), ("Mid-song: EQ switched on", "l16_44", None, "changed", band), ("Mid-song: EQ off again, still 24 bit", "l16_44", None, "exact24", dict(eqFlat=True, eqEnabled=False)),
          ("The next song starts at its own depth", "w16_44", ".wav", "exact", {})]
    sh = [f"run-as {PACKAGE} sh -c 'mkdir -p files/lab; rm -f files/lab/cap_q*'"]
    for i, (_, n, x, _, st) in enumerate(P):
        sh += [broadcast("set", json=json.dumps(st if x is None else {**flat, **st})), "sleep 0.3"]
        if x is not None: sh += [broadcast("play", uri=f"file://{REMOTE_IN}/{n}{x}", posMs=500), "sleep 1.9" if n == "l16_44" or i == len(P) - 1 else "sleep 1.1"]
        else: sh += ["sleep 1.2"]
        sh += [broadcast("capture", bytes=1 << 24, waitMs=700, tag=f"q{i}"), "sleep 0.85"]
    b.lab.play_tape(sh + ["sleep 0.4"]); print(f"(recorded {time.time() - T0:.0f} s)", flush=True)
    t = b.fetch(); got = {m.name: t.extractfile(m).read() for m in t.getmembers()}; print(f"(here {time.time() - T0:.0f} s)", flush=True)
    for i, (name, n, x, want, _) in enumerate(P):
        meta = json.loads(got.get(f"cap_q{i}.json", b"{}")); w, r = int(meta.get("wireBits") or 0), int(meta.get("rateHz") or 0); bits, rate, src = files[n]
        if w not in (16, 24, 32) or not got.get(f"cap_q{i}.bin"): b.row(name, False, f"no recording {meta}"); continue
        cap = V.decode(got[f"cap_q{i}.bin"], w); exp = src << (w - bits) if w >= bits else src >> (bits - w); off = V.align(exp, cap); d = f"file {bits}-bit {rate} Hz -> DAC {w}-bit {r} Hz"
        if want.startswith("exact"):
            a = max(0, -off) if off is not None else 0; m = min(len(cap), len(exp) - off) - a if off is not None else 0
            same = off is not None and m > rate // 4 and np.array_equal(cap[a:a + m], exp[a + off:a + off + m]); ok = same and r == rate and w == (24 if want == "exact24" else bits)
            if same: d += f", {m} frames bit-identical"
            else:  # what is different: a level, a fade, another song, or single samples?
                y, z = cap / 2.0 ** (w - 1), src / 2.0 ** (bits - 1); o = M.locate(z, y); e = z[(np.arange(len(y)) + o) % len(z)]; g = (y * e).sum() / max((e * e).sum(), 1e-20); q = y - g * e
                d += f", NOT identical: level {M.DB(abs(g)):+.3f} dB, rest {M.DB(np.sqrt((q ** 2).mean()) / max(np.sqrt((e ** 2).mean()), 1e-12)):.1f} dB, equal samples {np.mean(np.abs(y - e) < 2.0 ** -(w - 1)):.1%}, meta {json.dumps(meta)[:300]}"
        else:
            ok = off is None and w == max(24, bits)
            if want == "mono": ok = ok and np.max(np.abs(cap[:, 0] - cap[:, 1])) <= 2
            if want == "left": l, q = (np.sqrt(np.mean(cap[:, k] ** 2.0)) for k in (0, 1)); ok = ok and l > 4 * max(q, 1e-9); d += f", L/R {l:.0f}/{q:.0f}"
            d += ", sound changed" if off is None else ", sound NOT changed"
        b.row(name, ok, d)


class Tape(FastBench):
    """Runs a group of measure_controls.py twice: first it only writes down what the phone has to do and
    how long to wait, then the phone does all of it by itself, and the second time the group gets the recordings."""
    REC = 1.2  # seconds of noise are enough where 1.9 were taken
    hold = 2.  # until the DAC plays the new format; making DSD256 takes longer to begin

    def __init__(s, bench):
        s.b, s.f, s.res, s.cur, s.skip, s.queue, s.pending = bench, bench.f, bench.res, None, set(), [], {}
        s.lab, s.real, s.sh, s.n, s.got, s.at = s, bench.lab, [], 0, None, 0

    # what a group says to the phone
    def set(s, **k):
        if s.got is None: s.sh.append(broadcast("set", json=json.dumps(k)))
    def send(s, cmd, **k):
        if s.got is None: s.sh.append(broadcast(cmd, **k))
        return {}
    def wait(s, secs):
        if s.got is None: s.sh.append(f"sleep {secs:.2f}")
    def play(s, name, pos=500, uris=None):
        burst = name == "burst"
        s.send("play", posMs=0 if burst else pos, loop=uris is None, uri=f"file://{REMOTE_IN}/{name}.wav"); s.wait(.35 if burst else s.hold); s.cur = name
    def grab(s, secs=1.9, raw=False):
        burst = s.cur == "burst"; secs = 5.6 if burst else s.REC if secs == 1.9 else secs
        if burst: s.cur = None  # each one from the start of the song: one burst, and its tail
        i, s.at = s.at, s.at + 1
        if s.got is None:
            s.sh += [broadcast("capture", bytes=1 << 25, waitMs=int(secs * 1000), tag=f"q{i}"), f"sleep {secs + .2:.2f}"]
            y = np.resize(s.f["burst" if burst else "noise"], (int(SR * secs), 2)); return (b"\0" * 4096 if raw else y), 24, SR, {}
        meta = json.loads(s.got[f"cap_q{i}.json"]); w, r = int(meta.get("wireBits") or 0), int(meta.get("rateHz") or 0); d = s.got[f"cap_q{i}.bin"]
        return (d if raw else decode(d, w) / 2.0 ** (w - 1)), w, r, meta
    def row(s, name, ok, detail):
        if s.got is not None: s.b.row(name, ok, detail)
    def expect(s, *a, **k):
        if s.got is not None: s.b.expect(*a, **k)
    def flush(s, again=True): pass

    def run(s, group):
        sleep, M.time = M.time, type("T", (), {"sleep": staticmethod(s.wait), "time": staticmethod(time.time), "strftime": staticmethod(time.strftime)})
        try:
            s.hold = 4.5 if group is M.g_dsd else 2.; group(s); sh = [f"run-as {PACKAGE} sh -c 'rm -f files/lab/cap_q*'"] + s.sh + ["sleep 0.4"]
            M.time = sleep; s.real.play_tape(sh); M.time = type("T", (), {"sleep": staticmethod(s.wait), "time": staticmethod(time.time), "strftime": staticmethod(time.strftime)}); print(f"(recorded {time.time() - T0:.0f} s)", flush=True)
            t = s.b.fetch(); got = {m.name: t.extractfile(m).read() for m in t.getmembers()}; print(f"(here {time.time() - T0:.0f} s)", flush=True)
            s.got, s.at, s.cur = got, 0, None; group(s)
        finally: M.time = sleep
        s.b.cur = None; s.b.flush()


def make_files(work, rest=False):
    """The songs of measure_controls.py, only as long as they are needed."""
    r = np.random.default_rng(7); n = lambda s, db=-60: r.standard_normal((int(SR * s), 2)) * LIN(db); t = np.arange(SR * 16) / SR; one = lambda f, db, s=16: np.stack([LIN(db) * np.sin(2 * np.pi * f * t[:SR * s])] * 2, 1); w = lambda k, x, bits=24: (k, M.write_wav(f"{work}/{k}.wav", x, SR, bits))
    out = dict([w("noise", n(12)), w("noise16", n(8), 16), w("bass25", one(25, -6, 8)), w("toneA", one(1000, -50)), w("toneB", one(1000, -50)), w("partA", n(6)), w("partB", n(5))])
    if rest:
        out["noise96"] = M.write_wav(f"{work}/noise96.wav", r.standard_normal((96000 * 6, 2)) * LIN(-60), 96000); out["noise48"] = M.write_wav(f"{work}/noise48.wav", r.standard_normal((48000 * 6, 2)) * LIN(-60), 48000)
        b = np.zeros((SR * 12, 2)); g = int(SR * .005); b[int(SR * 1.8):int(SR * 1.8) + g] = r.standard_normal((g, 2)) * LIN(-34); out["burst"] = M.write_wav(f"{work}/burst.wav", b, SR)
    return out


def thin(g):
    """Every band, shape and knob once, with the other sign or width for the next: half the points, the same formulas."""
    def run(b):
        q = len(b.queue); g(b); new = b.queue[q:]; keep, seen = [], {}
        for c in new:
            k = re.sub(r"[+-]?\d+(\.\d+)? dB|Q[\d.]+| at -?\d+", "", c[0]); i = seen.get(k, 0); seen[k] = i + 1
            keep.append((c, k, i))
        order = {k: j for j, k in enumerate(seen)}
        b.queue[q:] = [c for c, k, i in keep if seen[k] != 2 or i == order[k] % 2]
    return run


if __name__ == "__main__":
    ap = argparse.ArgumentParser(); ap.add_argument("--serial", required=True); ap.add_argument("--group", default="exact,eq,knobs,character,combo,limiter,fades,dac"); ap.add_argument("--full", action="store_true", help="also the second sign of every band and shape"); a = ap.parse_args()
    lab = FastLab(a.serial); work = tempfile.mkdtemp(prefix="appix_fast_"); lab.adb("shell", "mkdir", "-p", REMOTE_IN)
    pick = a.group.split(","); files, exact = make_files(work, any(g in pick for g in ("reverb", "rate"))), V.make_files(work); names = [f"{n}.wav" for n in files] + [n + x for n in ("w16_44", "w24_44", "w24_96", "w32_96", "l16_44") for x in (".wav", ".flac", ".m4a") if os.path.exists(f"{work}/{n}{x}") and not (n == "l16_44" and x != ".m4a")]
    lab.push_new(work, names); b = FastBench(lab, files)
    lab.set(**{"usb.sampleFormat": "AUTO", "usb.sampleRateHz": 0, "usb.noHeadroomGain": False, "usb.noDvc": False, "usb.noEquTone": False}); b.base(); b.play("noise")
    for _ in range(4):
        if (lab.send("status").get("usb") or {}).get("active"): break
        b.play("noise"); time.sleep(1)
    else: sys.exit("The app is not driving the DAC (permission, or unplugged)")
    if "exact" in pick: print("--- exact"); g_exact(b, exact); b.cur = None
    T = (lambda g: g) if a.full else thin
    maths = [g for g in ("eq", "knobs", "character", "combo") if g in pick]
    if maths:
        print(f"--- {', '.join(maths)} ({time.time() - T0:.0f} s)", flush=True); b.base()
        for g in maths: T(M.GROUPS[g])(b)
        print(f"{len(b.queue)} points", flush=True); b.flush()
    for g in ("limiter", "fades", "dac"):
        if g in pick:
            print(f"--- {g} ({time.time() - T0:.0f} s)", flush=True)
            try: M.GROUPS[g](b); b.flush()
            except Exception as e: b.row(f"group {g}", False, f"stopped early: {type(e).__name__} {e}")
    for g in ("reverb", "rate", "dither", "dsd", "matrix"):
        if g in pick:
            print(f"--- {g} ({time.time() - T0:.0f} s)", flush=True)
            try: M.g_matrix(b) if g == "matrix" else Tape(b).run(M.GROUPS[g])
            except Exception as e: b.row(f"group {g}", False, f"stopped early: {type(e).__name__} {e}"); M.traceback.print_exc(limit=4)
    lab.send("pause"); print(f"{sum(o for _, o, _ in b.res)}/{len(b.res)} passed in {(time.time() - T0) / 60:.1f} minutes")
    subprocess.run(["rm", "-r", work])
