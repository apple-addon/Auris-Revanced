#!/usr/bin/env python3
"""Measures what the USB DAC receives against the maths of each control.

verify_all_controls.py says "changed / unchanged"; this one says "changed by
exactly the right amount". Needs the devDebug build, a USB DAC and numpy. The
expected output is computed here from the RBJ filter formulas, then subtracted
from the captured bytes: "residual" is what is left, relative to the music.

    python3 tools/measure_controls.py --serial SERIAL [--group eq,knobs,...]
"""
from __future__ import annotations
import signal
import subprocess
import argparse, gzip, hashlib, io, json, os, re, shlex, struct, tarfile, sys, tempfile, time, traceback
import numpy as np
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from verify_all_controls import Lab, decode, REMOTE_IN, PACKAGE, ACTION  # noqa: E402

SR = 44100
LONGS = ("capBytes", "posMs", "bytes", "waitMs")
DB = lambda x: 20 * np.log10(np.maximum(np.abs(x), 1e-12))
LIN = lambda d: 10 ** (d / 20)
GRAPHIC = [31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000]
USER = [-2.8, -2.8, 2.5, 3.6, 4.8, 4.7, 6.0, 6.0, 3.0, 3.0]


class SteadyLab(Lab):
    """The phone's link can freeze for a minute: ask again instead of stopping."""
    def adb(self, *args, timeout=60):
        for attempt in range(12):
            try:
                r = super().adb(*args, timeout=timeout if args[0] == "push" else 150 if timeout == -1 else 20)
                if not (r.returncode and (b"offline" in r.stdout or b"not found" in r.stdout[:60])): return r
            except Exception as e:
                if "Timeout" not in type(e).__name__: raise
            print(f"(link frozen, attempt {attempt + 1})", flush=True); time.sleep(4)
        raise RuntimeError("the phone's link is down")


    def send(self, cmd, **extras):
        """One round trip: the phone itself waits for the receiver's reply."""
        line = broadcast(cmd, **extras)
        out = self.adb("shell", f"logcat -c; {line} >/dev/null; for i in $(seq 60); do r=$(logcat -d -s AUDIO_LAB:I | grep -E 'AUDIO_LAB: ({cmd}|error) ' | tail -1); [ -n \"$r\" ] && break; sleep 0.1; done; echo \"$r\"").stdout.decode(errors="replace")
        m = re.search(r"AUDIO_LAB: (\w+) (\{.*\})\s*$", out.strip())
        if not m or m.group(1) != cmd: raise RuntimeError(f"{cmd}: {out[-300:]}")
        return json.loads(m.group(2))


def broadcast(cmd, **extras):
    parts = ["am", "broadcast", "-a", ACTION, "-p", PACKAGE, "--es", "cmd", cmd]
    for k, v in extras.items():
        parts += ["--ez", k, "true" if v else "false"] if isinstance(v, bool) else ["--el" if k in LONGS else "--ei", k, str(v)] if isinstance(v, int) else ["--es", k, v]
    return " ".join(shlex.quote(x) for x in parts)


def write_wav(path, x, rate, bits=24):
    full = 2 ** (bits - 1) - 1
    i = np.clip(np.round(x * (full + 1)), -full - 1, full).astype("<i4")
    body = i.astype("<i2").tobytes() if bits == 16 else i.view(np.uint8).reshape(-1, 4)[:, :3].tobytes()
    blk = 2 * bits // 8
    with open(path, "wb") as f:
        f.write(b"RIFF" + struct.pack("<I", 36 + len(body)) + b"WAVEfmt " +
                struct.pack("<IHHIIHH", 16, 1, 2, rate, rate * blk, blk, bits) + b"data" + struct.pack("<I", len(body)) + body)
    return i.astype(np.float64) / (full + 1)


def make_files(work):
    r = np.random.default_rng(7)
    out = {}
    n = lambda rate, s, db=-60: r.standard_normal((rate * s, 2)) * LIN(db)
    out["noise"] = write_wav(f"{work}/noise.wav", n(SR, 60), SR)
    out["noise16"] = write_wav(f"{work}/noise16.wav", n(SR, 60), SR, 16)
    out["noise96"] = write_wav(f"{work}/noise96.wav", n(96000, 40), 96000)
    out["noise48"] = write_wav(f"{work}/noise48.wav", n(48000, 40), 48000)
    t = np.arange(SR * 30) / SR
    one = lambda f, db: np.stack([LIN(db) * np.sin(2 * np.pi * f * t)] * 2, 1)
    out["bass25"] = write_wav(f"{work}/bass25.wav", one(25, -6), SR)      # loud but next to inaudible
    out["toneA"] = write_wav(f"{work}/toneA.wav", one(1000, -50), SR)
    out["toneB"] = write_wav(f"{work}/toneB.wav", one(1000, -50), SR)
    long = n(SR, 12)
    out["partA"] = write_wav(f"{work}/partA.wav", long[:SR * 6], SR)
    out["partB"] = write_wav(f"{work}/partB.wav", long[SR * 6:], SR)
    b = np.zeros((SR * 20, 2)); g = int(SR * .005)
    for k in range(4):
        b[SR * 5 * k + SR:SR * 5 * k + SR + g] = r.standard_normal((g, 2)) * LIN(-34)
    out["burst"] = write_wav(f"{work}/burst.wav", b, SR)
    return out


def biquad(shape, f0, g, q, sr):
    """RBJ cookbook; TB/TT are PAWS's tone: signal plus k times a low/high-pass."""
    w0 = 2 * np.pi * f0 / sr; c = np.cos(w0); al = np.sin(w0) / 2 / q; A = 10 ** (g / 40); s = 2 * np.sqrt(A) * al
    if shape == "PEAK": return [1 + al * A, -2 * c, 1 - al * A], [1 + al / A, -2 * c, 1 - al / A]
    if shape == "LOW_SHELF":
        return ([A * ((A + 1) - (A - 1) * c + s), 2 * A * ((A - 1) - (A + 1) * c), A * ((A + 1) - (A - 1) * c - s)],
                [(A + 1) + (A - 1) * c + s, -2 * ((A - 1) + (A + 1) * c), (A + 1) + (A - 1) * c - s])
    if shape == "HIGH_SHELF":
        return ([A * ((A + 1) + (A - 1) * c + s), -2 * A * ((A - 1) + (A + 1) * c), A * ((A + 1) + (A - 1) * c - s)],
                [(A + 1) - (A - 1) * c + s, 2 * ((A - 1) - (A + 1) * c), (A + 1) - (A - 1) * c - s])
    d = [1 + al, -2 * c, 1 - al]
    lp, hp = [(1 - c) / 2, 1 - c, (1 - c) / 2], [(1 + c) / 2, -(1 + c), (1 + c) / 2]
    n = {"LOW_PASS": lp, "TB": lp, "HIGH_PASS": hp, "TT": hp, "BAND_PASS": [al, 0, -al], "NOTCH": [1, -2 * c, 1]}[shape]
    if shape in ("TB", "TT"):
        k = LIN(g) - 1; n = [d[i] + k * n[i] for i in range(3)]
    return n, d


def response(bands, n, sr):
    z = np.exp(-2j * np.pi * np.arange(n // 2 + 1) / n); h = np.ones(n // 2 + 1, complex)
    for (f, g, q, sh) in bands:
        b, a = biquad(sh, f, g, q, sr)
        h *= (b[0] + b[1] * z + b[2] * z * z) / (a[0] + a[1] * z + a[2] * z * z)
    return h


def locate(src, cap):
    """Index in src (looped) matching cap[0], by cross-correlation of the middle second."""
    ch = int(np.argmax(np.mean(cap ** 2, 0)))
    m = min(len(cap), 32768); i0 = (len(cap) - m) // 2; n = len(src)
    c = np.fft.irfft(np.fft.rfft(src[:, ch]) * np.conj(np.fft.rfft(cap[i0:i0 + m, ch], n)), n)
    return (int(np.argmax(np.abs(c))) - i0) % n


class Bench:
    def __init__(s, lab, files):
        s.lab, s.f, s.res, s.cur = lab, files, [], None; s.skip = set(); s.queue = []; s.pending = {}

    def row(s, name, ok, detail):
        s.res.append((name, bool(ok), detail)); print(("PASS " if ok else "FAIL ") + f"{name}: {detail}", flush=True)

    def base(s, **k): s.lab.set(**s.basis(**k))

    def basis(s, **k):
        return ({"engine": "UNIFIED_MASTER", "eqFlat": True, "eqEnabled": False, "eq.toneEnabled": False,
                     "eq.truePeakLimiterEnabled": True, "playerVolume": 1.0, "rs.type": "BYPASS", "rs.targetRateHz": 0,
                     "rs.dither": "NONE", "dvc.enabled": True, "dvc.compensation": False, "dvc.headroomDb": -6.0,
                     "eqs.smoothGains": False, "eqs.bassHz": 90, "eqs.bassQ": 0.8, "eqs.trebleHz": 10000, "eqs.trebleQ": 0.6,
                     "bp.pipeline64Enabled": True, "bp.dsdRemasteringEnabled": False, "bp.followTrackSampleRate": False, "adv.usbGainCompensationEnabled": False, "msebZero": True, **k})

    def play(s, name, pos=500, uris=None):
        k = dict(uri=f"file://{REMOTE_IN}/{name}.wav") if not uris else dict(uris="|".join(f"file://{REMOTE_IN}/{u}.wav" for u in uris))
        s.lab.send("play", posMs=pos, loop=uris is None, **k); s.cur = name; time.sleep(1.6)

    def pull(s, tag):
        import gzip
        for _ in range(5):
            try: return gzip.decompress(s.lab.adb("exec-out", "run-as", PACKAGE, "gzip", "-1", "-c", f"files/lab/cap_{tag}.bin", timeout=-1).stdout)
            except (EOFError, OSError): print("(copy was cut off, again)", flush=True)
        raise RuntimeError("capture could not be copied")

    def grab(s, secs=1.9, raw=False):
        st = s.lab.send("capture", bytes=1 << 24, waitMs=int(secs * 1000), tag="m")
        wire, rate = int(st.get("wireBits") or 0), int(st.get("rateHz") or 0)
        if wire not in (16, 24, 32): raise RuntimeError(f"no DAC stream: {st}")
        d = s.pull("m")
        return (d if raw else decode(d, wire) / 2.0 ** (wire - 1)), wire, rate, st

    def expect(s, name, bands=(), gain=0.0, post=None, limit=-55.0, src="noise", right=None, wire=24, **settings):
        """Queue one case; flush() lets the phone run them all, then compares."""
        if name in s.skip: return
        s.queue.append((name, dict(bands=bands, gain=gain, post=post, limit=limit, src=src, right=right, wire=wire), {**s.pending, **s.basis(**settings)})); s.pending = {}

    def fetch(s):
        """The captures as one archive, checked against the phone's own checksum."""
        q = "/data/local/tmp/appix_q.tgz"; local = tempfile.mktemp()
        want = s.lab.adb("shell", f"run-as {PACKAGE} sh -c 'cd files/lab && tar cf - cap_q*' | gzip -1 > {q}; md5sum {q}").stdout.split()[0].decode()
        for _ in range(5):
            s.lab.adb("pull", q, local, timeout=-1); d = open(local, "rb").read() if os.path.exists(local) else b""
            if hashlib.md5(d).hexdigest() == want: return tarfile.open(fileobj=io.BytesIO(d))
            print("(copy was cut off, again)", flush=True)
        raise RuntimeError("captures could not be copied")

    def later(s, **k): s.pending.update(k)

    def flush(s, again=True):
        todo, s.queue = s.queue, []
        for src in dict.fromkeys(c[1]["src"] for c in todo):
            part = [c for c in todo if c[1]["src"] == src]; s.play(src); redo = []
            for start in range(0, len(part), 16):
                chunk = part[start:start + 16]; sh = ["run-as %s sh -c 'rm -f files/lab/cap_q*'" % PACKAGE]
                for i, (_, _, st) in enumerate(chunk):
                    sh += [broadcast("set", json=json.dumps(st)), "sleep 0.7", broadcast("capture", bytes=1 << 24, waitMs=1000, tag=f"q{i}"), "sleep 1.25"]
                sh += ["sleep 0.5"]
                s.lab.adb("shell", "(" + "; ".join(sh) + ") >/dev/null 2>&1", timeout=-1)
                t = s.fetch()
                got = {m.name: t.extractfile(m).read() for m in t.getmembers()}
                for i, c in enumerate(chunk):
                    if f"cap_q{i}.bin" not in got: ok, d = False, "no capture"
                    else:
                        meta = json.loads(got[f"cap_q{i}.json"]); w, r = int(meta.get("wireBits") or 0), int(meta.get("rateHz") or 0)
                        ok, d = s._measure(decode(got[f"cap_q{i}.bin"], w) / 2.0 ** (w - 1), w, r, **c[1]) if w in (16, 24, 32) and r else (False, "DAC not running")
                    if not ok and again: redo.append(c); print(f"again: {c[0]}: {d}", flush=True)
                    else: s.row(c[0], ok, d + ("" if again else " (second try)" if ok else " (twice)"))
            if redo: s.queue = redo; s.flush(False)

    def _measure(s, y, w, rate, bands, gain, post, limit, src, right, wire):
        if rate != SR: return False, f"unexpected rate {rate}"
        x = s.f[src]; warm = SR; off = locate(x, y)
        # Compute a little more than was captured, then line it up with the capture.
        pad_ = 400; idx = (np.arange(-warm - pad_, len(y) + pad_) + off) % len(x); n = len(idx); X = np.fft.rfft(x[idx], axis=0)
        X[:, 0] *= response(bands, n, rate); X[:, 1] *= response(bands if right is None else right, n, rate)
        e = np.fft.irfft(X, n, axis=0) * LIN(gain)
        if post: e = post(e)
        e = e[warm:]; ch = int(np.argmax(np.mean(y ** 2, 0))); m = len(y) - 800; k = np.fft.irfft(np.fft.rfft(y[:m, ch], 2 * len(e)).conj() * np.fft.rfft(e[:, ch], 2 * len(e)))[:2 * pad_ + 1]
        e = e[int(np.argmax(k)):][:len(y)]; y = y[:len(e)]; trim = 600
        best = (DB(np.sqrt(np.mean((y - e)[:-trim] ** 2)) / max(np.sqrt(np.mean(e[:-trim] ** 2)), 1e-12)), e)
        r, e = best
        lv = lambda v: "/".join(f"{DB(np.sqrt(np.mean(v[:, c] ** 2))) + 60:+.2f}" for c in (0, 1))
        return bool(r < limit and w == wire), (f"level L/R {lv(y)} dB, expected {lv(e)} dB, residual {r:.1f} dB, {w}-bit")


def pad(r): return r + [[f, 0, 1.0, "PEAK"] for f in (100, 400, 2500, 9000)][:max(0, 5 - len(r))]
def bandrow(gains, q=1.0): return [[f, g, q, "PEAK"] for f, g in zip(GRAPHIC, gains)]
def tup(rows): return [tuple(r) for r in rows if abs(r[1]) > 1e-5 or r[3] not in ("PEAK", "LOW_SHELF", "HIGH_SHELF")]


def g_eq(b):
    for i, f in enumerate(GRAPHIC):
        for g in (12, -12):
            v = [0] * 10; v[i] = g; b.expect(f"EQ {f} Hz {g:+d} dB", tup(bandrow(v)), eqEnabled=True, eqBands=bandrow(v))
    b.expect("Your EQ curve, preamp +4.1", tup(bandrow(USER)), 4.1, eqEnabled=True, eqBands=bandrow(USER), eqPreamp=4.1)
    for p in (-12, -3, 6, 12): b.expect(f"Preamp {p:+d} dB", (), p, eqEnabled=True, eqPreamp=p)
    for sh, g in (("PEAK", 7), ("LOW_SHELF", 8), ("HIGH_SHELF", -8), ("LOW_PASS", 0), ("HIGH_PASS", 0), ("NOTCH", 0), ("BAND_PASS", 0)):
        for q in (0.5, 3.0):
            r = [[900, g, q, sh]]; b.expect(f"Parametric {sh} Q{q}", tup(r), eqEnabled=True, eqBands=pad(r))
    L, R = [[300, 6, 1.0, "PEAK"]], [[5000, -9, 2.0, "PEAK"]]
    b.expect("Left and right curves separate", tup(L), right=tup(R), eqEnabled=True, eqBandsL=pad(L), eqBandsR=pad(R))


TB = lambda v, f=90, q=.8: [(f, 22.5 * v, q, "TB")]
TT = lambda v, f=10000, q=.6: [(f, 15 * v, q, "TT")]
bal = lambda v: lambda e: e * np.array([1 - max(v, 0), 1 + min(v, 0)])
def wid(v):
    def f(e):
        m, d = (e[:, 0] + e[:, 1]) / 2, (e[:, 0] - e[:, 1]) / 2 * (1 + v); return np.stack([m + d, m - d], 1)
    return f
mono = lambda e: np.repeat(e.mean(1, keepdims=True), 2, 1)
VOL = lambda v: -62 * (1 - v ** .75)


def comp(th, ratio, att, rel, knee, mk):
    def f(e):
        c = lambda ms: 1 - np.exp(-1 / (ms / 1000 * SR)); a, rr = c(att), c(rel); env = 0.; g = 0.; pk = np.abs(e).max(1); out = np.empty(len(e))
        import math
        for i, p in enumerate(pk):
            env += (p - env) * (a if p > env else rr); o = 20 * math.log10(max(env, 1e-12)) - th
            red = o * (1 - 1 / ratio) if o > knee / 2 else ((o + knee / 2) ** 2 / 2 / knee * (1 - 1 / ratio) if o > -knee / 2 else 0)
            t = mk - red; g += (t - g) * (a if t < g else rr); out[i] = g
        return e * LIN(out)[:, None]
    return f


def g_knobs(b):
    on = {"eq.toneEnabled": True}
    for v in (.1, .25, .5, .75, 1.0):
        b.expect(f"Bass knob {v:.0%}", TB(v), **on, **{"eq.bassGain": v})
        b.expect(f"Treble knob {v:.0%}", TT(v), **on, **{"eq.trebleGain": v})
    b.expect("Bass 50% at 200 Hz Q1.5", TB(.5, 200, 1.5), **on, **{"eq.bassGain": .5, "eqs.bassHz": 200, "eqs.bassQ": 1.5})
    b.expect("Treble 50% at 6 kHz Q1.2", TT(.5, 6000, 1.2), **on, **{"eq.trebleGain": .5, "eqs.trebleHz": 6000, "eqs.trebleQ": 1.2})
    for v in (-1.0, -.5, .25, 1.0): b.expect(f"Balance {v:+.2f}", post=bal(v), **{"eq.balance": v})
    for v in (.25, .5, 1.0): b.expect(f"Stereo width {v:.0%}", post=wid(v), **{"eq.stereoWidth": v})
    b.expect("Mono", post=mono, **{"eq.monoEnabled": True})
    for v in (.9, .7, .5, .25, .1): b.expect(f"Volume {v:.0%}", gain=VOL(v), limit=-35 if v < .3 else -50, playerVolume=v, **{"adv.usbSoftwareVolumeEnabled": True})
    for k in ((-60, 2, 10, 120, 6, 0), (-58, 8, 10, 120, 6, 6), (-60, 4, 1, 300, 0.5, 0)):
        b.expect(f"Compressor th{k[0]} {k[1]}:1 att{k[2]} rel{k[3]} knee{k[4]} makeup{k[5]}", post=comp(*k), limit=-40,
                 **{"eq.comp.enabled": True, "eq.comp.thresholdDb": k[0], "eq.comp.ratio": k[1], "eq.comp.attackMs": k[2],
                    "eq.comp.releaseMs": k[3], "eq.comp.kneeDb": k[4], "eq.comp.makeupDb": k[5]})


def g_character(b):
    P = lambda f, g, q: (f, g, q, "PEAK")
    defs = [lambda v: [(220, 6 * v, .7, "LOW_SHELF"), (3500, -6 * v, .7, "HIGH_SHELF")], lambda v: [P(42, 6 * v, .7)], lambda v: [P(95, 5 * v, .9)],
            lambda v: [P(240, 4.5 * v, .9)], lambda v: [P(1100, 4 * v, 1.1)], lambda v: [P(3000, 4 * v, 1.1)], lambda v: [P(5600, 3.5 * v, 1.4)],
            lambda v: [P(8600, 3.5 * v, 1.4)], None, lambda v: [(13000, 6 * v, .7, "HIGH_SHELF")]]
    for i, d in enumerate(defs):
        if d:
            for v in (100, -50):
                b.expect(f"Sound Character knob {i} at {v}", d(v / 100), **{"mseb.enabled": True, "mseb.value": [i, v]})

    def transients(v, rate=SR):
        """The knob's own rule, worked out here: louder (or softer) while the fast level is above the slow one."""
        k = 1 if os.environ.get("OLD_TRANSIENTS") else 48000 / rate; af, as_ = 1 - .954 ** k, 1 - .9979 ** k
        def run(e):
            env = np.abs(e).max(1); f = s = 0.; g = np.empty(len(env))
            for i, x in enumerate(env.tolist()):
                f += (x - f) * af; s += (x - s) * as_; g[i] = min(4., max(.2, 1 + v * min(1., max(0., f - s)) * 30))
            return e * g[:, None]
        return run
    for v in (100, 50, -50, -100):
        b.expect(f"Sound Character knob 8 (transients) at {v}", post=transients(v / 100), **{"mseb.enabled": True, "mseb.value": [8, v]})


def g_combo(b):
    eqs = dict(eqEnabled=True, eqBands=bandrow(USER)); c = tup(bandrow(USER)); on = {"eq.toneEnabled": True}
    b.expect("EQ + bass 40% + treble 30%", c + TB(.4) + TT(.3), 4.1, **eqs, eqPreamp=4.1, **on, **{"eq.bassGain": .4, "eq.trebleGain": .3})
    b.expect("EQ + tone + width 30% + balance -0.4 + volume 60%", c + TB(.4), 4.1 + VOL(.6), post=lambda e: bal(-.4)(wid(.3)(e)), limit=-50,
             **eqs, eqPreamp=4.1, playerVolume=.6, **on, **{"eq.bassGain": .4, "eq.stereoWidth": .3, "eq.balance": -.4})
    b.expect("EQ + mono + character temperature 50", c + [(220, 3, .7, "LOW_SHELF"), (3500, -3, .7, "HIGH_SHELF")], post=mono,
             **eqs, **{"eq.monoEnabled": True, "mseb.enabled": True, "mseb.value": [0, 50]})
    six = [[1000, 6, 1.0, "PEAK"]]; three = [[1000, 3, 1.0, "PEAK"]]; e6 = dict(eqEnabled=True, eqBands=pad(six))
    b.expect("DVC off: EQ +6 lowered by 6 dB", tup(six), -6, **e6, **{"dvc.enabled": False})
    b.expect("DVC off, headroom -12: only the 6 dB needed", tup(six), -6, **e6, **{"dvc.enabled": False, "dvc.headroomDb": -12})
    b.expect("DVC off, headroom -2", tup(six), -2, **e6, **{"dvc.enabled": False, "dvc.headroomDb": -2})
    b.expect("DVC off, EQ +6 and preamp -4: 2 dB", tup(six), -6, **e6, eqPreamp=-4, **{"dvc.enabled": False})
    b.expect("DVC off, flat EQ untouched", (), 0, eqEnabled=True, **{"dvc.enabled": False})
    b.expect("DVC off + No Headroom on the DAC page", tup(six), 0, **e6, **{"dvc.enabled": False, "usb.noHeadroomGain": True}); b.later(**{"usb.noHeadroomGain": False})
    b.expect("No DVC on the DAC page", tup(six), -6, **e6, **{"usb.noDvc": True}); b.later(**{"usb.noDvc": False})
    b.expect("No EQ/Tone on the DAC page", (), 0, **e6, **{"usb.noEquTone": True}); b.later(**{"usb.noEquTone": False})
    b.expect("Smooth gains at full volume: half the boost", tup(three), **e6, **{"eqs.smoothGains": True})
    b.expect("Smooth gains at 60% volume: full boost", tup(six), VOL(.6), limit=-50, **e6, playerVolume=.6, **{"eqs.smoothGains": True})
    b.expect("Smooth gains at 85% volume: three quarters", [(1000, 4.5, 1.0, "PEAK")], VOL(.85), limit=-50, **e6, playerVolume=.85, **{"eqs.smoothGains": True})
    b.expect("32-bit pipeline, your EQ", c, 4.1, **eqs, eqPreamp=4.1, **{"bp.pipeline64Enabled": False})
    # Volume Compensation: the level of music-weighted power must not rise.
    f = []; x = 31.5
    while x < 16000: f.append(x); x *= 2 ** (1 / 3)
    f = np.array(f); w = 1 / (1 + (90 / f) ** 2) * np.where(f > 1000, 1000 / f, 1.0)
    h = np.interp(f, np.arange(65537) * SR / 131072, np.abs(response(c, 131072, SR)) ** 2); rise = 10 * np.log10((w * h).sum() / w.sum())
    b.expect(f"Volume Compensation (-{rise:.2f} dB)", c, -rise, **eqs, **{"dvc.compensation": True})


def g_limiter(b):
    b.cur = None
    for nm, pre, tp, want in (("limiter, +12 dB into 0 dBFS, true peak", 12, True, -.3), ("limiter, +12 dB, sample peak", 12, False, 0.), ("limiter idle below the ceiling", -3, True, -9)):
        b.base(); b.lab.set(eqEnabled=True, eqPreamp=pre, **{"eq.limiterEnabled": True, "eq.truePeakLimiterEnabled": tp})
        if b.cur != "bass25": b.play("bass25")
        time.sleep(.9); y, w, _, _ = b.grab(); pk = DB(np.abs(y).max()); n = len(y); t = np.arange(n) / SR
        A = np.stack([np.sin(2 * np.pi * 25 * t), np.cos(2 * np.pi * 25 * t)], 1); c, *_ = np.linalg.lstsq(A, y[:, 0], rcond=None)
        thd = DB(np.std(y[:, 0] - A @ c) / np.std(y[:, 0]))
        b.row(nm.capitalize(), pk <= want + .02 and pk > want - 1.5, f"peak {pk:.2f} dBFS, ceiling {want}, distortion {thd:.1f} dB")


def g_reverb(b):
    b.cur = None
    def meas(**k):
        b.base(); b.lab.set(**{"eq.rev.enabled": True, **{"eq.rev." + a: v for a, v in {**dict(size=.5, mix=.5, damp=.2, filter=0, fade=.5, preDelay=0, preDelayMix=0), **k}.items()}})
        if b.cur != "burst": b.play("burst")
        time.sleep(.6); y, *_ = b.grab(8.8); m = np.abs(y).max(1); i = int(np.argmax(m[:len(m) - 4 * SR] if len(m) > 4 * SR else m))
        dry = np.sqrt(np.mean(y[i - 100:i + 300] ** 2)); tail = y[i + int(.02 * SR):i + int(3.5 * SR)]
        blk = tail[:len(tail) // 2205 * 2205].reshape(-1, 2205, 2); e = 10 * np.log10(np.mean(blk ** 2, (1, 2)) + 1e-16); k0 = int(np.argmax(e))
        n = max(3, int(np.sum(e[k0:] > max(e[k0] - 30, -118)))); sl = np.polyfit(np.arange(n) * .05, e[k0:k0 + n], 1)[0]
        S = np.mean(np.abs(np.fft.rfft(tail[:SR], axis=0)) ** 2, 1); hf = 10 * np.log10(S[5000:15000].mean() / S[200:1000].mean())
        first = next((j for j in range(i + 260, i + SR) if np.abs(y[j]).max() > 10 ** (-100 / 20)), i)
        return dict(wet=e.max() + 60, rt=-60 / sl, hf=hf, first=(first - i) / SR * 1000)
    def cmp(name, key, vals, want, unit, **k):
        m = [meas(**{**k, name: v}) for v in vals]; s = [x[key] for x in m]
        ok = all((q - p) * want > 0 for p, q in zip(s, s[1:]))
        b.row(f"Reverb {name} {vals}", ok, f"{key} " + " -> ".join(f"{x:.1f}" for x in s) + f" {unit}")
    res = []
    for v in (.15, .5, 1.):
        # Mix is (1 - mix) of the song plus mix of the reverb: take both shares apart.
        b.base(); b.lab.set(**{"eq.rev.enabled": True, "eq.rev.size": .5, "eq.rev.mix": v, "eq.rev.damp": .2, "eq.rev.filter": 1., "eq.rev.fade": .5, "eq.rev.preDelay": 0., "eq.rev.preDelayMix": 0.}); b.play("noise"); time.sleep(2); y, *_ = b.grab(2.5)
        x = b.f["noise"]
        if v < 1: off = locate(x, y)
        x = x[(np.arange(len(y)) + off) % len(x)]; dry = np.sum(x * y) / np.sum(x * x) if v < 1 else 0.; res.append((dry, np.sqrt(np.mean((y - dry * x) ** 2))))
    b.cur = None; w1 = res[2][1]; b.row("Reverb mix 15, 50, 100%", abs(res[0][0] - .85) < .03 and abs(res[1][0] - .5) < .03 and abs(res[0][1] / w1 - .15) < .03 and abs(res[1][1] / w1 - .5) < .04, "song share %.3f, %.3f (expected .85, .5); reverb share %.3f, %.3f (expected .15, .5)" % (res[0][0], res[1][0], res[0][1] / w1, res[1][1] / w1))
    cmp("size", "rt", (0., .5, .9), 1, "s"); cmp("damp", "hf", (0., .4, .9), -1, "dB")
    cmp("filter", "hf", (0., .5, 1.), 1, "dB")
    lv = []
    for v in (0., .5, 1.):
        b.base(); b.lab.set(**{"eq.rev.enabled": True, "eq.rev.size": .5, "eq.rev.mix": 1., "eq.rev.damp": .2, "eq.rev.filter": 1., "eq.rev.fade": v, "eq.rev.preDelay": 0., "eq.rev.preDelayMix": 0.}); b.play("noise"); time.sleep(2); y, *_ = b.grab(2.5); lv.append(DB(np.sqrt(np.mean(y ** 2))))
    b.cur = None; b.row("Reverb fade (level of the wet sound)", abs(lv[1] - lv[0] - DB(1 / .4)) < .6 and abs(lv[2] - lv[1] - DB(1.6)) < .6, f"steps {lv[1] - lv[0]:+.2f}, {lv[2] - lv[1]:+.2f} dB, expected {DB(1 / .4):+.2f}, {DB(1.6):+.2f}")
    cmp("preDelay", "first", (0., .5, 1.), 1, "ms", preDelayMix=1.)
    b.expect("Reverb on with mix 0 = dry", **{"eq.rev.enabled": True, "eq.rev.mix": 0.})


def up(x, sr, to):
    n = len(x); m = int(round(n * to / sr)); X = np.fft.rfft(x, axis=0); Y = np.zeros((m // 2 + 1, 2), complex); k = min(len(X), len(Y)); Y[:k] = X[:k]
    return np.fft.irfft(Y, m, axis=0) * m / n


def tf(x, y, rate):
    """Magnitude and unwrapped-phase error of y against x, plus noise not explained by x."""
    off = locate(x, y); idx = (np.arange(len(y)) + off) % len(x); x = x[idx]; N = 8192; w = np.hanning(N)[:, None]; a = b = c = 0
    for i in range(0, len(y) - N, N // 2):
        X, Y = np.fft.rfft(x[i:i + N] * w, axis=0), np.fft.rfft(y[i:i + N] * w, axis=0); a, b, c = a + np.abs(X) ** 2, b + Y * np.conj(X), c + np.abs(Y) ** 2
    H = b.sum(1) / np.maximum(a.sum(1), 1e-30); f = np.arange(N // 2 + 1) * rate / N
    ir = np.fft.irfft(np.where(a.sum(1) > a.sum(1)[100:900].mean() * 1e-3, H, 0) * np.exp(1j * 2 * np.pi * np.arange(len(H)) * .5)); pk = int(np.argmax(np.abs(ir))); near = np.arange(8, 1500)
    tf.pre = 10 * np.log10(np.sum(ir[(pk - near) % N] ** 2) / np.sum(ir[(pk + near) % N] ** 2))
    tf.f60 = f[np.nonzero((f > 15000) & (DB(H) < -50))[0][0]] if np.any((f > 15000) & (DB(H) < -50)) else 0
    inb = (f > 40) & (f < 18000); ph = np.unwrap(np.angle(H[inb])); fit = np.polyval(np.polyfit(f[inb], ph, 1), f[inb])
    return f, DB(H), np.abs(ph - fit).max(), 10 * np.log10(max(np.mean(c.sum(1)[inb] - np.abs(b.sum(1)[inb]) ** 2 / a.sum(1)[inb]) / np.mean(c.sum(1)[inb]), 1e-16))


def g_rate(b):
    def run(name, src, sr, want, cutoff=None, **k):
        b.cur = None; b.base(); b.lab.set(**k); b.play(src); y, w, rate, _ = b.grab()
        x = up(b.f[src], sr, rate) if rate != sr else b.f[src]; f, m, ph, nz = tf(x, y, rate); top = min(sr, rate) / 2
        band = (f > 40) & (f < min(18000, top * .85)); err = np.abs(m[band]).max(); im = 0.
        if rate > sr:
            S = np.abs(np.fft.rfft(y[:, 0] * np.hanning(len(y)))) ** 2; ff = np.fft.rfftfreq(len(y), 1 / rate); im = 10 * np.log10(S[ff > top * 1.02].mean() / S[(ff > 100) & (ff < 15000)].mean())
        edge = f[(f > top * .5) & (f < top) & (m < -6)]; edge = edge[0] if len(edge) else top
        b.row(name, rate == want and err < .1 and nz < -40, f"DAC {rate} Hz/{w}-bit, level error {err:.3f} dB, -6 dB at {edge:.0f} Hz, -50 dB at {tf.f60:.0f} Hz, ringing before/after the peak {tf.pre:+.1f} dB, noise {nz:.0f} dB, images {im:.0f} dB")
    sx = {"rs.type": "SOX"}
    for r in (44100, 48000, 88200, 96000, 176400, 192000): run(f"Resample 44.1 -> {r / 1000:g} kHz", "noise", SR, r, **sx, **{"rs.targetRateHz": r})
    run("Resample 96 -> 44.1 kHz", "noise96", 96000, 44100, **sx, **{"rs.targetRateHz": 44100}); run("Resample 48 -> 96 kHz", "noise48", 48000, 96000, **sx, **{"rs.targetRateHz": 96000})
    for q in ("QUICK", "LOW", "MEDIUM", "HIGH", "VERY_HIGH"): run(f"Resampler quality {q}", "noise", SR, 96000, **sx, **{"rs.targetRateHz": 96000, "rs.quality": q})
    for c in (85., 91., 99.): run(f"Resampler cutoff {c:.0f}%", "noise", SR, 96000, **sx, **{"rs.targetRateHz": 96000, "rs.quality": "VERY_HIGH", "rs.cutoff": c})
    for p in ("MINIMUM", "INTERMEDIATE", "LINEAR"): run(f"Resampler phase {p}", "noise", SR, 96000, **sx, **{"rs.targetRateHz": 96000, "rs.cutoff": 97., "rs.phase": p})
    run("Steep filter at cutoff 97%", "noise", SR, 96000, **sx, **{"rs.targetRateHz": 96000, "rs.steep": True}); b.lab.set(**{"rs.steep": False, "rs.type": "BYPASS", "rs.targetRateHz": 0})
    run("DAC page sample rate 96 kHz", "noise", SR, 96000, **{"usb.sampleRateHz": 96000}); b.lab.set(**{"usb.sampleRateHz": 0}); b.cur = None


def g_dither(b):
    """EQ on, 16-bit to the DAC: what is left after the maths is the rounding and dither noise."""
    b.cur = None; six = [[1000, 6, 1., "PEAK"]]; lsb = 2.0 ** -15
    b.lab.set(**{"usb.sampleFormat": "PCM_16"})
    for d, want in (("NONE", 1 / 12), ("RECTANGULAR", 2 / 12), ("RECTANGULAR_HIGH_PASS", None), ("TRIANGULAR", 3 / 12), ("TRIANGULAR_HIGH_PASS", 3 / 12), ("F_WEIGHTED", None), ("MODIFIED_E_WEIGHTED", None), ("IMPROVED_E_WEIGHTED", None), ("SHIBATA", None)):
        b.base(); b.lab.set(eqEnabled=True, eqBands=pad(six), **{"rs.dither": d, "usb.sampleFormat": "PCM_16"})
        b.play("noise"); y, w, rate, _ = b.grab(); x = b.f["noise"]; off = locate(x, y); best = None
        for k in range(-2, 3):
            idx = (np.arange(-SR, len(y)) + off + k) % len(x); e = np.fft.irfft(np.fft.rfft(x[idx], axis=0) * response(tup(six), len(idx), SR)[:, None], len(idx), axis=0)[SR:]
            r = (y - e)[:-400]; v = np.mean(r ** 2); best = (v, r) if best is None or v < best[0] else best
        v, r = best; S = np.mean(np.abs(np.fft.rfft(r * np.hanning(len(r))[:, None], axis=0)) ** 2, 1); ff = np.fft.rfftfreq(len(r), 1 / SR)
        p = lambda a, c: 10 * np.log10(S[(ff > a) & (ff < c)].mean() / S[ff > 20].mean()); tot = v / lsb ** 2
        want = 1 / 8 if d == "RECTANGULAR_HIGH_PASS" else want
        ok = w == 16 and (abs(10 * np.log10(tot / want)) < .6 if want else (p(2000, 5000) < -6 if "WEIGHTED" in d or d == "SHIBATA" else p(100, 3000) < -3))
        b.row(f"Dither {d}, 16-bit", ok, f"{w}-bit, noise {10 * np.log10(tot):+.1f} dB re 1 LSB" + (f" (theory {10 * np.log10(want):+.1f})" if want else "") + f", 2-5 kHz {p(2000, 5000):+.1f} dB, above 15 kHz {p(15000, 22000):+.1f} dB")
    for fmt, want in (("PCM_24", 24), ("PCM_32", 32), ("PCM_16", 16)):
        b.base(); b.lab.set(**{"usb.sampleFormat": fmt}); b.play("noise16"); y, w, rate, st = b.grab(); x = b.f["noise16"]; off = locate(x, y)
        same = np.array_equal(y, x[(np.arange(len(y)) + off) % len(x)]); b.row(f"DAC page format {fmt}, 16-bit song", w == want and same, f"{w}-bit, bit-identical={same}")
    b.lab.set(**{"usb.sampleFormat": "AUTO"}); b.cur = None


def g_dsd(b):
    for mode, mult, eq in (("DOP", "DSD64", False), ("DOP", "DSD128", False), ("NATIVE_RAW", "DSD64", False), ("NATIVE_RAW", "DSD128", False), ("NATIVE_RAW", "DSD256", False), ("DOP", "DSD64", True)):
        b.cur = None; b.base(); b.lab.set(dsdOutputMode=mode, **{"bp.dsdRemasteringEnabled": True, "bp.dsdRate": mult})
        six = [[1000, 6, 1., "PEAK"]]
        if eq: b.lab.set(eqEnabled=True, eqBands=pad(six))
        nm = f"DSD remaster {mult} {mode}" + (" with EQ" if eq else "")
        try:
            b.play("noise"); d, w, rate, st = b.grab(1.5, raw=True); m = int(mult[3:]); bitrate = SR * m
            if not st.get("dsd"): b.row(nm, False, f"DAC is getting PCM: {rate} Hz {w}-bit"); continue
            k = w // 8; a = np.frombuffer(d[:len(d) // (2 * k) * 2 * k], np.uint8).reshape(-1, 2, k)
            if st.get("dsdMode") == "DOP":
                mk = a[:, 0, k - 1]; okm = np.all((mk == 5) | (mk == 0xFA)) and np.all(mk[1:] != mk[:-1]); by = a[:, :, [k - 2, k - 3]]
            else: okm = True; by = a[:, :, ::-1] if k == 4 else a
            best = None
            for order in (by, by[:, :, ::-1]):
                bits = np.unpackbits(order.transpose(0, 2, 1).reshape(-1, 2), axis=0).astype(np.float32) * 2 - 1; n = len(bits) // 4096 * 4096
                X = np.fft.rfft(bits[:n], axis=0); o = int(n * SR / bitrate); y = np.fft.irfft(X[:o // 2 + 1], o, axis=0) * o / n; x = b.f["noise"]; f, mg, ph, nz = tf(x, y, SR)
                if best is None or nz < best[2]: best = (f, mg, nz)
            f, mg, nz = best; h = DB(response(tup(six) if eq else [], 8192, SR)); z = (f > 40) & (f < 18000); dd = (mg - h)[z]; gain = np.median(dd)
            b.row(nm, okm and np.abs(dd - gain).max() < .5 and nz < -25, f"decoded back: gain {gain:+.2f} dB, flat within {np.abs(dd - gain).max():.2f} dB, noise {nz:.0f} dB, markers {'ok' if okm else 'BAD'}, sent as {st.get('dsdMode')}")
        except Exception as e: b.row(nm, False, repr(e)[:160])
    b.lab.set(dsdOutputMode="PCM", **{"bp.dsdRemasteringEnabled": False}); b.cur = None


def env(y):
    n = 88; return np.sqrt(np.mean(y[:len(y) // n * n].reshape(-1, n, 2) ** 2, (1, 2)) * 2) / LIN(-50), n / SR * 1000


def g_fades(b):
    def arm(secs): b.lab.send("startcap", bytes=int(SR * 6 * secs))
    def take(): b.lab.send("take", tag="m"); return decode(b.pull("m"), 24) / 2.0 ** 23
    for on, ms in ((True, 150), (True, 600), (True, 1500), (False, 600)):
        b.base(); b.lab.set(**{"fade.pause": on, "fade.pauseMs": ms}); b.play("toneA"); arm(6); time.sleep(.4); b.lab.send("pause"); time.sleep(ms / 1000 + .5)
        b.lab.send("resume"); time.sleep(ms / 1000 + .6); e, st = env(take())
        dn = np.where(e < .98)[0]; lo = np.where(e < .02)[0]
        if not on: b.row(f"Pause/play fade off {ms} ms", e.min() > .98, f"cut at full level, lowest {e.min():.2f}"); continue
        if not len(lo): b.row(f"Pause fade {on} {ms} ms", False, f"never silent, min {e.min():.2f}, {len(e) * st:.0f} ms captured"); continue
        hi = np.where(e > .98)[0]; a = (lo[0] - dn[0]) * st; up_ = hi[hi > lo[-1]]; c = (up_[0] - lo[-1]) * st if len(up_) else -1
        ok = (abs(a - ms) < 60 + ms * .1 and abs(c - ms) < 60 + ms * .1) if on else a < 40; b.row(f"Pause/play fade {'on' if on else 'off'} {ms} ms", ok, f"out {a:.0f} ms, in {c:.0f} ms")
    for on, ms in ((True, 100), (True, 500), (False, 500)):
        b.base(); b.lab.set(**{"fade.seek": on, "fade.seekMs": ms}); b.play("toneA"); arm(5); time.sleep(.5); b.lab.send("seek", posMs=12000); time.sleep(ms / 1000 + 1.4); e, st = env(take())
        low = np.where(e < .95)[0]; a = (low[-1] - low[0]) * st if len(low) else 0; b.row(f"Seek fade {'on' if on else 'off'} {ms} ms", (ms * 1.4 < a < ms * 2.2 + 150) if on else a < 150, f"level below full for {a:.0f} ms, lowest {e.min():.2f}")
    for mode, ms in (("NO_FADING", 0), ("SHORT_CROSSFADE", 400), ("SHORT_CROSSFADE", 1200), ("CROSSFADE", 3000)):
        b.base(); b.lab.set(**{"fade.manual": mode, **({"fade.shortMs": ms} if "SHORT" in mode else {"fade.crossMs": ms} if ms else {})}); b.play("toneA", uris=["toneA", "toneB"]); arm(6); time.sleep(.5); b.lab.send("next"); time.sleep(ms / 1000 + 1.5); e, st = env(take())
        low = np.where(e < .95)[0]; a = (low[-1] - low[0]) * st if len(low) else 0; b.row(f"Skip {mode} {ms} ms", ms / 2 - 60 < a < ms + 200, f"level below full for {a:.0f} ms (out 30 + in {ms // 2}), lowest {e.min():.2f}")
    for sil, gap in ((0, True), (500, True), (1000, True), (3000, True), (0, False)):
        b.base(); b.lab.set(**{"fade.auto": "NO_FADING", "fade.silenceMs": sil, "fade.gapless": gap}); b.lab.adb("shell", "logcat -c"); b.play("partA", pos=2000, uris=["partA", "partB"]); arm(9 + sil / 1000); time.sleep(4.6 + sil / 1000); b.lab.send("take", tag="m")
        y = decode(b.pull("m"), 24) / 2.0 ** 23; x = np.concatenate([b.f["partA"], b.f["partB"]]); o = locate(x, y[:SR]); same = len(y) > SR and o + len(y) > SR * 6.3 and np.array_equal(y, x[o:o + len(y)])
        # The DAC gets nothing during a silence: the phone's log says when the first song ended and the DAC was let go on.
        t = [(float(l.split()[0]), l) for l in b.lab.adb("shell", "logcat -d -v epoch").stdout.decode(errors="replace").splitlines() if re.search(r"SILENCE: gap|transport paused=false", l)]
        e = [i for i, v in enumerate(t) if "SILENCE" in v[1]]; g = (t[e[-1] + 1][0] - t[e[-1]][0]) * 1000 if e and e[-1] + 1 < len(t) else 0
        b.row(f"Next song: gapless {'on' if gap else 'off'}, silence {sil} ms", same and abs(g - sil) < 60, f"silence {g:.0f} ms, both songs whole and bit-identical={same}")
    b.lab.set(**{"fade.silenceMs": 0}); b.cur = None


def g_dac(b):
    b.cur = None; b.base(); b.lab.set(**{"adv.usbSoftwareVolumeEnabled": False}); b.play("noise16"); s0 = b.lab.send("status")["usb"]; print("DAC:", json.dumps({k: s0.get(k) for k in ("hardwareVolume", "dacBaseDb", "dacCurrentDb", "dacRangeDb", "softwareGain", "wireBits")}))
    for v in (1., .8, .5, .25):
        b.lab.set(playerVolume=v); time.sleep(.7); y, w, _, st = b.grab(); x = b.f["noise16"]; same = np.array_equal(y, x[(np.arange(len(y)) + locate(x, y)) % len(x)])
        if st.get("dacCurrentDb") is None: b.row(f"DAC's own knob at {v:.0%}", False, "DAC has no readable volume"); continue
        d = st["dacCurrentDb"] - (st.get("dacBaseDb") or 0); b.row(f"DAC's own knob at {v:.0%}", same and abs(d - VOL(v)) < 1.1, f"DAC reads {d:+.2f} dB from its base, expected {VOL(v):+.2f}; audio untouched={same}")
    b.lab.set(playerVolume=1.0, **{"adv.usbSoftwareVolumeEnabled": True})
    for g in (-6., 3.): b.expect(f"USB gain compensation {g:+.0f} dB", (), g, **{"adv.usbGainCompensationEnabled": True, "adv.usbGainCompensationDb": g})
    b.flush()
    b.lab.set(**{"adv.usbGainCompensationEnabled": False, "adv.usbGainCompensationDb": 0.0})


def g_matrix(b):
    """Every rate at every depth: the DAC's bytes against the file, and the pipeline page's values against the DAC."""
    import gzip
    r = np.random.default_rng(3); work = tempfile.mkdtemp(); enc = {16: 2, 24: 21, 32: 22}; src = {}
    names = []
    for rate in (44100, 48000, 88200, 96000, 176400, 192000, 352800, 384000, 705600, 768000):
        for bits in (16, 24, 32):
            # A short block over and over: tiny to copy, every bit of the depth in use.
            blk = np.clip(np.round(r.standard_normal((2048, 2)) * LIN(-55) * 2.0 ** (bits - 1)), -2 ** 31, 2 ** 31 - 1).astype("<i4"); frames = 2048 * int(rate * 4 / 2048)
            if bits == 32: blk[7] = (0x12345679, -0x12345677)  # more bits than a float holds
            body = (blk.astype("<i2").tobytes() if bits == 16 else blk.view(np.uint8).reshape(-1, 4)[:, :bits // 8].tobytes()) * (frames // 2048); n = f"m{rate}_{bits}"; ba = 2 * bits // 8
            with gzip.open(f"{work}/{n}.wav.gz", "wb", 6) as f: f.write(b"RIFF" + struct.pack("<I", 36 + len(body)) + b"WAVEfmt " + struct.pack("<IHHIIHH", 16, 1, 2, rate, rate * ba, ba, bits) + b"data" + struct.pack("<I", len(body)) + body)
            src[n] = blk; names.append((n, rate, bits))
    subprocess.run(["tar", "cf", f"{work}/all.tar", "-C", work] + [f"{n}.wav.gz" for n, _, _ in names], check=True); b.lab.adb("push", f"{work}/all.tar", f"{REMOTE_IN}/all.tar", timeout=300)
    print(b.lab.adb("shell", f"cd {REMOTE_IN} && tar xf all.tar && rm all.tar && ls m*.gz | wc -l").stdout.decode().strip(), "files on the phone", flush=True)
    todo = [(("Hybrid" if e[0] == "U" else "Bit Perfect") + f" {rate / 1000:g} kHz {bits}-bit", e, n, rate, bits) for e in ("UNIFIED_MASTER", "PURE_BIT_PERFECT") for n, rate, bits in names]
    for attempt in (1, 2):
        left = []
        for at in range(0, len(todo), 15):
            part = todo[at:at + 15]; sh = ["run-as %s sh -c 'rm -f files/lab/cap_q*'" % PACKAGE, f"cd {REMOTE_IN}"]
            for i, (_, e, n, rate, bits) in enumerate(part):
                sh += [f"gunzip -kf {n}.wav.gz", broadcast("set", json=json.dumps(b.basis(engine=e))), broadcast("play", uri=f"file://{REMOTE_IN}/{n}.wav", posMs=0, loop=True), f"sleep {1.8 * attempt}", broadcast("capture", bytes=rate * 2 * bits // 8 // 4, waitMs=400, tag=f"q{i}", withStatus=True), "sleep 0.75", f"rm {n}.wav"]
            b.lab.adb("shell", "(" + "; ".join(sh) + ") >/dev/null 2>&1", timeout=-1); t = b.fetch(); got = {m.name: t.extractfile(m).read() for m in t.getmembers()}
            for i, c in enumerate(part):
                label, e, n, rate, bits = c
                try:
                    st = json.loads(got[f"cap_q{i}.json"]); w, hz = int(st.get("wireBits") or 0), int(st.get("rateHz") or 0); page = st["page"]; says = page["pipeline"]
                    y = decode(got[f"cap_q{i}.bin"], w).astype(np.int64); want = src[n].astype(np.int64) << max(0, w - bits); k = len(y) // 2048 * 2048
                    if not k: raise RuntimeError(f"nothing sent yet ({page['player']})")
                    o = next((o for o in range(2048) if np.abs(np.roll(want, -o, 0)[:64] - y[:64]).max() <= (128 if bits == 32 else 0)), None); diff = np.abs(np.tile(np.roll(want, -o, 0), (k // 2048, 1)) - y[:k]).max() if k and o is not None else -1; same = diff == 0
                    match = page["actual"].startswith(f"{hz}Hz enc={enc.get(w)} ") and page["transport"].endswith("DIRECT_USB") and says["exact"] == same
                    ok = hz == rate and w == bits and match and same; d = f"DAC gets {hz} Hz {w}-bit, bit-identical={same}" + ("" if same else f" (largest difference {diff} steps)") + f"; page says {page['actual']}, exact={says['exact']} ({says['detail']}), decoder {says['decoder']}, {says['resampler']}, volume {says['volume']}"
                except Exception as ex: ok, d = False, f"{type(ex).__name__}: {str(ex)[:150]}"
                if not ok and attempt == 1: left.append(c); print(f"again: {label}: {d}", flush=True)
                else: b.row(label, ok, d)
        todo = left
    b.lab.adb("shell", f"rm -f {REMOTE_IN}/m*.gz"); b.cur = None


GROUPS = dict(matrix=g_matrix, eq=g_eq, knobs=g_knobs, character=g_character, combo=g_combo, limiter=g_limiter, reverb=g_reverb, rate=g_rate, dither=g_dither, dsd=g_dsd, fades=g_fades, dac=g_dac)

if __name__ == "__main__":
    ap = argparse.ArgumentParser(); ap.add_argument("--serial", required=True); ap.add_argument("--group", default=",".join(GROUPS)); ap.add_argument("--skip", help="log of an earlier run: leave out what passed there"); a = ap.parse_args()
    signal.signal(signal.SIGTERM, signal.default_int_handler); signal.signal(signal.SIGINT, signal.default_int_handler)  # a stop still puts the settings back
    lab = SteadyLab(a.serial); work = tempfile.mkdtemp(prefix="appix_measure_"); files = make_files(work); lab.adb("shell", "mkdir", "-p", REMOTE_IN)
    have = lab.adb("shell", "ls", REMOTE_IN).stdout.decode()
    for n in files:
      if f"{n}.wav" not in have: lab.adb("push", f"{work}/{n}.wav", f"{REMOTE_IN}/{n}.wav", timeout=300)
    lab.set(**{"usb.sampleFormat": "AUTO", "usb.sampleRateHz": 0, "usb.noHeadroomGain": False, "usb.noDvc": False, "usb.noEquTone": False})
    before = lab.send("status"); json.dump(before, open(f"{work}/before.json", "w")); print("saved settings:", f"{work}/before.json", lab.send("saveQueue")); lab.set(eqSnapshot=True, stateSnapshot=True)
    open(f"{work}/settings.txt", "wb").write(lab.adb("exec-out", "run-as", PACKAGE, "cat", "files/lab/settings.txt").stdout)
    b = Bench(lab, files)
    if a.skip: b.skip = {l[5:].split(":")[0] for l in open(a.skip) if l.startswith("PASS")}
    b.base(); b.play("noise")
    for _ in range(4):
        if (lab.send("status").get("usb") or {}).get("active"): break
        b.play("noise"); time.sleep(1)
    if not (lab.send("status").get("usb") or {}).get("active"):
        lab.set(stateRestore=True, eqRestore=True, engine=before["engine"], playerVolume=before["playerVolume"]); lab.send("restoreQueue")
        print(json.dumps(lab.send("status"))[:1500])
        sys.exit("The app is not driving the DAC (permission, or unplugged)")
    try:
        for g in a.group.split(","):
            print(f"--- {g} {time.strftime('%H:%M:%S')}", flush=True); b.queue = []; b.pending = {}
            try: GROUPS[g](b); b.flush()
            except Exception: traceback.print_exc(limit=3); b.row(f"group {g}", False, "stopped early")
    finally:
        lab.send("pause"); lab.set(stateRestore=True, eqRestore=True); lab.set(engine=before["engine"], playerVolume=before["playerVolume"], dsdOutputMode=before["dsdOutputMode"]); print("restored", lab.send("restoreQueue"))
    print(f"{sum(o for _, o, _ in b.res)}/{len(b.res)} passed")
