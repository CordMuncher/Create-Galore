from rig import *
from boats import deck, door
from sloop import helm_gear
def brigantine(hull='dark_oak_planks', band='bamboo_planks', bottom='waxed_exposed_cut_copper', wood='spruce', rail='dark_oak', sail='white', flag='red', crest=None, name='Brigantine', rig=True):
    """A two-masted square-rigger: copper-bottomed hull, guns in the bulwark, captain's cabin under the quarterdeck, a hold."""
    s = Ship(name); P = wood + '_planks'; S = wood + '_slab[type=%s]'; R = rail + '_planks'; F = rail + '_fence'
    H = Hull(plan=[(0, .7), (1.5, 1.7), (4, 3.1), (8, 4.4), (17, 4.4), (21, 3.9), (25, 3.2)], keel=[(0, 3.6), (1.5, 1.6), (3.6, 0), (19, 0), (22, 1.2), (25, 3)],
             sheer=[(0, 8), (4.9, 8), (5.1, 7), (7.9, 7), (8.1, 6), (16.9, 6), (17.1, 8), (25, 8)], bilge=[(0, 4), (5, 3.2), (9, 2), (17, 2), (21, 3), (25, 4)], flat=[(0, .2), (5, 1.4), (9, 3), (17, 3), (21, 1.6), (25, .8)], turn=.6)
    s.strakes(H, lambda x, y, z, t: bottom if y < 3 else band if t == 1 else hull, stem=R, cap=R)
    # Main deck y=4, forecastle y=6, quarterdeck y=7; the hold's sole y=0 is the hull itself.
    for x, y, z in sorted(s.inner):
        if y == (6 if z < 5 else 4): s.put(x, y, z, S % 'top')
    for z in range(17, 24):
        for x in range(-4, 5):
            if (x, 6, z) in s.inner: s.put(x, 7, z, S % 'top')
    # Quarterdeck: a balustrade instead of the bulwark, stern lanterns, stairs up from the main deck.
    for (x, z), y in list(s.rim.items()):
        if z >= 17: s.put(x, 8, z, F if s.get(x, 7, z) or s.get(x, 8, z) else None)
    for x in range(-3, 4):
        s.put(x, 8, 17, F if abs(x) != 3 else None); s.put(x, 7, 17, S % 'top' if abs(x) == 3 else R)
        for y in (5, 6): s.put(x, y, 17, P)
    s.both(3, 9, 24, 'lantern[hanging=false]')
    for i in range(3): s.both(3, 5 + i, 14 + i, f'{wood}_stairs[facing=south,half=bottom]')
    s.both(3, 5, 15, f'{wood}_stairs[facing=north,half=top]'); s.both(3, 6, 16, f'{wood}_stairs[facing=north,half=top]')
    door(s, -1, 5, 17, 'south', wood)
    # Stern gallery.
    for x in range(-3, 4):
        if s.get(x, 5, 24): s.put(x, 5, 24, 'create:ornate_iron_window_pane[east=true,north=false,south=false,west=true]' if abs(x) in (1, 2) else band)
    # Guns run out through the bulwark.
    for z in (9, 11, 13): s.both(4, 5, z, 'supplementaries:cannon[facing=east,powered=false,rotate_tile=none]')
    # Hatch and ladder to the hold.
    for x in (-1, 0, 1):
        for z in (10, 11): s.put(x, 4, z, f'{wood}_trapdoor[facing=south,half=top,open=false]' if (x, z) != (0, 11) else f'{wood}_trapdoor[facing=south,half=top,open=true]')
    for y in range(1, 5): s.put(0, y, 12, P) if y < 4 else None; s.put(0, y, 11, 'ladder[facing=north,waterlogged=false]') if y < 4 else None
    for z in (8, 9, 14, 15): s.both(3, 1, z, 'barrel[facing=up,open=false]')
    s.both(2, 1, 18, 'chest[facing=north,type=single]')
    # The captain's cabin.
    s.put(2, 5, 22, 'red_bed[facing=south,part=head]'); s.put(2, 5, 21, 'red_bed[facing=south,part=foot]')
    s.put(-2, 5, 22, 'handcrafted:spruce_desk[facing=north,color=none]'); s.put(-2, 5, 21, 'handcrafted:spruce_chair[facing=south,color=red]'); s.put(-2, 6, 22, 'supplementaries:globe[facing=north,rotation=0,powered=false]')
    s.put(-3, 5, 19, 'bookshelf'); s.put(3, 5, 19, 'chest[facing=west,type=single]'); s.put(0, 6, 20, 'lantern[hanging=true]')
    helm_gear(s, 20, 25, 7, blade=(2, 6))
    s.put(2, 8, 19, 'simulated:physics_assembler[face=floor,facing=north]')
    if rig: rigging(s, sail, flag, crest)
    return s
def rigging(s, sail='white', flag='red', crest=None):
    c = lambda x, y: crest if crest and x == 0 else sail
    pole(s, 0, 6, 5, 25); pole(s, 0, 15, 5, 26)
    def course(z, y0, y1, w): square(s, z, y0, y1, w, c)
    course(5, 10, 14, 4); course(5, 16, 19, 3); course(5, 21, 23, 2); course(14, 10, 14, 5); course(14, 16, 19, 4); course(14, 21, 23, 3)
    for z in range(-5, 3): s.put(0, 8, z, f'aeronauticswinds:yard[axis=z,negative={str(z > -5).lower()},positive={str(z < 2).lower()}]')
    jib(s, -4, 3, 9, color=lambda y, z: sail)
    for z, y in ((6, 26), (15, 27)): s.put(0, y, z, f'supplementaries:flag_{flag}[facing=north,waterlogged=false]')
if __name__ == '__main__':
    s = brigantine(); print(s.size(), len(s.b)); picture(s, '/root/lab/out/brig.png', water=3, views=((50, 12), (215, 20), (180, 8), (25, 40)))
