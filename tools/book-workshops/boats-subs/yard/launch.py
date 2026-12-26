from rig import *
PANE = lambda *d: 'glass_pane[' + ','.join(f'{q}={str(q in d).lower()}' for q in ('east', 'north', 'south', 'west')) + ']'
def launch(hull='mangrove_planks', stripe='smooth_quartz', bottom='mangrove_planks', deckw='dark_oak', trim='birch', seat='white', name='Launch'):
    """A fast open runabout: long low foredeck in two woods, wrapped windscreen, two rows of seats, outboard on the transom. The
    whole boat stays below the helmsman's eyes, 1.62 above the bottom of the engine's cell."""
    s = Ship(name); S = '_slab[type=bottom]'
    H = Hull(plan=[(0, .6), (1.2, 1.1), (3, 1.7), (4.6, 2.6), (13, 2.6), (15, 2.4)], keel=[(0, 1), (1.4, .5), (2.6, 0), (15, 0)], sheer=[(0, 2), (15, 2)],
             bilge=[(0, 1.5), (4, 1), (7, .6), (15, .6)], flat=[(0, .4), (4, 1.4), (7, 2.3), (15, 2.3)], turn=.6)
    s.strakes(H, lambda x, y, z, t: hull if y else bottom, cap=trim + '_planks')
    # Foredeck planked in two tones, a king plank down the middle; the rail runs on aft at the same height.
    for z in range(0, 15):
        for x in range(-2, 3):
            if (x, 1, z) not in s.solid: continue
            edge = any((x + a, 1, z + b) not in s.solid for a, b in ((1, 0), (-1, 0), (0, -1)))
            if z < 7: s.put(x, 2, z, (trim if edge or x == 0 and z > 3 else deckw) + S)
            elif s.get(x, 2, z): s.put(x, 2, z, trim + S)
    # Windscreen wrapped round the cockpit, the dashboard under it.
    for x in (-1, 0, 1): s.put(x, 2, 7, PANE('east', 'west')); s.put(x, 1, 7, f'{deckw}_stairs[facing=north,half=top]')
    s.put(-2, 2, 7, PANE('east', 'south')); s.put(2, 2, 7, PANE('west', 'south')); s.both(2, 2, 8, PANE('north'))
    for x in (-1, 1): s.put(x, 1, 10, f'create:{seat}_seat[waterlogged=false]'); s.put(x, 1, 12, f'create:{seat}_seat[waterlogged=false]')
    s.both(1, 1, 14, stripe); s.put(0, 1, 14, stripe)
    s.put(-1, 1, 8, 'barrel[facing=up,open=false]'); s.put(1, 1, 8, 'simulated:physics_assembler[face=floor,facing=south]')
    for x in (-2, -1, 1, 2): s.put(x, 2, 14, trim + S)
    s.put(0, 2, 14, None); outboard(s, 1, 15)
    return s
def cruiser(hull='warped_planks', bottom='mangrove_planks', trim='birch', wall='birch_planks', roof='dark_oak', cloth='light_blue', name='Cabin cruiser'):
    """A small motor boat for two with a little cabin: bunks and a stove forward, an open cockpit aft with two seats. The cabin is glass at
    the helmsman's eye height in front and behind, so the way ahead shows through it."""
    s = Ship(name); S = '_slab[type=bottom]'; W = wall
    H = Hull(plan=[(0, .7), (1.2, 1.4), (2.6, 2.2), (4.6, 3.3), (15, 3.3), (16, 2.8)], keel=[(0, 1), (1.4, .5), (3, 0), (16, 0)], sheer=[(0, 2), (16, 2)],
             bilge=[(0, 1.6), (4, 1.2), (7, .7), (16, .7)], flat=[(0, .4), (4, 1.8), (7, 2.8), (16, 2.6)], turn=.6)
    s.strakes(H, lambda x, y, z, t: bottom if y < 1 else hull, cap=trim + '_planks')
    for z in range(0, 16):
        for x in range(-3, 4):
            if (x, 1, z) not in s.solid: continue
            edge = any((x + a, 1, z + b) not in s.solid for a, b in ((1, 0), (-1, 0), (0, -1)))
            if z < 4: s.put(x, 2, z, (trim if edge else roof) + S)
            elif edge or s.get(x, 2, z): s.put(x, 2, z, trim + S)
    # Cabin: walls stand on the bottom, glass from the rail up, a dark roof with a small eave.
    a, b = 4, 9; ring = lambda x, z: abs(x) == 2 or z in (a, b)
    for z in range(a, b + 1):
        for x in range(-2, 3):
            if ring(x, z):
                s.put(x, 1, z, W); s.put(x, 2, z, W if abs(x) == 2 and z in (a, b) or abs(x) == 2 and z == 7 else PANE('north', 'south') if abs(x) == 2 else PANE('east', 'west'))
        for x in range(-2, 3): s.put(x, 3, z, roof + S)
    for x in range(-2, 3): s.put(x, 3, b + 1, f'supplementaries:awning_{cloth}[bottom=true,facing=south,slanted=false,waterlogged=false]')
    for y in (1, 2): s.put(0, y, b, None)
    # Two bunks, a stove, a lamp; seats, a chest and the assembler in the cockpit.
    s.put(-1, 1, 5, f'{cloth}_bed[facing=north,part=head]'); s.put(-1, 1, 6, f'{cloth}_bed[facing=north,part=foot]'); s.put(1, 1, 5, f'{cloth}_bed[facing=north,part=head]'); s.put(1, 1, 6, f'{cloth}_bed[facing=north,part=foot]')
    s.put(1, 1, 8, 'farmersdelight:stove[facing=west,lit=false]'); s.put(-1, 1, 8, 'chest[facing=east,type=single]')
    s.both(2, 1, 11, f'{trim}_stairs[facing=west,half=bottom]'); s.both(2, 1, 12, f'{trim}_stairs[facing=west,half=bottom]')
    s.put(-2, 1, 14, 'barrel[facing=up,open=false]'); s.put(2, 1, 14, 'simulated:physics_assembler[face=floor,facing=south]')
    s.put(0, 3, 1, None); s.put(-1, 4, 5, None)
    s.put(0, 3, 6, f'{roof}_slab[type=double]'); s.put(0, 4, 6, 'lantern[hanging=false]')
    s.put(0, 2, 15, None); outboard(s, 1, 16)
    return s
if __name__ == '__main__':
    s = (cruiser if 'cruiser' in sys.argv else launch)(); picture(s, f'/root/lab/out/{"cruiser" if "cruiser" in sys.argv else "launch"}.png', water=1.3, views=((48, 14), (215, 28), (90, 3), (20, 60))); n, t = book(s); print(report(t)[:1500])
