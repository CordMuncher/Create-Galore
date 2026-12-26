"""yard: draws ships as block models.

Coordinates while drawing: x = 0 is the centreline (port is -x with the bow north), y = 0 the lowest layer, z = 0 the bow, growing aft.
Ship.put(..., both=True) places a block and its mirror image across the centreline.
"""
import json, math, re, sys
sys.path.insert(0, '/root/lab')

DIRS = {'north': (0, -1), 'south': (0, 1), 'west': (-1, 0), 'east': (1, 0)}
CCW = {'north': 'west', 'west': 'south', 'south': 'east', 'east': 'north'}
OPP = {'north': 'south', 'south': 'north', 'east': 'west', 'west': 'east'}

def parse(s):
    m = re.fullmatch(r'([a-z0-9_:/.]+)(?:\[(.*)\])?', s)
    return m[1], dict(p.split('=') for p in m[2].split(',')) if m[2] else {}
def fmt(b, p): return b + ('[' + ','.join(f'{k}={p[k]}' for k in sorted(p)) + ']' if p else '')
def full(b): return b if ':' in b else 'minecraft:' + b

def mirror(s):
    """The state mirrored across the centreline (x to -x)."""
    b, p = parse(s); p = dict(p)
    for k in ('facing', 'horizontal_facing'):
        if p.get(k) in ('east', 'west'): p[k] = OPP[p[k]]
    if 'east' in p or 'west' in p: p['east'], p['west'] = p.get('west', p.get('east')), p.get('east', p.get('west'))
    if 'hinge' in p: p['hinge'] = {'left': 'right', 'right': 'left'}[p['hinge']]
    if p.get('shape', '').endswith('_left'): p['shape'] = p['shape'][:-4] + 'right'
    elif p.get('shape', '').endswith('_right'): p['shape'] = p['shape'][:-5] + 'left'
    if 'rotation' in p: p['rotation'] = str((16 - int(p['rotation'])) % 16)
    if p.get('corner', 'none') != 'none' and p.get('axis') == 'z':
        p['corner'] = p['corner'].replace('positive', 'x').replace('negative', 'positive').replace('x', 'negative')
    if p.get('type') in ('left', 'right') and 'chest' in b: p['type'] = {'left': 'right', 'right': 'left'}[p['type']]
    return fmt(b, p)

def turn(s, n):
    """The state turned n quarter turns clockwise seen from above."""
    b, p = parse(s); p = dict(p); n %= 4
    for _ in range(n):
        q = dict(p)
        for k in ('facing', 'horizontal_facing'):
            if p.get(k) in CCW: q[k] = OPP[CCW[p[k]]]
        if p.get('axis') in ('x', 'z'): q['axis'] = 'z' if p['axis'] == 'x' else 'x'
        for a, c in (('north', 'east'), ('east', 'south'), ('south', 'west'), ('west', 'north')):
            if a in p: q[c] = p[a]
        if 'rotation' in p: q['rotation'] = str((int(p['rotation']) + 4) % 16)
        p = q
    return fmt(b, p)

# ---------- fitting blocks to a smooth shape ----------
# Octants are numbered (ix, iy, iz) with bit = ix*4 + iy*2 + iz.
def octs(f): return frozenset((i, j, k) for i in (0, 1) for j in (0, 1) for k in (0, 1) if f(i, j, k))
def toward(d, i, k): dx, dz = DIRS[d]; return (i == (dx > 0)) if dx else (k == (dz > 0))
def stair_octs(facing, half, shape):
    base = 0 if half == 'bottom' else 1
    l = CCW[facing]
    def f(i, j, k):
        if j == base: return True
        a = toward(facing, i, k); b = toward(l, i, k)
        if shape == 'straight': return a
        if shape == 'outer_left': return a and b
        if shape == 'outer_right': return a and not b
        if shape == 'inner_left': return a or b
        return a or not b
    return octs(f)
STAIR = {(f, h, s): stair_octs(f, h, s) for f in DIRS for h in ('bottom', 'top') for s in ('straight', 'outer_left', 'outer_right', 'inner_left', 'inner_right')}
FULL = octs(lambda i, j, k: True); LOW = octs(lambda i, j, k: j == 0); HIGH = octs(lambda i, j, k: j == 1); NONE = frozenset()

def stair_shape(get, x, y, z):
    """Vanilla's rule for a stair's corner shape; get(x,y,z) gives ('stairs', facing, half) or something else."""
    _, f, h = get(x, y, z)
    def at(d): dx, dz = DIRS[d]; c = get(x + dx, y, z + dz); return c if c and c[0] == 'stairs' else None
    def can(d): c = at(d); return not c or c[1] != f or c[2] != h
    c = at(f)
    if c and c[2] == h and c[1] not in (f, OPP[f]) and can(OPP[c[1]]): return 'outer_left' if c[1] == CCW[f] else 'outer_right'
    c = at(OPP[f])
    if c and c[2] == h and c[1] not in (f, OPP[f]) and can(c[1]): return 'inner_left' if c[1] == CCW[f] else 'inner_right'
    return 'straight'

def curve(pts):
    """A smooth line through (z, value) points that never overshoots them (monotone cubic)."""
    pts = sorted(pts); n = len(pts); X = [p[0] for p in pts]; Y = [p[1] for p in pts]
    if n == 1: return lambda z: Y[0]
    d = [(Y[i + 1] - Y[i]) / (X[i + 1] - X[i]) for i in range(n - 1)]; m = [d[0]] + [0 if d[i - 1] * d[i] <= 0 else 2 * d[i - 1] * d[i] / (d[i - 1] + d[i]) for i in range(1, n - 1)] + [d[-1]]
    def f(z):
        if z <= X[0]: return Y[0]
        if z >= X[-1]: return Y[-1]
        i = max(j for j in range(n - 1) if X[j] <= z); h = X[i + 1] - X[i]; t = (z - X[i]) / h
        return (1 + 2 * t) * (1 - t) ** 2 * Y[i] + t * (1 - t) ** 2 * h * m[i] + t * t * (3 - 2 * t) * Y[i + 1] + t * t * (t - 1) * h * m[i + 1]
    return f
def smooth(v): return v if callable(v) else curve(v) if isinstance(v, (list, tuple)) else (lambda z: v)

class Hull:
    """A hull given by its lines, each a number, a function of z, or (z, value) points joined smoothly.
    plan: half width at the rail; keel: bottom height; sheer: rail height; bilge: how far above the keel the side is
    reached (small = flat-bottomed and wall-sided, the whole depth = a V); flat: half width of the flat bottom;
    turn: shape of the bilge (0.5 round, 1 straight V); flare: extra half width at the rail over the side below it."""
    def __init__(self, plan, keel, sheer, bilge=1, flat=0, turn=.6, flare=0):
        self.plan, self.keel, self.sheer, self.bilge, self.flat, self.turn, self.flare = map(smooth, (plan, keel, sheer, bilge, flat, turn, flare))
        self.z0, self.z1 = (min(p[0] for p in plan), max(p[0] for p in plan))
    def half(self, y, z):
        if z < self.z0 or z > self.z1: return -1
        k, s = self.keel(z), self.sheer(z)
        if y < k or y > s: return -1
        w = self.plan(z) - self.flare(z) * (1 - (y - k) / max(.01, s - k)); fl = min(self.flat(z), w); r = max(.01, min(self.bilge(z), s - k))
        return w if y - k >= r else fl + (w - fl) * ((y - k) / r) ** self.turn(z)
    def inside(self, x, y, z): return abs(x) <= self.half(y, z)

FAMILY = {}  # name of a full block -> (stairs, slab)
def family(b):
    b = full(b)
    if b in FAMILY: return FAMILY[b]
    r = b
    if r.endswith('_planks'): r = r[:-7]
    elif re.search(r'(bricks|tiles)$', r): r = r[:-1]
    elif r in ('minecraft:quartz_block', 'minecraft:purpur_block'): r = r[:-6]
    return (r + '_stairs', r + '_slab')

class Ship:
    def __init__(self, name): self.name, self.b, self.nbt, self.speeds, self.labels, self.links, self.own_links = name, {}, {}, [], [], [], True
    def put(self, x, y, z, s, both=False, over=True):
        if s is None:
            self.b.pop((x, y, z), None)
            if both: self.b.pop((-x, y, z), None)
            return
        s = full(s)
        if over or (x, y, z) not in self.b: self.b[x, y, z] = s
        if both and x != 0 and (over or (-x, y, z) not in self.b): self.b[-x, y, z] = mirror(s)
    def both(self, x, y, z, s, over=True): self.put(x, y, z, s, True, over)
    def get(self, x, y, z): return self.b.get((x, y, z))
    def box(self, x0, y0, z0, x1, y1, z1, s, both=False, over=True):
        for x in range(min(x0, x1), max(x0, x1) + 1):
            for y in range(min(y0, y1), max(y0, y1) + 1):
                for z in range(min(z0, z1), max(z0, z1) + 1): self.put(x, y, z, s, both, over)
    def rows(self, y, z, x, text, key, both=False):
        """Rows of characters: text lines run aft from z, characters run to starboard from x."""
        for dz, line in enumerate(text.strip('\n').split('\n')):
            for dx, c in enumerate(line):
                if c in key: self.put(x + dx, y, z + dz, key[c], both)

    def loft(self, hull, mat, hold=True, thick=1, min_oct=2, calm=.5, gap=1.5):
        """Fits blocks, stairs and slabs to the hull's lines and hollows it. mat(x, y, z) names the full block for a cell.
        Returns the open cells inside: {(x, z): (lowest y, highest y)}."""
        S = {}
        zs = range(math.floor(hull.z0), math.ceil(hull.z1) + 1)
        top = max(hull.sheer(z / 2) for z in range(2 * math.floor(hull.z0), 2 * math.ceil(hull.z1) + 1)); low = min(hull.keel(z / 2) for z in range(2 * math.floor(hull.z0), 2 * math.ceil(hull.z1) + 1))
        wid = max(hull.plan(z / 2) for z in range(2 * math.floor(hull.z0), 2 * math.ceil(hull.z1) + 1))
        for z in zs:
            for y in range(math.floor(low), math.ceil(top) + 1):
                for x in range(-math.ceil(wid) - 1, math.ceil(wid) + 2):
                    o = octs(lambda i, j, k: hull.inside(x - .25 + i * .5, y + .25 + j * .5, z + .25 + k * .5))
                    if len(o) >= min_oct: S[x, y, z] = o
        solid = lambda x, y, z: len(S.get((x, y, z), ())) >= 4
        inner = set()
        if hold:
            for (x, y, z), o in S.items():
                if len(o) == 8 and all(solid(x + a, y, z + c) for a in range(-thick, thick + 1) for c in range(-thick, thick + 1) if abs(a) + abs(c) <= thick) and all(solid(x, y - k, z) for k in range(1, thick + 1)): inner.add((x, y, z))
            # The hold is open to the deck: nothing may hang over it inside the hull.
        shell = {c: o for c, o in S.items() if c not in inner}
        kind = {}
        def get(x, y, z): return kind.get((x, y, z))
        def real(c):
            k = kind.get(c)
            if k is None: return NONE
            if k[0] == 'full': return FULL
            if k[0] == 'slab': return LOW if k[1] == 'bottom' else HIGH
            return STAIR[k[1], k[2], stair_shape(get, *c)]
        def cost(c):
            t = shell.get(c)
            if t is None: return 0
            r = real(c); x, y, z = c; v = 0; k0 = kind.get(c)
            for o in t ^ r:
                i, j, k = o
                # An octant that touches the hold barely shows; the ones on the outside carry the shape.
                near = any(n in inner for n in ((x + (1 if i else -1), y, z), (x, y, z + (1 if k else -1)), (x, y + (1 if j else -1), z)))
                v += .3 if near else gap if o in t else 1.0
            if k0 is None and len(t) >= 4: v += 2
            touches = any((x + a, y, z + d) in inner for a, d in DIRS.values())
            k = kind.get(c)
            if touches and (k is None or k[0] == 'slab'): v += 6   # the side of a hold must seal
            if (x, y + 1, z) in inner and (k is None or k == ('slab', 'top')): v += 6
            if k and k[0] == 'stairs': v += .12
            if k and k[0] == 'slab': v += .06
            # Strakes run on: a block unlike the one before or after it costs a little.
            for d in (-1, 1):
                n = (x, y, z + d)
                if n in shell and kind.get(n) != k: v += calm / 2
            return v
        for c, o in shell.items(): kind[c] = ('full',) if len(o) >= 6 else ('slab', 'bottom') if len(o) >= 3 else None
        options = [None, ('full',), ('slab', 'bottom'), ('slab', 'top')] + [('stairs', f, h) for f in DIRS for h in ('bottom', 'top')]
        order = sorted((c for c in shell if c[0] <= 0), key=lambda c: (c[1], c[2], -c[0]))
        def flip(k): return ('stairs', OPP[k[1]] if k[1] in ('east', 'west') else k[1], k[2]) if k and k[0] == 'stairs' else k
        def setk(c, k):
            kind[c] = k
            if c[0]: kind[-c[0], c[1], c[2]] = flip(k)
        for sweep in range(6):
            changed = 0
            for c in order:
                x, y, z = c
                if len(shell[c]) == 8 and sweep == 0 and kind[c] == ('full',): continue
                group = [n for n in (c, (x - 1, y, z), (x + 1, y, z), (x, y, z - 1), (x, y, z + 1)) if n in shell]
                old = kind[c]; best, bk = None, None
                for k in options:
                    if c[0] == 0 and k and k[0] == 'stairs' and k[1] in ('east', 'west'): continue
                    setk(c, k); v = sum(cost(n) for n in group)
                    if best is None or v < best - 1e-9: best, bk = v, k
                setk(c, bk); changed += bk != old
            if not changed: break
        for c, k in kind.items():
            if k is None: continue
            m = mat(*c)
            if m is None: continue
            st, sl = family(m)
            self.put(*c, m if k[0] == 'full' else f'{sl}[type={k[1]}]' if k[0] == 'slab' else f'{st}[facing={k[1]},half={k[2]},shape={stair_shape(get, *c)}]')
        cols = {}
        for x, y, z in inner: a, b = cols.get((x, z), (99, -99)); cols[x, z] = (min(a, y), max(b, y))
        self.inner = inner
        return cols

    def strakes(self, hull, mat, stem=None, cap=None, soften=0, hold=True, floor=None, under=True, fill=None):
        """Builds a hull layer by layer as a shipwright in Minecraft would: whole blocks along each strake, upside-down
        stairs under every overhang, stairs where a strake steps in, a raked stem and a rail that follows the sheer.
        mat(x, y, z) names a full block; stem and cap name the stem post's and the rail's block. Returns the hold."""
        Z = range(math.floor(hull.z0), math.ceil(hull.z1)); lo = min(hull.keel(z / 2) for z in range(2 * Z[0], 2 * Z[-1] + 3)); hi = max(hull.sheer(z / 2) for z in range(2 * Z[0], 2 * Z[-1] + 3))
        Y = range(math.floor(lo), math.ceil(hi)); hb = {(y, z): hull.half(y + .5, z + .5) for y in Y for z in Z}
        solid = {(x, y, z) for (y, z), w in hb.items() if w >= 0 for x in range(-int(w + 1e-6), int(w + 1e-6) + 1)}
        inner = {c for c in solid if hold and all(n in solid for n in ((c[0] - 1, c[1], c[2]), (c[0] + 1, c[1], c[2]), (c[0], c[1], c[2] - 1), (c[0], c[1], c[2] + 1), (c[0], c[1] - 1, c[2])))}
        # The hold stays open upward: a cell under hull is not hold.
        inner = {c for c in inner if (c[0], c[1] + 1, c[2]) in inner or (c[0], c[1] + 1, c[2]) not in solid}
        for _ in Y: inner = {c for c in inner if (c[0], c[1] + 1, c[2]) in inner or (c[0], c[1] + 1, c[2]) not in solid}
        put = lambda c, s: self.put(*c, s, both=True)
        tops = {z: max((y for y in Y if (0, y, z) in solid), default=None) for z in Z}
        def tops_at(x, z): return max((y for y in Y if (abs(x), y, z) in solid or (abs(x) - 1, y, z) in solid), default=0)
        raw = mat; mat = lambda x, y, z: raw(x, y, z, tops_at(x, z) - y)
        def stairs(c, m, f, half): put(c, f'{family(m)[0]}[facing={f},half={half}]')
        shell = solid - inner
        front = {y: min((c[2] for c in solid if c[1] == y and c[0] == 0), default=None) for y in Y}
        for c in shell:
            x, y, z = c
            if x < 0: continue
            m = mat(*c)
            if m is None: continue
            below = (x, y - 1, z) in solid; out = (x + 1, y, z) not in solid; fore = (x, y, z - 1) not in solid; aft = (x, y, z + 1) not in solid
            if under and not below and y > min(Y) and (out or fore or aft) and x + (fore or aft) > 0 and any((a, y - 1, b) in solid for a, b in ((x - 1, z), (x, z + 1), (x, z - 1), (x - 1, z + 1), (x - 1, z - 1))):
                stairs(c, m, 'west' if out and x > 0 and not (fore and (x - 1, y - 1, z) not in solid and (x, y - 1, z + 1) in solid) else 'south' if fore else 'north', 'top')
            else: put(c, m)
        if soften:
            for (y, z), w in hb.items():
                x = int(w + 1e-6) + 1
                if w < 0 or w < x - soften or (x, y, z) in solid: continue
                m = mat(x, y, z)
                if m is None or (x - 1, y, z) not in solid: continue
                half = 'top' if (x, y - 1, z) not in solid else 'bottom'
                if (x, y, z + 1) in solid: stairs((x, y, z), m, 'south', half)
                elif (x, y, z - 1) in solid: stairs((x, y, z), m, 'north', half)
        if stem:
            ys = [y for y in Y if front[y] is not None]
            for y in ys:
                z = front[y] - 1; low = front.get(y - 1)
                if low is None or low <= front[y]: self.put(0, y, z, stem)
                else:
                    for k in range(z, low - 1): self.put(0, y, k, f'{family(stem)[0]}[facing=south,half=top]' if k == z else stem, over=k == z)
        self.rail = {}
        rim = {(x, z): tops_at(x, z) for x, y, z in shell if y == tops_at(x, z) and any((x + a, y, z + b) not in solid for a, b in DIRS.values())}
        self.rim = rim
        if cap:
            # One rail runs right round: slabs on level stretches, a stair where the sheer climbs a block.
            for (x, z), y in rim.items():
                if x < 0: continue
                up = [d for d, (a, b) in DIRS.items() if rim.get((x + a, z + b), y) == y + 1]
                self.rail[x, z] = y + 1; self.rail[-x, z] = y + 1
                put((x, y + 1, z), f'{family(cap)[0]}[facing={up[0]},half=bottom]' if up else f'{family(cap)[1]}[type=bottom]')
        self.inner = inner; self.solid = solid; self.hull = hull
        return inner

    def shapes(self):
        """Sets every stair's corner shape by vanilla's rule, as the game will."""
        def get(x, y, z):
            s = self.b.get((x, y, z))
            if not s or '_stairs[' not in s: return None
            p = parse(s)[1]; return ('stairs', p['facing'], p.get('half', 'bottom')) if p.get('facing') in DIRS else None
        for c, s in list(self.b.items()):
            if get(*c): b, p = parse(s); p['shape'] = stair_shape(get, *c); p.setdefault('half', 'bottom'); self.b[c] = fmt(b, p)

    def add(self, other, x=0, y=0, z=0, mirrored=False, over=True, swap=None):
        """Sets another drawing into this one; swap renames blocks ({'spruce': 'dark_oak'})."""
        for (a, b, c), s in other.b.items():
            if swap:
                for k, v in swap.items(): s = s.replace(k, v)
            self.put(x + (-a if mirrored else a), y + b, z + c, mirror(s) if mirrored else s, over=over)

    def size(self):
        X, Y, Z = zip(*self.b); return min(X), min(Y), min(Z), max(X) - min(X) + 1, max(Y) - min(Y) + 1, max(Z) - min(Z) + 1
    def cell(self, x, y, z): a = self.size(); return [x - a[0], y - a[1], z - a[2]]
    def model(self):
        """build_model's input: palette and layers."""
        self.shapes(); x0, y0, z0, w, h, l = self.size()
        ids = {}; chars = 'ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789!#$%&()*+,-/:;<=>?@^_{|}~'
        grid = [[['.'] * w for _ in range(l)] for _ in range(h)]
        for (x, y, z), s in sorted(self.b.items(), key=lambda e: (e[0][1], e[0][2], e[0][0])):
            if s not in ids: ids[s] = chars[len(ids)] if len(ids) < len(chars) else None
            grid[y - y0][z - z0][x - x0] = ids[s]
        return dict(title=self.name, size_x=w, size_y=h, size_z=l, palette=ids, grid=grid)
    def world(self):
        """{(x, y, z): state} from 0,0,0, for the renderer."""
        self.shapes(); x0, y0, z0, *_ = self.size(); return {(x - x0, y - y0, z - z0): s for (x, y, z), s in self.b.items()}

# ---------- the Book's own tool, and pictures ----------
DYES = 'white orange magenta light_blue yellow lime pink gray light_gray cyan purple blue brown green red black'.split()
def own_links(links):
    """The same links with each frequency pair swapped for a pair drawn at random."""
    import random
    new = {}
    for _, a, b in links:
        while (a, b) not in new:
            c = (random.choice(DYES) + '_dye', random.choice(DYES) + '_wool')
            if c not in new.values(): new[a, b] = c
    return [(p, *new[a, b]) for p, a, b in links]
def book(ship, **k):
    """Builds the drawing with the Book's build_model and returns its report."""
    import book as B
    m = ship.model(); pal = []; blocks = []; name = re.sub(r'\W+', '_', ship.name.lower()).strip('_')
    # The palette holds 60 blocks at most; the rarest states go in as single blocks.
    count = {}
    for s in ship.b.values(): count[s] = count.get(s, 0) + 1
    keep = set(sorted(count, key=lambda s: -count[s])[:60]); chars = 'ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789'
    key = {s: chars[i] for i, s in enumerate(sorted(keep, key=lambda s: -count[s]))}
    strip = lambda s: re.sub(r',?shape=(straight|outer_\w+|inner_\w+)', '', s).replace('[,', '[').replace('[]', '') if '_stairs' in s else s
    x0, y0, z0, w, h, l = ship.size(); layers = [[['.'] * w for _ in range(l)] for _ in range(h)]
    for (x, y, z), s in ship.b.items():
        if s in key: layers[y - y0][z - z0][x - x0] = key[s]
        else: blocks.append(dict(block=strip(s), x=x - x0, y=y - y0, z=z - z0, x2=x - x0, y2=y - y0, z2=z - z0, shape='box'))
    # Two ships on one frequency drive each other from up to 256 blocks away, so every print gets a pair of its own.
    if ship.own_links: ship.links = own_links(ship.links)
    args = dict(title=ship.name, size_x=w, size_y=h, size_z=l, palette=[dict(key=c, block=strip(s)) for s, c in key.items()], layers=[[''.join(r) for r in ly] for ly in layers],
                blocks=blocks, speeds=ship.speeds, links=[dict(x=x - x0, y=y - y0, z=z - z0, first=a, second=b) for (x, y, z), a, b in ship.links], labels=ship.labels, **k)
    if not getattr(book, 'open', False): B.ask(); book.open = True
    p = f'{B.W}/{name}.txt.nbt'
    import os
    for f in (p, p + '.json'):
        if os.path.exists(f): os.remove(f)
    return name, B.model(name, **args)
def report(text):
    """The lines of the Book's check that matter."""
    want = re.compile(r'PROBLEM|Mass |Floats|Top speed|Turns at|Turn|weakest|Weakest|hold|Under water|Ballast|sail|Sail|rolls|bow|refus|must|can.t|not ', re.I); out = []
    for ln in text.split('\n'):
        if ln.startswith('- ') and want.search(ln) and not ln.startswith('- create') and 'Turning with it' not in ln: out.append(ln[:420])
        elif 'PROBLEM' in ln or not text.startswith(('Draft', 'Built')): out.append(ln[:600])
    return '\n'.join(out)
def picture(name, out=None, water=None, views=((38, 22), (218, 22)), **k):
    sys.path.insert(0, '/root/lab/tools'); import mcr, book as B
    m = json.load(open(f'{B.W}/{name}.txt.nbt.json')) if isinstance(name, str) else name.world()
    out = out or f'{B.W}/{name}.png'; mcr.render(m, out, views=views, water=water, **k); return out
def trial(ship, draft, do=(), ticks=600, limit=40, **k):
    """A sea trial's spec for a drawing: its glue is set and its Swivel Bearings are assembled as a player would."""
    ops = []
    for a, b in getattr(ship, 'glue', []): ops.append(dict(t=2, op='glue', pos=ship.cell(*a), to=ship.cell(*b)))
    if getattr(ship, 'swivel', None): ops += [dict(t=6, op='swivel', pos=ship.cell(*ship.swivel)), dict(t=4, op='limit', v=limit)]
    name = re.sub(r'\W+', '_', ship.name.lower()).strip('_')
    return dict(nbt=f'/root/lab/out/{name}.txt.nbt', draft=draft, ticks=ticks, do=ops + list(do), **k)
