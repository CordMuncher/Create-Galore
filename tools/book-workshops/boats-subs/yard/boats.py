"""The boats of the workshop: each function returns a Ship. Bow at z = 0 (north); x = 0 is the centreline."""
from yard import *

def pick(*names):  # the first block the pack has
    import json; d = pick.d = getattr(pick, 'd', None) or json.load(open('/root/lab/blocks.json'))
    for n in names:
        if full(parse(n)[0]) in d: return n
    raise KeyError(names)

def engine_well(s, y, z, wall, floor):
    """A Boat Engine inside the boat: engine at (0, y, z) facing the bow, the shaft below it open to the sea,
    walls round the shaft, and a clear floor for the helmsman two blocks ahead."""
    for h in range(y - 1, -3, -1):
        if (0, h, z) in s.solid or s.get(0, h, z): s.put(0, h, z, None); s.solid.discard((0, h, z)); s.inner.discard((0, h, z))
        for a, c in DIRS.values():
            if (a, h, z + c) in s.inner: s.put(a, h, z + c, wall)
    s.put(0, y, z, 'create_high_seas:boat_engine[facing=north,powered=false]')

def deck(s, y, m, z0=-99, z1=99, over=False):
    """Planks across the hold at height y."""
    for x, h, z in sorted(s.inner):
        if h == y and z0 <= z <= z1: s.put(x, y, z, m, over=over)

def house(s, w, z0, z1, y, wall, trim, glass='glass_pane', roof=None, rows='WGT', posts=None, over=1, skip=()):
    """A cabin with outer half width w from z0 to z1 standing on height y. rows from the floor up: W wall, G windows
    between posts, T trim. The roof is a slab deck with an eave of `over`; skip names cells to leave open (doors)."""
    posts = posts or (lambda x, z: (abs(x) == w and z in (z0, z1)))
    for h, r in enumerate(rows):
        for x in range(-w, w + 1):
            for z in range(z0, z1 + 1):
                if abs(x) != w and z not in (z0, z1): s.put(x, y + h, z, None); continue
                if (x, y + h, z) in skip: s.put(x, y + h, z, None); continue
                s.put(x, y + h, z, wall if r == 'W' or r == 'G' and posts(x, z) else trim if r == 'T' else glass)
    if roof:
        y += len(rows)
        for x in range(-w - over, w + over + 1):
            for z in range(z0 - over, z1 + over + 1):
                edge = abs(x) == w + over or z in (z0 - over, z1 + over)
                s.put(x, y, z, f'{family(roof)[1]}[type=bottom]' if edge or not over else roof)

def door(s, x, y, z, facing, wood='spruce', hinge='left'):
    for h, half in enumerate(('lower', 'upper')): s.put(x, y + h, z, f'{wood}_door[facing={facing},half={half},hinge={hinge},open=false]')

def trawler(hull='create:cut_asurine', stripe='smooth_quartz', bottom='mangrove_planks', trim='spruce', wall='smooth_quartz', roof='mangrove_planks', name='Trawler'):
    s = Ship(name); P = trim + '_planks'
    H = Hull(plan=[(0, .7), (1, 1.6), (3, 2.7), (5.5, 3.3), (16, 3.3), (19, 3.1), (21, 2.3)], keel=[(0, 2.2), (1.2, 1), (2.6, 0), (18, 0), (19.5, 1), (21, 2)],
             sheer=[(0, 6), (2.5, 5.4), (5, 4.5), (7, 4), (17, 4), (21, 4)], bilge=[(0, 4), (4, 2.4), (7, 1), (16, 1), (21, 1.6)], flat=[(0, .3), (4, 1.1), (7, 2.3), (16, 2.3), (21, 1.5)])
    s.strakes(H, lambda x, y, z, t: bottom if y < 2 else stripe if t == 0 else hull, stem=P, cap=P)
    deck(s, 2, P); deck(s, 4, P, 0, 4)
    # Wheelhouse aft, the engine at its back wall over a well in the hull.
    house(s, 2, 12, 18, 3, wall, wall, roof=roof, posts=lambda x, z: abs(x) == 2 and z in (12, 15, 18), rows='WGW')
    for z in (13, 14, 16, 17): s.both(2, 3, z, wall)
    engine_well(s, 3, 17, P, P)
    door(s, -1, 3, 12, 'north', trim)
    # Aft deck house top: funnel, mast and lamps
    s.put(0, 7, 16, 'railways:smokestack_oilburner[enabled=true,part=single,powered=false,style=brass]')
    s.put(0, 7, 13, f'{trim}_fence'); s.put(0, 8, 13, f'{trim}_fence'); s.put(0, 9, 13, 'lantern[hanging=false]')
    for z in (12, 18): s.both(2, 5, z, wall)
    # Working deck: boom mast, hatch, crates
    for y in range(3, 9): s.put(0, y, 9, f'stripped_{trim}_log[axis=y]')
    for z in range(5, 9): s.put(0, 7, z, f'{trim}_fence')
    s.put(0, 6, 5, 'chain[axis=y]'); s.put(0, 5, 5, 'lantern[hanging=true]')
    s.both(2, 3, 11, 'barrel[facing=up,open=false]'); s.put(2, 3, 10, 'barrel[facing=up,open=false]'); s.put(2, 4, 11, 'barrel[facing=east,open=false]')
    s.put(-2, 3, 7, 'composter[level=0]'); 
    s.put(1, 3, 13, 'simulated:physics_assembler[facing=west]') if False else None
    s.put(-1, 3, 16, 'chest[facing=east,type=single]'); s.put(1, 3, 13, 'crafting_table')
    return s
if __name__ == '__main__':
    s = trawler(); n, t = book(s); print(report(t)); picture(n, water=2.1, views=((38, 18), (215, 22), (90, 4), (20, 50)))
