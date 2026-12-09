#!/usr/bin/env python3
"""Generate the InkTag driver data assets from the vendor tables, and verify them.

Usage (normally via tools/driver-assets/regen.sh):
  python3 -I gen_driver_assets.py --dump WORK/dump.json --src WORK/decompiled --out app/src/main/assets/driver

Inputs
  --dump  object graph produced by running the decompiled vendor tables on a JVM (harness/DumpData.java)
  --src   jadx output with literal constants (--no-replace-consts) of the vendor tables
Outputs
  OUT/epd_catalog.tsv, OUT/power_profiles.bin
Verification (independent of the JVM run):
  * PowerProfiles.java JSON literals parsed with Python json -> compared bit-exactly with dump and .bin
  * EPDDriverScripts.java builder chains re-interpreted by a small Python interpreter -> compared with dump
  * EPDs.java `new EPDInfo(...)` literal arguments -> compared with dump
  * the written asset files are re-read and compared with dump
"""
import argparse, json, os, re, struct, sys

ap = argparse.ArgumentParser()
ap.add_argument('--dump', required=True)
ap.add_argument('--src', required=True)
ap.add_argument('--out', required=True)
A = ap.parse_args()
DUMP = A.dump
RAW = os.path.join(A.src, 'com/tnepd/entities')
SCREEN_TYPE = os.path.join(A.src, 'com/tnepd/driver/screen/ScreenType.java')
OUT = A.out

d = json.load(open(DUMP, encoding='utf-8'))
fails = []

def check(cond, msg):
    if not cond:
        fails.append(msg)

def bits2d(h):
    return struct.unpack('>d', bytes.fromhex(h.zfill(16)))[0]

def s8(v):
    v &= 0xff
    return v - 256 if v > 127 else v

# ---------------------------------------------------------------- power profiles
src = open(os.path.join(RAW, 'PowerProfiles.java'), encoding='utf-8').read()
lit = {}
for m in re.finditer(r'PowerProfileData (\w+) = \(PowerProfileData\) e\.a\("((?:[^"\\]|\\.)*)", PowerProfileData\.class\);', src):
    js = json.loads(json.loads('"' + m.group(2) + '"'))
    lit[m.group(1)] = js
nulls = re.findall(r'PowerProfileData (\w+) = null;', src)
check(len(lit) == 21 and len(nulls) == 2, 'profile literal count %d/%d' % (len(lit), len(nulls)))
check(len(d['profiles']) == len(lit), 'dump profile count')
for p in d['profiles']:
    for f in p['fields'].split():
        js = lit[f]
        check(js['name'] == p['name'], 'profile name ' + f)
        check(float(js['sample_interval']) == bits2d(p['sampleIntervalBits']), 'profile interval ' + f)
        vals = [bits2d(h) for h in p['datas']]
        check(len(vals) == len(js['datas']), 'profile len ' + f)
        check(all(float(a) == b for a, b in zip(js['datas'], vals)), 'profile values ' + f)
        check(set(js.keys()) == {'datas', 'name', 'sample_interval'}, 'profile keys ' + f)
    for v in p['datas']:
        x = bits2d(v)
        check(struct.unpack('>f', struct.pack('>f', x))[0] == x, 'profile value not float-exact')

# ---------------------------------------------------------------- scripts (independent interpreter)
ssrc = open(os.path.join(RAW, 'EPDDriverScripts.java'), encoding='utf-8').read()

def h_a(i):
    return [s8(i & 255), s8((i >> 8) & 255)]

def parse_args(a):
    a = a.strip()
    if not a:
        return []
    out = []
    i = 0
    while i < len(a):
        if a.startswith('(byte[]) null', i):
            out.append(('bytes', None))
            i += 13
        elif a.startswith('new byte[]{', i):
            j = a.index('}', i)
            body = a[i + 11:j].strip()
            out.append(('bytes', [int(x) for x in body.split(',')] if body else []))
            i = j + 1
        elif a.startswith('new boolean[]{', i):
            j = a.index('}', i)
            out.append(('bools', [x.strip() == 'true' for x in a[i + 14:j].split(',')]))
            i = j + 1
        elif a.startswith('(byte) ', i):
            m = re.match(r'\(byte\) (-?\d+)', a[i:])
            out.append(('int', s8(int(m.group(1)))))
            i += m.end()
        elif a[i] == '"':
            j = a.index('"', i + 1)
            out.append(('str', a[i + 1:j]))
            i = j + 1
        elif a[i] in ', ':
            i += 1
        else:
            m = re.match(r'-?\d+', a[i:])
            out.append(('int', int(m.group(0))))
            i += m.end()
    return out

def interp(chain):
    conv = []  # insertion order; Java HashMap with small non-negative Integer keys iterates ascending
    blocks = []
    cur = None
    calls = re.findall(r'\.([a-g])\(((?:[^()]|\([a-z\[\]]+\))*)\)', chain)
    for name, args in calls:
        args = parse_args(args)
        kinds = tuple(k for k, _ in args)
        vals = [v for _, v in args]
        if cur is None:  # c.b builder
            if name == 'a' and kinds == ('int', 'str'):
                conv = [c for c in conv if c[0] != vals[0]] + [(vals[0], vals[1])]
            elif name in 'bcde' and kinds == ():
                cur = {'id': len(blocks), 'type': {'b': 1, 'c': 0, 'd': 2, 'e': 3}[name], 'cmds': []}
            elif name == 'a' and kinds == ():
                return sorted(conv), blocks
            else:
                raise ValueError('builder ' + name + str(kinds))
        else:
            cm = cur['cmds']
            def add(fn, data):
                cm.append([len(cm), fn, data])
            if name == 'a' and kinds == ('int',): add(0, h_a(vals[0]))
            elif name == 'b' and kinds == (): add(1, None)
            elif name == 'c' and kinds == (): add(5, None)
            elif name == 'd' and kinds == ('bytes',): add(13, vals[0])
            elif name == 'e' and kinds == ('int',): add(1, [s8(vals[0])])
            elif name == 'f' and kinds == ('int',): add(15, h_a(vals[0]))
            elif name == 'g' and kinds == ('int',): add(25, h_a(vals[0]))
            elif name == 'b' and kinds == ('bytes',): add(101, vals[0])
            elif name == 'c' and kinds == ('int',):
                assert 1 <= vals[0] <= 65535
                add(2, [s8(vals[0] & 255), s8(vals[0] // 255)])
            elif name == 'd' and kinds == ('int',): add(26, h_a(vals[0]))
            elif name == 'a' and kinds == ('int', 'int', 'int'): add(85, [s8(v) for v in vals])
            elif name == 'e' and kinds == ('bytes',): add(84, vals[0])
            elif name == 'b' and kinds == ('int',): add(31, [s8(vals[0])])
            elif name == 'a' and kinds == ('int', 'int'): add(18, [s8(v) for v in vals])
            elif name == 'c' and kinds == ('bytes',): add(16, vals[0])
            elif name == 'a' and kinds == ('bytes',): add(100, vals[0])
            elif name == 'b' and kinds == ('int', 'bools'):
                if vals[0] == 0:
                    b = [0, 0, 0]
                    for i in range(8):
                        b[2] = (b[2] >> 1) & 127
                        if len(vals[1]) > i and vals[1][i]: b[2] |= 0x80
                    for i in range(8):
                        b[1] = (b[1] >> 1) & 127
                        if len(vals[1]) > i + 8 and vals[1][i + 8]: b[1] |= 0x80
                    add(41, [s8(x) for x in b])
            elif name == 'a' and kinds == ('bools',):
                b = 0
                for i in range(8):
                    b = (b >> 1) & 127
                    if len(vals[0]) > i: b |= (0x80 if vals[0][i] else 0)
                add(20, [s8(b)])
            elif name == 'a' and kinds == ('int', 'bools'):
                if vals[0] == 1:
                    b = [1, 0, 0]
                    for i in range(8):
                        b[2] = (b[2] >> 1) & 127
                        if len(vals[1]) > i and vals[1][i]: b[2] |= 0x80
                    for i in range(8):
                        b[1] = (b[1] >> 1) & 127
                        if len(vals[1]) > i and vals[1][i + 8]: b[1] |= 0x80
                    add(43, [s8(x) for x in b])
            elif name == 'a' and kinds == ():
                blocks.append(cur)
                cur = None
            else:
                raise ValueError('block ' + name + str(kinds))
    raise ValueError('unterminated chain')

scripts_src = {}
for m in re.finditer(r'static c (\w+) = new c\.b\(\)(.*?);\n', ssrc):
    scripts_src[m.group(1)] = interp(m.group(2))
check(len(scripts_src) == len(d['scripts']), 'script count %d vs %d' % (len(scripts_src), len(d['scripts'])))

def hexb(lst):
    return None if lst is None else ''.join('%02x' % (x & 255) for x in lst)

for s in d['scripts']:
    for f in s['fields'].split():
        conv, blocks = scripts_src[f]
        check([tuple(c) for c in s['converters']] == conv, 'script converters ' + f)
        check(len(blocks) == len(s['blocks']), 'script blocks ' + f)
        for a, b in zip(blocks, s['blocks']):
            check(a['id'] == b['id'] and a['type'] == b['type'], 'block hdr ' + f)
            check([[c[0], c[1], hexb(c[2])] for c in a['cmds']] == b['cmds'], 'block cmds %s #%d' % (f, a['id']))

# ---------------------------------------------------------------- EPD infos (literal args)
esrc = open(os.path.join(RAW, 'EPDs.java'), encoding='utf-8').read()
lits = re.findall(r'new EPDInfo\("([^"]+)", (\d+), [^;]*?, (\d+), (\d+), (\d+), (true|false), (\d+), (\d+)L, (\d+)L, ([\w.]+), ([\w.]+)\);', esrc)
check(len(lits) == len(d['epds']), 'epd literal count %d vs %d' % (len(lits), len(d['epds'])))
byModel = {e['model']: e for e in d['epds']}
for (model, typ, tx, w, h, chk, busy, nrm, ref, prof, scr) in lits:
    e = byModel[model]
    check((e['type'], e['dataTxType'], e['width'], e['height'], e['checkElectric'], e['busy'], e['busyNormal'], e['busyRefresh']) ==
          (int(typ), int(tx), int(w), int(h), chk == 'true', int(busy), int(nrm), int(ref)), 'epd literal ' + model)
    if prof.startswith('PowerProfiles.'):
        pf = prof.split('.')[1]
        idx = [i for i, p in enumerate(d['profiles']) if pf in p['fields'].split()]
        check(e['profile'] == (idx[0] if idx else None), 'epd profile ' + model)
    if scr.startswith('EPDDriverScripts.'):
        sf = scr.split('.')[1]
        idx = [i for i, s in enumerate(d['scripts']) if sf in s['fields'].split()]
        check(e['script'] == (idx[0] if idx else None), 'epd script ' + model)

screen_types = re.findall(r'^\s+(\w+)\("([^"]+)"\)[,;]', open(SCREEN_TYPE, encoding='utf-8').read(), re.M)
missing = [n for _, n in screen_types if n not in d['map']]
print('screen types: %d, without catalog entry: %s' % (len(screen_types), missing))

if fails:
    print('VERIFY FAILED:\n  ' + '\n  '.join(fails[:50]))
    sys.exit(1)

# ---------------------------------------------------------------- write assets
os.makedirs(OUT, exist_ok=True)

def esc(s):
    return s.replace('\\', '\\\\').replace('\t', '\\t').replace('\n', '\\n')

def csv(l):
    return '-' if l is None else ','.join(str(x) for x in l)

lines = ['# InkTag EPD driver catalog v1 (generated by tools/driver-assets/gen_driver_assets.py; do not edit)',
         '# P name colors weightsFloatBits rawIndex rawBitw txIndex txBitw gammaFloatBits',
         '# S scriptIndex fields converters(k:name;..)  B blockId type  C cmdId function hex|-',
         '# E model type palettes dataTxType width height checkElectric busy busyNormal busyRefresh profile|- script|-',
         '# M model epdIndex']
for p in d['palettes']:
    lines.append('\t'.join(['P', esc(p['name']), csv(p['colors']), csv(p['weights']), csv(p['rawIndex']), str(p['rawBitw']),
                            csv(p['txIndex']), str(p['txBitw']), str(p['gammaBits'])]))
for i, s in enumerate(d['scripts']):
    lines.append('\t'.join(['S', str(i), s['fields'], ';'.join('%d:%s' % (k, v) for k, v in s['converters'])]))
    for b in s['blocks']:
        lines.append('\t'.join(['B', str(b['id']), str(b['type'])]))
        for c in b['cmds']:
            lines.append('\t'.join(['C', str(c[0]), str(c[1]), '-' if c[2] is None else c[2]]))
for e in d['epds']:
    lines.append('\t'.join(['E', e['model'], str(e['type']), csv(e['palettes']), str(e['dataTxType']), str(e['width']), str(e['height']),
                            '1' if e['checkElectric'] else '0', str(e['busy']), str(e['busyNormal']), str(e['busyRefresh']),
                            '-' if e['profile'] is None else str(e['profile']), '-' if e['script'] is None else str(e['script'])]))
for k, v in d['map'].items():
    lines.append('\t'.join(['M', k, str(v)]))
open(os.path.join(OUT, 'epd_catalog.tsv'), 'w', encoding='utf-8', newline='\n').write('\n'.join(lines) + '\n')

blob = bytearray(b'PWR1')
blob += struct.pack('>i', len(d['profiles']))
for p in d['profiles']:
    nm = (p['name'] or '').encode('utf-8')
    blob += struct.pack('>i', len(nm)) + nm
    blob += bytes.fromhex(p['sampleIntervalBits'].zfill(16))
    blob += struct.pack('>i', len(p['datas']))
    for h in p['datas']:
        blob += struct.pack('>f', bits2d(h))
open(os.path.join(OUT, 'power_profiles.bin'), 'wb').write(bytes(blob))

# ---------------------------------------------------------------- re-read and compare
b = open(os.path.join(OUT, 'power_profiles.bin'), 'rb').read()
assert b[:4] == b'PWR1'
off = 4
n, = struct.unpack_from('>i', b, off); off += 4
for p in d['profiles']:
    ln, = struct.unpack_from('>i', b, off); off += 4
    assert b[off:off + ln].decode('utf-8') == (p['name'] or ''); off += ln
    assert b[off:off + 8].hex() == p['sampleIntervalBits'].zfill(16); off += 8
    cnt, = struct.unpack_from('>i', b, off); off += 4
    vals = struct.unpack_from('>%df' % cnt, b, off); off += 4 * cnt
    assert [float(v) for v in vals] == [bits2d(h) for h in p['datas']]
assert off == len(b)
txt = open(os.path.join(OUT, 'epd_catalog.tsv'), encoding='utf-8').read().splitlines()
assert sum(1 for l in txt if l.startswith('C\t')) == sum(len(bl['cmds']) for s in d['scripts'] for bl in s['blocks'])
print('OK: %d palettes, %d profiles (%d values), %d scripts (%d commands), %d EPDs, %d map entries' % (
    len(d['palettes']), len(d['profiles']), sum(len(p['datas']) for p in d['profiles']), len(d['scripts']),
    sum(len(bl['cmds']) for s in d['scripts'] for bl in s['blocks']), len(d['epds']), len(d['map'])))
print('sizes: catalog %d B, profiles %d B' % (os.path.getsize(os.path.join(OUT, 'epd_catalog.tsv')), len(b)))
