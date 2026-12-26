"""Reads and writes compressed NBT, keeping every tag's type: a compound is {name: (type, value)}, a list (type, [values])."""
import gzip, struct
F = {1: '>b', 2: '>h', 3: '>i', 4: '>q', 5: '>f', 6: '>d'}; ARR = {7: '>b', 11: '>i', 12: '>q'}
def load(path):
    b = gzip.open(path).read(); at = 0
    def num(f):
        nonlocal at; v = struct.unpack_from(f, b, at)[0]; at += struct.calcsize(f); return v
    def text():
        nonlocal at; n = num('>H'); v = b[at:at + n]; at += n; return v
    def value(t):
        if t in F: return num(F[t])
        if t in ARR: return [num(ARR[t]) for _ in range(num('>i'))]
        if t == 8: return text()
        if t == 9: k = num('>b'); return (k, [value(k) for _ in range(num('>i'))])
        d = {}
        while (k := num('>b')): n = text().decode(); d[n] = (k, value(k))
        return d
    num('>b'); text(); return value(10)
def save(root, path):
    out = bytearray()
    def text(s): s = s.encode() if isinstance(s, str) else s; out.extend(struct.pack('>H', len(s)) + s)
    def value(t, v):
        if t in F: out.extend(struct.pack(F[t], v))
        elif t in ARR: out.extend(struct.pack('>i', len(v)) + b''.join(struct.pack(ARR[t], x) for x in v))
        elif t == 8: text(v)
        elif t == 9:
            out.extend(struct.pack('>bi', v[0], len(v[1])))
            for x in v[1]: value(v[0], x)
        else:
            for n, (k, x) in v.items(): out.append(k); text(n); value(k, x)
            out.append(0)
    out.append(10); text(''); value(10, root)
    with open(path, 'wb') as f: f.write(gzip.compress(bytes(out), mtime=0))
def states(root):
    """The palette as text: name[property=value,...]."""
    r = []
    for p in root['palette'][1][1]:
        q = p.get('Properties'); r.append(p['Name'][1].decode() + ('[' + ','.join(f'{k}={v[1].decode()}' for k, v in sorted(q[1].items())) + ']' if q else ''))
    return r
def park(root):
    """Sets every inverted Throttle Lever to its stopped end (State 15); returns how many."""
    names = states(root); n = 0
    for b in root['blocks'][1][1]:
        s = names[b['state'][1]]
        if s.startswith('simulated:throttle_lever') and 'inverted=true' in s:
            t = b.setdefault('nbt', (10, {}))[1]; t['State'] = (3, 15); t.setdefault('id', (8, b'simulated:throttle_lever')); n += 1
    return n
def parked(src, dst):
    """Copies a schematic with its Throttle Levers at stop, which build_model can't set."""
    r = load(src); park(r); save(r, dst)
