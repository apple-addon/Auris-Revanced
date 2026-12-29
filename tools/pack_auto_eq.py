#!/usr/bin/env python3
"""Packs the headphone corrections (app/src/test/resources/auto_eq.db) into app/src/main/assets/auto_eq.bin.

Every value stays exactly as it is in the database; AutoEqDatabaseTest compares all 17,703 rows. The database took 2.3 MB of the
APK and was copied to the phone's cache before each use; this takes 0.9 MB and is read as it lies. Its reader and the order of its
parts: AutoEqDatabase.kt. Numbers are little-endian; long columns are cut into planes of one byte, which pack better."""
import os, sqlite3, struct

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
db = sqlite3.connect(f'file:{ROOT}/app/src/test/resources/auto_eq.db?mode=ro', uri=True)
rows = db.execute('SELECT _id, name, meta, parametric, data_blob FROM eq_presets ORDER BY _id').fetchall()
assert [r[0] for r in rows] == list(range(1, len(rows) + 1))
graphic, parametric = [r[4] for r in rows if not r[3]], [r[4] for r in rows if r[3]]

i32 = lambda b, at: struct.unpack_from('<i', b, at)[0]
real = lambda bits: struct.unpack('<f', struct.pack('<i', bits))[0]
# Header and the two tone bands are the same in every row, and so are a graphic row's flags and frequencies.
HEAD = {b[:4] + b[8:36] for b in graphic + parametric}; assert len(HEAD) == 1, len(HEAD)
assert {i32(b, 36 + 12 * k) for b in graphic for k in range(32)} == {0x5002}
FREQUENCIES = [i32(graphic[0], 36 + 12 * k + 8) for k in range(32)]
assert all(i32(b, 36 + 12 * k + 8) == FREQUENCIES[k] for b in graphic for k in range(32))
assert {i32(b, 36 + 20 * k) & ~7 for b in parametric for k in range(10)} == {0x7000}

out = bytearray(b'AEQ1')
u16 = lambda *v: out.extend(struct.pack(f'<{len(v)}H', *v))
def planes(values, width):
    for p in range(width): out.extend(bytes(v >> (8 * p) & 255 for v in values))
def table(values):
    """The different numbers of a column, from small to large as differences of their bits, and each value's place among them."""
    order = sorted(set(values), key=lambda v: (real(v), v >= 0))
    keys = [v if v >= 0 else -(v & 0x7fffffff) - 1 for v in order]  # minus nought just below nought
    assert keys == sorted(set(keys))
    place = {v: n for n, v in enumerate(order)}
    return [(k - before) & 0xffffffff for before, k in zip([0] + keys, keys)], [place[v] for v in values]

sources = sorted({r[2] for r in rows}); assert len(sources) < 256
u16(len(rows), len(graphic), len(sources)); u16(*FREQUENCIES)
texts = '\0'.join(sources + [r[1] for r in rows]).encode()
out.extend(struct.pack('<i', len(texts))); out.extend(texts)
out.extend(bytes(sources.index(r[2]) for r in rows)); out.extend(bytes(r[3] for r in rows))
# Graphic gains: a table for each band.
tables = [table([i32(b, 36 + 12 * k + 4) for b in graphic]) for k in range(32)]
u16(*[len(t[0]) for t in tables])
planes([d for t in tables for d in t[0]], 4)
planes([tables[k][1][n] for n in range(len(graphic)) for k in range(32)], 2)
# Parametric: kind, gain, frequency, Q and colour of ten bands, band by band.
band = lambda at: [i32(b, 36 + 20 * k + at) for k in range(10) for b in parametric]
planes([v & 7 for v in band(0)], 1)
planes(band(8), 2)
for at in (4, 12):
    numbers, places = table(band(at)); u16(len(numbers)); planes(numbers, 4); planes(places, 2)
colours = sorted(set(band(16))); u16(len(colours)); planes([c & 0xffffffff for c in colours], 4); planes([colours.index(c) for c in band(16)], 1)

target = f'{ROOT}/app/src/main/assets/auto_eq.bin'
open(target, 'wb').write(out)
import zlib; print(len(rows), 'rows,', len(out), 'bytes,', len(zlib.compress(bytes(out), 9)), 'in the APK')
