from rig import *
from boats import deck, door
from sloop import helm_gear
PX, PZ = 'glass_pane[east=false,north=true,south=true,west=false]', 'glass_pane[east=true,north=false,south=false,west=true]'
def tier(s, y, h, w, z0, z1, gallery, doors, step, white, floor, trim, windows=1):
    """One storey of a steamer: walls h high round (x -w..w, z0..z1) on a floor whose top is at y, windows between posts, and
    the deck above it, wider by the gallery, on posts every `step` blocks. The deck above is walked on at y + h + 1."""
    S = floor + '_slab[type=top]'; T = trim + '_planks'; TS = trim + '_slab[type=top]'; F = trim + '_fence'
    ring = lambda x, z: (abs(x) == w and z0 <= z <= z1) or (abs(x) <= w and z in (z0, z1))
    for z in range(z0, z1 + 1):
        for x in range(-w, w + 1):
            for k in range(h):
                if not ring(x, z): s.put(x, y + k, z, None); continue
                corner = abs(x) == w and z in (z0, z1); win = k == windows and not corner and ((z - z0) % step != 0 if abs(x) == w else abs(x) < w)
                s.put(x, y + k, z, (PX if abs(x) == w else PZ) if win else white)
    g = w + gallery
    for z in range(z0 - gallery, z1 + gallery + 1):
        for x in range(-g, g + 1):
            edge = abs(x) == g or z in (z0 - gallery, z1 + gallery); post = abs(x) == g and (z - z0 + gallery) % step == 0
            s.put(x, y + h, z, white if ring(x, z) else T if post or edge and z in (z0 - gallery, z1 + gallery) and abs(x) == w else TS if edge else S)
            if post and gallery:
                for k in range(h): s.put(x, y + k, z, F)
    for x, z, f in doors: door(s, x, y, z, f, trim)
def railing(s, y, w, z0, z1, m, skip=()):
    for z in range(z0, z1 + 1):
        for x in range(-w, w + 1):
            if (abs(x) == w or z in (z0, z1)) and (x, z) not in skip: s.put(x, y, z, m, over=False)
def steamer(white='smooth_quartz', hull='mangrove_planks', bottom='mangrove_planks', trim='mangrove', floor='spruce', name='Paddle steamer'):
    """A river steamer: two white decks with galleries, twin tall funnels, a pilothouse on top and a paddle wheel at the stern.
    Twin engines in the hold turn a 3 x 3 screw under the counter; wheel and throttle stand in the pilothouse."""
    s = Ship(name); S = floor + '_slab[type=%s]'; T = trim + '_planks'; F = trim + '_fence'
    H = Hull(plan=[(0, .7), (1.5, 1.7), (3.5, 3), (6, 4.4), (26, 4.4)], keel=[(0, 3), (2, 2), (4, 1.2), (8.5, 0), (23.9, 0), (24.1, 3), (26, 3)], sheer=[(0, 5), (2.9, 5), (3.1, 4), (26, 4)],
             bilge=[(0, 3), (5, 2.2), (9, 1.6), (15, 1), (19, .6), (22, .6), (26, 2)], flat=[(0, .4), (4, 1.6), (8, 3), (14, 3.6), (19, 4.4), (26, 4.4)], turn=.6)
    s.strakes(H, lambda x, y, z, t: white if t == 0 else hull if y > 1 else bottom, cap=T)
    for x, y, z in sorted(s.inner):
        if y == (4 if z < 3 else 3): s.put(x, y, z, S % 'top')
    for z in range(5, 26): s.both(4, 4, z, F)
    for x in range(-4, 5): s.put(x, 4, 25, F)
    tier(s, 4, 3, 3, 7, 20, 1, [(0, 7, 'north'), (0, 20, 'south')], 3, white, floor, trim)
    railing(s, 8, 4, 6, 21, F)
    tier(s, 8, 2, 2, 10, 18, 1, [(0, 10, 'north'), (0, 18, 'south')], 3, white, floor, trim)
    railing(s, 11, 3, 9, 19, 'createdeco:brass_catwalk_railing' if 0 else F)
    # Pilothouse on the top deck.
    for z in range(11, 16):
        for x in range(-2, 3):
            if abs(x) == 2 or z in (11, 15):
                s.put(x, 11, z, white); s.put(x, 12, z, white if abs(x) == 2 and z in (11, 15) else PX if abs(x) == 2 else PZ)
    for z in range(10, 17):
        for x in range(-3, 4): s.put(x, 13, z, f'{trim}_slab[type=bottom]' if abs(x) == 3 or z in (10, 16) else T)
    door(s, 0, 11, 15, 'south', trim)
    for x in (-3, 3): funnel(s, x, 8, 8, 16)
    s.put(0, 5, 2, 'create_high_seas:anchor[facing=north,grounded=false,has_cable=false]')
    # The screw and its engine in the hold; wheel and throttle in the pilothouse, the rudder behind the screw.
    twin_screw_drive(s, 24, 1, 12)
    helm_gear(s, 12, 25, 3, blade=(2, 3), wheel_y=11)
    throttle(s, 1, 11, 12, (1, 11, 13), 'west')
    s.put(-1, 11, 12, 'simulated:physics_assembler[face=floor,facing=south]')
    # Paddle wheel on its arms, turned by its own engine on the after deck.
    for x in range(-2, 3): paddle(s, x, 4, 28, x == 2)
    for z in range(25, 29): s.both(3, 4, z, 'create:andesite_encased_cogwheel[axis=x,bottom_shaft=true,top_shaft=true]')
    s.put(2, 4, 25, 'simulated:red_portable_engine[facing=east]')
    # Ways up and down: engine-room hatch, saloon to gallery, gallery to pilothouse deck.
    s.put(2, 3, 9, f'{trim}_trapdoor[facing=west,half=top,open=true]'); s.box(3, 1, 9, 3, 2, 9, T)
    for y in (1, 2): s.put(2, y, 9, 'ladder[facing=west]')
    for y in (4, 5, 6): s.put(2, y, 20, white); s.put(2, y, 19, 'ladder[facing=north]')
    s.put(2, 7, 20, white); s.put(2, 7, 19, 'ladder[facing=north]')
    for y in (8, 9): s.put(1, y, 18, white); s.put(1, y, 19, 'ladder[facing=south]')
    s.put(1, 10, 19, 'ladder[facing=south]'); s.put(1, 11, 19, None)
    # Saloon, galley and cabins.
    for z in (10, 14): s.put(-2, 4, z, f'handcrafted:{floor}_table[shape=single,color=red]'); s.put(-2, 4, z + 1, f'handcrafted:{floor}_chair[facing=north,color=red]'); s.put(-2, 4, z - 1, f'handcrafted:{floor}_chair[facing=south,color=red]')
    for z, m in ((15, 'farmersdelight:stove[facing=west,lit=false]'), (14, 'barrel[facing=west,open=false]'), (13, 'crafting_table'), (12, 'smoker[facing=west,lit=false]')): s.put(2, 4, z, m)
    s.put(0, 6, 9, 'lantern[hanging=true]'); s.put(-1, 6, 16, 'lantern[hanging=true]')
    for z in (13, 16): s.put(-1, 8, z, 'red_bed[facing=south,part=foot]'); s.put(-1, 8, z + 1, 'red_bed[facing=south,part=head]')
    s.put(1, 8, 13, 'chest[facing=west,type=single]'); s.put(1, 8, 14, 'bookshelf')
    return s
if __name__ == '__main__':
    s = steamer(); n, t = book(s); print(report(t)); picture(n, '/root/lab/out/steamer.png', water=2.6, views=((50, 12), (215, 20), (90, 3), (0, 10)))
