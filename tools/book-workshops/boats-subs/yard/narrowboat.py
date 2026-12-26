from rig import *
from boats import deck, door
def narrowboat(hull='tfmg:green_rebar_concrete', bottom='black_concrete', panel='mangrove_planks', trim='birch', deckw='dark_oak', roof='mangrove', cloth='red', flowers=('potted_red_tulip', 'potted_cornflower', 'potted_oxeye_daisy', 'potted_allium'), name='Narrowboat'):
    """A cosy canal boat to live on: a long low cabin with a stove, a kitchen and a bed, flowers on the roof, a covered seat in the
    bow. The helmsman stands in the stern at the tiller of a Boat Engine and looks out over the roof."""
    s = Ship(name); P = trim + '_planks'; R = roof + '_slab[type=bottom]'; D = deckw + '_slab[type=top]'
    H = Hull(plan=[(0, .7), (1.2, 1.5), (3, 2.6), (4.6, 3.4), (23, 3.4), (25, 2.6)], keel=[(0, 1.6), (1.4, .6), (2.6, 0), (25, 0)], sheer=[(0, 4), (2.9, 4), (3.1, 3), (25, 3)],
             bilge=[(0, 2), (4, 1.2), (7, .6), (25, .6)], flat=[(0, .4), (4, 2), (7, 3), (25, 3)])
    s.strakes(H, lambda x, y, z, t: bottom if y < 1 else hull)
    # Gunwale: a pale line all round, walked on beside the cabin.
    for z in range(3, 26):
        for x in range(-3, 4):
            if (x, 2, z) in s.solid and (x, 3, z) not in s.b and (abs(x) == 3 and (z < 6 or z > 19) or z < 5) and z < 20: s.put(x, 3, z, f'{trim}_slab[type=bottom]')
    for z in range(0, 3):
        for x in range(-3, 4):
            if (x, 3, z) in s.solid: s.put(x, 4, z, f'{trim}_slab[type=bottom]')
    for z in range(20, 26):
        for x in range(-3, 4): s.put(x, 3, z, None)
    # Bow: a well deck with a bench and an awning. Stern: the tiller deck, level with the foot of the engine.
    deck(s, 2, D, 0, 5); deck(s, 2, D, 20, 25)
    # Cabin: glass between painted panels, a low roof the helmsman sees over.
    a, b = 6, 19; pane = lambda **k: 'glass_pane[' + ','.join(f'{q}={str(bool(k.get(q))).lower()}' for q in ('east', 'north', 'south', 'west')) + ']'
    for z in range(a, b + 1):
        for x in range(-2, 3):
            if abs(x) == 2: s.put(x, 3, z, pane(north=1, south=1) if (z - a) % 3 else panel)
            elif z in (a, b): s.put(x, 3, z, panel)
        for x in range(-2, 3): s.put(x, 4, z, f'{trim}_slab[type=bottom]' if abs(x) == 2 else R)
    for x in (-3, -2, 2, 3):
        for z in (a, b): s.put(x, 1, z, panel) if abs(x) < 3 else None; s.put(x, 2, z, panel) if abs(x) < 3 else None
    for z in (a, b):
        for x in (-1, 0, 1):
            for y in (1, 2): s.put(x, y, z, panel)
    s.put(0, 2, a, None); s.put(0, 3, a, None); door(s, 0, 2, a, 'south', trim, 'left'); s.put(0, 1, a, panel); s.put(0, 1, a + 1, f'{deckw}_stairs[facing=north,half=bottom]')
    s.put(0, 2, b, None); s.put(0, 3, b, None); door(s, 0, 2, b, 'north', trim, 'left'); s.put(0, 1, b, panel); s.put(0, 1, b - 1, f'{deckw}_stairs[facing=south,half=bottom]')
    # Roof: chimney, flowers down both sides, firewood; the middle stays clear for the view ahead.
    funnel(s, -1, 9, 5, 6, kind='woodburner', style='brass_cap_steel')
    for i, z in enumerate(range(11, 18, 2)): s.both(1, 5, z, flowers[i % len(flowers)]); s.both(1, 4, z, f'{roof}_slab[type=double]')
    for x, z in ((-1, 9), (1, 7), (1, 9)): s.put(x, 4, z, f'{roof}_slab[type=double]')
    s.put(1, 5, 7, 'lantern[hanging=false]'); s.put(1, 5, 9, f'stripped_{trim}_log[axis=z]')
    # Inside, bow to stern: stove and kitchen, table, chest and shelves, a double bed.
    C = lambda x, z, m, y=1: s.put(x, y, z, m)
    C(-2, 8, 'bookshelf'); C(-2, 9, 'farmersdelight:stove[facing=east,lit=false]'); C(-2, 10, f'farmersdelight:{trim}_cabinet[facing=east,open=false]'); C(-2, 9, 'farmersdelight:cooking_pot[facing=east,support=none,waterlogged=false]', 2)
    C(-2, 11, 'smoker[facing=east,lit=false]'); C(-2, 12, 'barrel[facing=up,open=false]')
    C(2, 8, 'crafting_table'); C(2, 10, f'{trim}_stairs[facing=south,half=bottom]'); C(2, 11, f'{deckw}_fence'); C(2, 11, f'{cloth}_carpet', 2); C(2, 12, f'{trim}_stairs[facing=north,half=bottom]')
    for z in (14, 15): s.both(2, 1, z, 'bookshelf') if z == 14 else None
    for x in (1, 2): C(x, 16, f'{cloth}_bed[facing=north,part=head]'); C(x, 17, f'{cloth}_bed[facing=north,part=foot]')
    C(-2, 16, 'chest[facing=east,type=single]'); C(-2, 17, 'chest[facing=east,type=single]')
    for z in range(8, 18): C(0, z, f'{cloth}_carpet')
    for z in (8, 13, 17): s.put(0, 3, z, 'lantern[hanging=true]')
    # Bow bench under an awning, a lantern on the stem.
    for x in (-1, 1): s.put(x, 3, 5, f'{trim}_stairs[facing=south,half=bottom]')
    s.both(2, 3, 5, f'potted_fern'); s.put(0, 4, 1, P); s.put(0, 5, 1, 'lantern[hanging=false]')
    for x in range(-2, 3): s.put(x, 4, 5, f'supplementaries:awning_{cloth}[bottom=true,facing=north,slanted=false,waterlogged=false]')
    # Tiller deck: a rail round it, the assembler by the helmsman's hand.
    s.both(2, 3, 21, 'simulated:physics_assembler[face=floor,facing=south]') if 0 else s.put(-2, 3, 21, 'simulated:physics_assembler[face=floor,facing=south]')
    s.put(2, 3, 21, 'barrel[facing=up,open=false]')
    for z in range(20, 25): s.both(3, 3, z, f'{trim}_fence')
    for x in (-2, -1, 1, 2): s.put(x, 3, 25, f'{trim}_fence')
    s.put(0, 3, 25, None); outboard(s, 3, 26)
    return s
if __name__ == '__main__':
    s = narrowboat(); print(s.size(), len(s.b)); n, t = book(s) if len(sys.argv) > 1 else (s, ''); print(report(t)); picture(n, '/root/lab/out/narrowboat.png', water=2.2, views=((38, 18), (215, 22), (90, 4), (20, 50)))
    if len(sys.argv) > 2: picture(s, '/root/lab/out/narrowboat_cut.png', water=None, views=((90, 30), (40, 50)), cut=4) if 0 else None
