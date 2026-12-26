"""Masts, sails and other ship parts. Every function draws into a Ship: bow at low z, x = 0 the centreline."""
from yard import *

SAIL = 'create_high_seas:%s_sail[axis=%s,corner=%s,rigged=false]'
def pole(s, x, z, y0, y1, m='aeronauticswinds:mast'):
    """A mast or post from y0 up to y1."""
    for y in range(y0, y1 + 1):
        s.put(x, y, z, f'{m}[above={str(y < y1).lower()},below={str(y > y0).lower()},east=false,north=false,south=false,west=false]' if m.endswith(':mast')
              else f'{m}[axis=y]' if re.search(r'(log|wood|stem|hyphae|stripped_\w+)$', m) else m)
def spar(s, x0, x1, y, z, m='aeronauticswinds:yard', axis='x'):
    """A yard, boom or gaff along x or z."""
    for i in range(min(x0, x1), max(x0, x1) + 1):
        c = (i, y, z) if axis == 'x' else (z, y, i)
        s.put(*c, f'{m}[axis={axis},negative={str(i > min(x0, x1)).lower()},positive={str(i < max(x0, x1)).lower()}]' if m.endswith(':yard') else
              f'{m}[axis={axis}]' if re.search(r'(log|wood|stem|hyphae|stripped_\w+)$', m) else m, over=False)
def square(s, z, y0, y1, w, color=lambda x, y: 'white', yard='aeronauticswinds:yard', foot=False):
    """A square sail in the plane z, hung under a yard at y1 + 1. Its mast stands at z + 1, behind it: the sail pushes away
    from its mast. w is the half width, a number or a function of y; a narrower row cuts its corner on the slant."""
    half = w if callable(w) else (lambda y: w)
    for y in range(y0, y1 + 1):
        n = half(y)
        for x in range(-n, n + 1): s.put(x, y, z, SAIL % (color(x, y), 'z', 'none'))
    if yard:
        n = half(y1) + 1
        spar(s, -n, n, y1 + 1, z, yard)
        if foot: spar(s, -half(y0) - 1, half(y0) + 1, y0 - 1, z, yard)
def fore_aft(s, x, rows, color=lambda y, z: 'white'):
    """A fore-and-aft sail in the plane x. rows: {y: (first z, last z, cut of the first, cut of the last)}, a cut being
    None, 'upper' or 'lower': that corner of the end block is cut away on the slant."""
    for y, (a, b, ca, cb) in rows.items():
        for z in range(a, b + 1):
            c = f'{ca}_negative' if z == a and ca else f'{cb}_positive' if z == b and cb else 'none'
            s.put(x, y, z, SAIL % (color(y, z), 'x', c))
def jib(s, z0, z1, y0, x=0, color=lambda y, z: 'white'):
    """A three-cornered headsail: foot from z0 to z1 at y0, standing straight at z1 and slanting up from z0."""
    n = z1 - z0 + 1
    fore_aft(s, x, {y0 + i: (z0 + i, z1, 'upper', None) for i in range(n)}, color)
def wheel_and_rudder(s, z, deck, low, face='north'):
    """The classic helm: a Steering Wheel on the deck, a column of shafts straight down, a Winds & Weather Rudder under it."""
    for y in range(low, deck): s.put(0, y, z, 'create:shaft[axis=y]')
    s.put(0, deck, z, f'simulated:steering_wheel[facing={face},on_floor=true]')
def outboard(s, y, z, x=0, face='north'):
    """A Boat Engine hung outside the stern: its cell at (x, y, z), just aft of the transom, facing the bow. The helmsman stands
    two blocks ahead of it on a floor whose top is level with the bottom of the engine's cell (floor blocks at y - 1)."""
    s.put(x, y, z, f'create_high_seas:boat_engine[facing={face},powered=false]')
def link(s, x, y, z, facing, receiver, a, b, wire=None):
    """A Redstone Link on the block it faces away from, set to the frequency of items a and b."""
    s.put(x, y, z, f'create:redstone_link[facing={facing},receiver={str(receiver).lower()},powered=false]'); s.links.append(((x, y, z), a, b))
def screw(s, z, y, gear_z, x=0, side=1, size=3, freq=('red_dye', 'red_dye'), engine='red'):
    """A ship's screw: a size x size square of Submarine Propellers at z (just outside the hull, its middle at x, y), a shaft
    forward to gear_z, where an Analog Transmission beside it takes the drive of a Portable Engine one block ahead. The
    Throttle Lever's link sets the transmission."""
    r = range(-(size // 2), size - size // 2)
    for a in r:
        for b in r: s.put(x + a, y + b, z, 'create_submarine:submarine_propeller[facing=south,reversed=true]')
    for k in range(gear_z + 1, z): s.put(x, y, k, 'create:shaft[axis=z]' if (x, y, k) in s.inner else 'create:andesite_encased_shaft[axis=z]')
    s.put(x, y, gear_z, 'create:cogwheel[axis=z]')
    s.put(x + side, y, gear_z, 'simulated:analog_transmission[axis=z]')
    s.put(x + side, y, gear_z - 1, f'simulated:{engine}_portable_engine[facing=south]')
    link(s, x + side, y + 1, gear_z, 'up', True, *freq)
def twin_screw_drive(s, z, y, g, x=0, size=3, freq=('red_dye', 'red_dye'), engine='red', props=True):
    """The strong drive for a big ship or submarine: two Portable Engines side by side, geared up 1:2, turn one size x size
    square of Submarine Propellers at z at 64 RPM (a propeller pushes nothing past 0.3 blocks/s per RPM, so speed needs revs).
    Room it takes: x - 3..x + 3, y..y + 1, g - 1..g + 1; the propeller shaft runs aft from g + 1 at height y."""
    r = range(-(size // 2), size - size // 2)
    if props:
        for a in r:
            for b in r: s.put(x + a, y + b, z, 'create_submarine:submarine_propeller[facing=south,reversed=false]')
    for k in range(g + 2, z): s.put(x, y, k, 'create:shaft[axis=z]' if (x, y, k) in s.inner else 'create:andesite_encased_shaft[axis=z]')
    s.put(x, y, g + 1, 'create:cogwheel[axis=z]')
    for d in (-1, 1):
        s.put(x + d, y + 1, g + 1, 'create:large_cogwheel[axis=z]'); s.put(x + d, y + 1, g, 'create:cogwheel[axis=z]')
        s.put(x + 2 * d, y + 1, g, 'simulated:analog_transmission[axis=z]'); s.put(x + 2 * d, y + 1, g - 1, f'simulated:{engine}_portable_engine[facing=south]')
        link(s, x + 3 * d, y + 1, g, 'east' if d > 0 else 'west', True, *freq)
def throttle(s, x, y, z, at, facing, freq=('red_dye', 'red_dye'), look='south'):
    """The Throttle Lever on the floor at x, y, z (pushed fully forward, signal 15, is full speed; pulled back is stop) and its link at `at`, a cell touching the
    lever, stuck to the block it faces away from."""
    s.put(x, y, z, f'simulated:throttle_lever[face=floor,facing={look},inverted=true]')
    link(s, *at, facing, False, *freq)
def funnel(s, x, z, y0, y1, kind='oilburner', style='brass_cap_steel'):
    """A tall smoking funnel: segments with a capped top (kinds oilburner, long, streamlined, woodburner, coalburner; styles such
    as brass_cap_steel, copper, brass, iron_cap_copper)."""
    extra = {'long': ',axis=x', 'streamlined': ',facing=north'}.get(kind, '')
    for y in range(y0, y1 + 1): s.put(x, y, z, f'railways:smokestack_{kind}{"_extension" if y > y0 else ""}[{"enabled=true," if y == y0 else ""}part={"double" if y == y1 else "segment"},{"powered=false," if y == y0 else ""}style={style}{extra}]')
def paddle(s, x, y, z, last=False):
    """One large water wheel of a paddle wheel, axle along x."""
    s.put(x, y, z, f'create:large_water_wheel[axis=x,extension={str(not last).lower()}]')
    D = {'up': (1, 0), 'down': (-1, 0), 'north': (0, -1), 'south': (0, 1)}; op = {'up': 'down', 'down': 'up', 'north': 'south', 'south': 'north'}; cw = {'up': 'north', 'north': 'down', 'down': 'south', 'south': 'up'}
    for a, (dy, dz) in D.items():
        s.put(x, y + dy, z + dz, f'create:water_wheel_structure[facing={op[a]}]'); b = cw[a]
        s.put(x, y + dy + D[b][0], z + dz + D[b][1], f'create:water_wheel_structure[facing={op[b]}]')
