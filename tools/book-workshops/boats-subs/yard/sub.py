"""Submarine hulls and their working parts. Bow at low z, x = 0 the centreline, the pilot looks toward -z."""
from rig import *

class Body:
    """A closed hull given by its lines: half width, top and bottom height along z (numbers, functions or (z, value) points),
    and the roundness of its section (2 an ellipse, 3 and more boxier)."""
    def __init__(self, z0, z1, wide, top, bottom, n=2.2):
        self.z0, self.z1, self.wide, self.top, self.bottom, self.n = z0, z1, smooth(wide), smooth(top), smooth(bottom), smooth(n)
    def inside(self, x, y, z):
        if not self.z0 <= z <= self.z1: return False
        w, t, b, n = self.wide(z), self.top(z), self.bottom(z), self.n(z); h = (t - b) / 2; c = (t + b) / 2
        return w > 0 and h > 0 and (abs(x) / w) ** n + (abs(y - c) / h) ** n <= 1
def blocks():
    blocks.d = getattr(blocks, 'd', None) or json.load(open('/root/lab/blocks.json')); return blocks.d
def fit(body, x, y, z): return octs(lambda i, j, k: body.inside(x - .25 + i * .5, y + .25 + j * .5, z + .25 + k * .5))

def shell(s, bodies, mat, fair=True, calm=1, least=2):
    """Draws a pressure hull: whole blocks one thick (they seal and hold the depth) with the inside left open, and stairs and slabs laid on
    the outside where the curve steps. mat(x, y, z) names the full block of a cell. Bodies melt into one another. Sets
    s.inner (the open cells) and s.solid; returns s.inner."""
    lo = lambda f, b, g: g(f(b.z0 + i * (b.z1 - b.z0) / 40) for i in range(41))
    S = {}
    for b in bodies:
        w = math.ceil(lo(b.wide, b, max)) + 1
        for z in range(math.floor(b.z0) - 1, math.ceil(b.z1) + 1):
            for y in range(math.floor(lo(b.bottom, b, min)) - 1, math.ceil(lo(b.top, b, max)) + 1):
                for x in range(-w, w + 1):
                    o = fit(b, x, y, z)
                    if o: S[x, y, z] = S.get((x, y, z), frozenset()) | o
    full_ = {c for c, o in S.items() if len(o) >= 6}
    # A lone block sticking out of the curve goes.
    six = lambda x, y, z: ((x - 1, y, z), (x + 1, y, z), (x, y - 1, z), (x, y + 1, z), (x, y, z - 1), (x, y, z + 1))
    for _ in range(2): full_ = {c for c in full_ if sum(n in full_ for n in six(*c)) > 2 or c[0] == 0}
    inner = {(x, y, z) for x, y, z in full_ if all(n in full_ for n in ((x - 1, y, z), (x + 1, y, z), (x, y - 1, z), (x, y + 1, z), (x, y, z - 1), (x, y, z + 1)))}
    for c in full_ - inner:
        m = mat(*c)
        if m: s.put(*c, m)
    s.inner, s.solid, s.skin = inner, full_, {}
    has = lambda m: m and family(m)[0] in blocks()
    if fair: fairing(s, {c: o for c, o in S.items() if c not in full_ and len(o) >= least and has(mat(*c))}, full_, mat, calm)
    return inner

def rests(c, k, full_):
    """A step belongs on a shoulder of the hull: on (or under) a hull block, against a hull block that is an edge itself, with
    its low side and its flanks open to the sea. Anywhere else it reads as a pit or a wart."""
    x, y, z = c; u = -1 if k[-1] == 'bottom' else 1
    if (x, y + u, z) not in full_: return False
    if k[0] == 'slab': return True
    a, b = DIRS[k[1]]; open_ = lambda p, q, r: (p, q, r) not in full_
    return (x + a, y, z + b) in full_ and open_(x + a, y - u, z + b) and open_(x - a, y, z - b) and (open_(x + b, y, z + a) or open_(x - b, y, z - a))
def fairing(s, part, full_, mat, calm=1):
    """Stairs and slabs on the outside of a hull, each the shape that comes closest to the curve through its cell."""
    kind = {c: ('full',) for c in full_}
    get = lambda x, y, z: kind.get((x, y, z)); busy = full_ | set(part)
    def real(c):
        k = kind.get(c)
        if k is None: return NONE
        return FULL if k[0] == 'full' else (LOW if k[1] == 'bottom' else HIGH) if k[0] == 'slab' else STAIR[k[1], k[2], stair_shape(get, *c)]
    def cost(c):
        t = part.get(c)
        if t is None: return 0
        r = real(c); v = len(t - r) + .8 * len(r - t); k = kind.get(c); x, y, z = c
        if k: v += .3 + (.12 if k[0] == 'stairs' else 0)
        for d in (-1, 1):
            if (x, y, z + d) in part and kind.get((x, y, z + d)) != k: v += calm / 2
        return v
    options = [None, ('slab', 'bottom'), ('slab', 'top')] + [('stairs', f, h) for f in DIRS for h in ('bottom', 'top')]
    flip = lambda k: ('stairs', OPP[k[1]] if k[1] in ('east', 'west') else k[1], k[2]) if k and k[0] == 'stairs' else k
    order = sorted((c for c in part if c[0] <= 0), key=lambda c: (c[1], c[2], -c[0]))
    for sweep in range(6):
        changed = 0
        for c in order:
            x, y, z = c; near = [n for n in (c, (x - 1, y, z), (x + 1, y, z), (x, y, z - 1), (x, y, z + 1)) if n in part]; old = kind.get(c); best = None
            for k in options:
                if x == 0 and k and k[0] == 'stairs' and k[1] in ('east', 'west'): continue
                # A step leans on the hull: a stair's tall side against it, a slab on it or under it.
                if k and (not rests(c, k, full_) or (x, y + (1 if k[-1] == 'bottom' else -1), z) in busy): continue
                kind[c] = k; kind[-x, y, z] = flip(k); v = sum(map(cost, near))
                if best is None or v < best[0] - 1e-9: best = (v, k)
            kind[c] = best[1]; kind[-x, y, z] = flip(best[1]); changed += best[1] != old
        if not changed: break
    for c in part:
        k = kind.get(c); m = mat(*c)
        if not k or not m: continue
        st, sl = family(m)
        s.put(*c, f'{sl}[type={k[1]}]' if k[0] == 'slab' else f'{st}[facing={k[1]},half={k[2]}]', over=False); s.skin[c] = k

# ---------- working parts ----------
PIPE = 'create:fluid_pipe'
def shoulders(s, m, z0, z1, y0, y1, skip=()):
    """Rounds the long edges of a straight hull: a stair in every open cell that lies on one hull block and against another, on both
    sides. Cells in `skip` (as (|x|, y, z)) stay open, such as the one in front of a vent."""
    for z in range(z0, z1 + 1):
        for y in range(y0, y1 + 1):
            for x in range(1, 12):
                if (x, y, z) in skip: continue
                f = lambda c: c in s.b and blocks().get(parse(s.b[c])[0], {}).get('full')
                if all((d * x, y, z) not in s.b and (d * x, y, z) not in s.solid and f((d * x, y - 1, z)) and f((d * (x - 1), y, z)) and (d * (x + 1), y, z) not in s.solid for d in (-1, 1)):
                    n = family(m(x, y, z) if callable(m) else m)[0]
                    s.put(x, y, z, f'{n}[facing=west,half=bottom]'); s.put(-x, y, z, f'{n}[facing=east,half=bottom]'); break
def drop(s, x, y, z):
    """A pipe straight down from (x, y, z) to the hull's skin, and a Ballast Vent in the skin where it ends."""
    while (x, y, z) in s.inner: s.put(x, y, z, PIPE); y -= 1
    s.put(x, y, z, 'create_submarine:ballast_vent'); return y
def air_plant(s, x, y, z, m=1):
    """Life support, 3 wide (x to x + 2m), 5 long (z to z + 4), standing on height y with one layer under the floor. Engine,
    Electrolyzer and a cogwheel in line; one pump brings sea water from a vent, the other sends oxygen to the Diffuser beside
    its lever. Keep the cells over the Electrolyzer and the Diffuser empty: a block there breaks them."""
    P = lambda a, b, c, t: s.put(x + a * m, y + b, z + c, t)
    P(0, 0, 0, 'simulated:red_portable_engine[facing=south]'); P(0, 0, 1, 'create_submarine:electrolyzer[facing=south,alternator=true]'); P(0, 0, 2, 'create:cogwheel[axis=z]')
    P(1, 0, 2, 'create:mechanical_pump[facing=north]'); P(1, 0, 1, PIPE); P(1, 0, 3, PIPE); drop(s, x + 2 * m, y, z + 3)
    P(0, -1, 2, 'create:mechanical_pump[facing=south]'); P(0, -1, 1, PIPE); P(0, -1, 3, PIPE)
    P(0, 0, 3, 'create_submarine:oxygene_diffuser'); P(0, 0, 4, 'lever[face=floor,facing=north,powered=true]')
    s.keep = getattr(s, 'keep', []) + [(x, y + 1, z + 1), (x, y + 1, z + 3)]; s.electrolyzer = (x, y, z + 1); s.diffuser = (x, y, z + 3)
def out(s, x, y, z, d):
    """A pipe straight out to the side (d = -1 or 1) to a Ballast Vent in the skin. The skin there must stay under the surface."""
    while (x, y, z) in s.inner: s.put(x, y, z, PIPE); x += d
    s.put(x, y, z, 'create_submarine:ballast_vent')
def ballast_plant(s, x, y, z, m=1, feed=(), side=0):
    """Ballast drive, 3 wide (x to x + 2m), 2 high (y, y + 1), 4 long: an engine geared up twice turns one Pump Controller at 128
    RPM, four times the flow of one on the engine's own shaft (a second pump beside the first halves the flow instead). The
    pipe ahead of the pump feeds the tanks through the cells of `feed`; the one behind it runs to a vent: straight down, or out to
    the side when side is -1 or 1."""
    s.put(x, y, z, 'simulated:red_portable_engine[facing=south]'); s.put(x, y, z + 1, 'create:large_cogwheel[axis=z]')
    s.put(x + m, y + 1, z + 1, 'create:cogwheel[axis=z]'); s.put(x + m, y + 1, z + 2, 'create:large_cogwheel[axis=z]')
    s.put(x + 2 * m, y, z + 2, 'create_submarine:pump_controller[facing=south]'); s.put(x + 2 * m, y, z + 1, PIPE)
    for c in feed: s.put(*c, PIPE)
    out(s, x + 2 * m, y, z + 3, side) if side else drop(s, x + 2 * m, y, z + 3)
def tanks(s, cells, vent=None):
    """Ballast Tanks, side by side so that they share their water. The sea comes to their middle when the submarine is up, so their height
    sets how high it rides. A pipe gives a tank only 324 mB/s unless a Ballast Vent touches the tanks: `vent` is a hull cell next
    to one of them, and the pump then fills them as fast as it turns."""
    for c in cells: s.put(*c, 'create_submarine:ballast_tank')
    if vent: s.put(*vent, 'create_submarine:ballast_vent')
    s.tanks = len(cells)
def twin_drive(s, y, z, z1, xe=3, xs=2, size=3, px=3, py=None, thr=('red_dye', 'red_dye'), left=('lime_dye', 'red_dye'), right=('red_dye', 'lime_dye'), engine='red', wheel=True):
    """Two propeller squares at z1, one each side, steered by slowing one of them. Per side: engine at xe, y, z; its Analog
    Transmission behind it with the throttle's receiver on top and the wheel's below (wheel=False leaves that out, for a boat with a rudder); a cogwheel at xs and an encased shaft aft to z1."""
    py = y + 1 if py is None else py; r = range(-(size // 2), size - size // 2)
    for d, side in ((-1, left), (1, right)):
        s.put(d * xe, y, z, f'simulated:{engine}_portable_engine[facing=south]'); s.put(d * xe, y, z + 1, 'simulated:analog_transmission[axis=z]'); s.put(d * xs, y, z + 1, 'create:cogwheel[axis=z]')
        link(s, d * xe, y + 1, z + 1, 'up', True, *thr); 
        if wheel: link(s, d * xe, y - 1, z + 1, 'down', True, *side)
        for k in range(z + 2, z1): s.put(d * xs, y, k, 'create:andesite_encased_shaft[axis=z]')
        for a in r:
            for b in r: s.put(d * px + a, py + b, z1, 'create_submarine:submarine_propeller[facing=south,reversed=true]')
def helm(s, y, z, steer=True, sender=None, thr=('red_dye', 'red_dye'), left=('lime_dye', 'red_dye'), right=('red_dye', 'lime_dye')):
    """The pilot's place, 5 wide and 2 deep, on a floor whose top is at y: the wheel at (0, y, z) with a comparator and its sender each
    side (steer=True), and beside the pilot, who stands at z + 1, the Throttle Lever and the Onboard Computer. The lever's Redstone Link
    stands beside it at x = 2; in a narrower room give another cell that touches the lever as sender = (x, y, z, facing)."""
    s.put(0, y, z, 'simulated:steering_wheel[facing=south,on_floor=true]')
    if steer:
        for d, f, o, fr in ((-1, 'west', 'east', left), (1, 'east', 'west', right)):
            s.put(d, y, z, f'comparator[facing={o},mode=compare,powered=false]'); link(s, 2 * d, y, z, f, False, *fr)
    s.put(1, y, z + 1, 'simulated:throttle_lever[face=floor,facing=south,inverted=true]'); link(s, *(sender or (2, y, z + 1, 'east')), False, *thr)
    s.put(-1, y, z + 1, 'create_submarine:command_sub[facing=south]')
def wall(s, z, m, doors=(), wood='spruce'):
    """A bulkhead across the hull at z, with doors given as (x, y)."""
    gap = {(x, y + h) for x, y in doors for h in (0, 1)}
    for x, y, c in sorted(s.inner):
        if c == z and (x, y) not in gap: s.put(x, y, z, m)
    for x, y in doors:
        for h, half in enumerate(('lower', 'upper')): s.put(x, y + h, z, f'{wood}_door[facing=north,half={half},hinge=left,open=false]')
def lay(s, y, z, x, text, key):
    """Furniture from rows of characters: rows run aft from z, characters to starboard from x; '.' leaves a cell as it is."""
    s.rows(y, z, x, text, key)
def floor(s, y, m, z0=-99, z1=99):
    for x, h, z in sorted(s.inner):
        if h == y and z0 <= z <= z1: s.put(x, y, z, m, over=False)

# ---------- sea trials ----------
def dive_trials(s, draft, deep=15, bow='north'):
    """Three runs of a submarine: at the surface (straight, then both helms), under water at depth, and down and up again."""
    # (A printed Throttle Lever starts at full ahead, so the trial pulls it back first.)
    f = [dict(op='fuel'), dict(t=5, op='throttle_lever', v=0), dict(t=20, op='electrolyzer')]
    k = dict(log=20, limit=40 if getattr(s, 'swivel', None) else 180)
    turn = (lambda a: a) if getattr(s, 'swivel', None) else (lambda a: a * 4.5)
    return {
        'surf': trial(s, draft, f + [dict(t=420, op='throttle_lever', v=15), dict(t=640, op='wheel', angle=turn(-40)), dict(t=800, op='wheel', angle=turn(40))], 960, **k),
        'deep': trial(s, draft, f + [dict(t=60, op='computer', depth=deep, mode=2), dict(t=1000, op='throttle_lever', v=15), dict(t=1200, op='wheel', angle=turn(-40))], 1360, **k),
        'up': trial(s, draft, f + [dict(t=60, op='computer', depth=deep, mode=2), dict(t=1000, op='computer', depth=0, mode=2)], 1500, **k)}
def table(r, step=4):
    import book as B
    for n in r: print('==', n); B.show(r[n], step, keys=('t', 'water', 'pitch', 'roll', 'speed', 'slip', 'rise', 'turn', 'dry', 'wet', 'sub', 'fill'))
def balance(s, thrust=None, water=None):
    """Where a submarine's weight and its drag sit: (mass, centre of mass, wet volume, centre of drag), all in drawing coordinates.
    The sea drags on every block below the surface by its volume, those inside the dry hull too, so the propellers must push level with the middle of the wet blocks: T x arm
    against 0.8 x inertia gives the pitch at speed, also worked out when thrust = (force, height) is given."""
    M = 0; c = [0, 0, 0]; V = 0; d = [0, 0, 0]; I = 0; F = {c for c, n in s.b.items() if blocks().get(parse(n)[0], {}).get('full')}; dry = {(x, y, z) for x, y, z in s.b if all(n in F for n in ((x - 1, y, z), (x + 1, y, z), (x, y - 1, z), (x, y + 1, z), (x, y, z - 1), (x, y, z + 1)))}
    vol = lambda n: .5 if '_slab' in n and 'type=double' not in n else .75 if '_stairs' in n else .2 if any(k in n for k in ('fence', 'wall', 'pane', 'trapdoor', 'rod', 'ladder', 'rail', 'chain', 'lever', 'link')) else 1
    for (x, y, z), n in s.b.items():
        m = blocks().get(parse(n)[0], {}).get('mass', 1) or 0; M += m
        for i, v in enumerate((x + .5, y + .5, z + .5)): c[i] += m * v
        if (x, y, z) not in dry and (water is None or y + .5 < water):
            v = vol(n); V += v
            for i, q in enumerate((x + .5, y + .5, z + .5)): d[i] += v * q
    c = [q / M for q in c]; d = [q / V for q in d]
    for (x, y, z), n in s.b.items():
        m = blocks().get(parse(n)[0], {}).get('mass', 1) or 0; I += m * ((y + .5 - c[1]) ** 2 + (z + .5 - c[2]) ** 2)
    r = dict(mass=round(M), com=[round(q, 2) for q in c], wet=round(V), drag=[round(q, 2) for q in d], inertia=round(I))
    if thrust: r['pitch'] = round(math.degrees(thrust[0] * (d[1] - thrust[1]) / (.8 * I)), 1)
    return r
def leaks(s, most=6):
    """Where the sea gets in: cells of the hull's inside that water reaches past stairs, slabs, panes, pipes and gaps. Full blocks,
    shut doors and shut trapdoors hold it back. Each answer is a path from the sea to the first open cell inside."""
    shut = lambda c: c in s.b and (blocks().get(parse(s.b[c])[0], {}).get('full') or '_door' in s.b[c] and 'open=true' not in s.b[c])
    # A shut trapdoor closes only its own flat side: the rest of its cell is open all round.
    flap = lambda c: 0 if 'trapdoor' not in s.b.get(c, '') or 'open=true' in s.b[c] else 1 if 'half=top' in s.b[c] else -1
    x0, y0, z0, w, h, l = s.size(); start = (x0 - 1, y0 - 1, z0 - 1); come = {start: None}; q = [start]; hits = []
    while q:
        c = q.pop(0)
        if c in s.inner: hits.append(c); continue
        for a, b, d in ((1, 0, 0), (-1, 0, 0), (0, 1, 0), (0, -1, 0), (0, 0, 1), (0, 0, -1)):
            n = (c[0] + a, c[1] + b, c[2] + d)
            if n in come or shut(n) or b and (flap(c) == b or flap(n) == -b) or not (x0 - 1 <= n[0] <= x0 + w and y0 - 1 <= n[1] <= y0 + h and z0 - 1 <= n[2] <= z0 + l): continue
            come[n] = c; q.append(n)
    return [[(c, s.b.get(c)), (come[c], s.b.get(come[c])), (come[come[c]], s.b.get(come[come[c]]))] for c in hits[:most]]
