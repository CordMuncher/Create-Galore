from rig import *
from boats import deck, house, door
def trawler(hull='create:cut_asurine', stripe='smooth_quartz', bottom='mangrove_planks', trim='spruce', deckw='birch', wall='smooth_quartz', roof='mangrove', cloth='white', funnel_style='brass_cap_steel', name='Trawler'):
    """A little fishing trawler: high bow, open working deck with a boom over it, a wheelhouse aft with a stove and a bunk, a net
    gantry over the stern. A Boat Engine hangs on the transom and is steered from inside the wheelhouse."""
    s = Ship(name); P = trim + '_planks'; S = trim + '_slab[type=%s]'; F = trim + '_fence'
    H = Hull(plan=[(0, .7), (1.4, 1.6), (3.4, 2.6), (5.6, 3.4), (17, 3.4), (20, 2.7)], keel=[(0, 3), (1.6, 2), (3.6, .8), (5.5, 0), (20, 0)],
             sheer=[(0, 6), (1.9, 6), (2.1, 5), (5.9, 5), (6.1, 4), (20, 4)], bilge=[(0, 3), (4, 2.6), (7, 1.3), (16, 1.3), (20, 1.6)], flat=[(0, .3), (4, 1.2), (7, 2.4), (16, 2.4), (20, 1.8)])
    s.strakes(H, lambda x, y, z, t: bottom if y < 2 else stripe if t == 0 else hull, cap=P)
    # Two decks: the working deck, with a hold for the catch under it, and the foredeck.
    D = deckw + '_slab[type=top]'
    deck(s, 2, D); deck(s, 4, D, 0, 5); deck(s, 5, D, 0, 1)
    s.put(0, 5, 2, 'simulated:rope_winch[axis_along_first=false,facing=up]')
    # Wheelhouse: panelled below, glass all round, a roof with an eave.
    post = lambda x, z: abs(x) == 2 and z in (12, 15, 19) or z == 12 and x == -1
    house(s, 2, 12, 19, 3, wall, P, roof=None, posts=post, rows='WGG')
    pane = lambda **k: 'glass_pane[' + ','.join(f'{a}={str(bool(k.get(a))).lower()}' for a in ('east', 'north', 'south', 'west')) + ']'
    for z in range(12, 20):
        for x in range(-2, 3):
            for y in (4, 5):
                if (abs(x) == 2 or z in (12, 19)) and not post(x, z): s.put(x, y, z, pane(north=1, south=1) if abs(x) == 2 else pane(east=1, west=1))
    for z in range(11, 21):
        for x in range(-3, 4): s.put(x, 6, z, f'{roof}_slab[type=bottom]' if abs(x) == 3 or z in (11, 20) else f'{roof}_slab[type=double]')
    door(s, -1, 3, 12, 'north', trim)
    for y in (3, 4): s.put(0, y, 19, None)
    # Funnel and a mast with two lamps on the roof.
    funnel(s, 0, 17, 7, 9, style=funnel_style)
    pole(s, 0, 13, 7, 9); s.put(0, 10, 13, 'lantern[hanging=false]'); spar(s, -1, 1, 8, 13); s.both(1, 7, 13, 'lantern[hanging=true]')
    # Derrick over the working deck, a crab pot on its chain.
    pole(s, 0, 10, 3, 9, 'aeronauticswinds:mast')
    spar(s, 6, 9, 8, 0, axis='z')
    s.put(0, 7, 6, 'chain[axis=y]'); s.put(0, 6, 6, f'hybrid_aquatic:{trim}_crate')
    # Working deck: tackle bench, gutting table, pots and crates, the hatch to the hold.
    s.put(-2, 3, 6, 'create_galore_fishing:tackle_bench[facing=east]'); s.put(-2, 3, 8, 'create_galore_fishing:cleaning_table[facing=east]')
    s.put(2, 3, 6, 'hybrid_aquatic:crab_pot'); s.put(2, 3, 7, f'hybrid_aquatic:{trim}_crate'); s.put(2, 3, 9, 'barrel[facing=up,open=false]'); s.put(2, 3, 10, 'barrel[facing=up,open=false]'); s.put(2, 4, 10, 'barrel[facing=west,open=false]')
    s.put(0, 2, 8, f'{trim}_trapdoor[facing=south,half=top,open=false]')
    # Wheelhouse inside: stove, bunk, chest.
    s.put(1, 3, 13, 'farmersdelight:stove[facing=west,lit=false]'); s.put(1, 4, 13, 'farmersdelight:cooking_pot[facing=west,support=none,waterlogged=false]')
    s.put(1, 3, 14, f'{cloth}_bed[facing=north,part=head]'); s.put(1, 3, 15, f'{cloth}_bed[facing=north,part=foot]'); s.put(-1, 3, 14, 'chest[facing=east,type=single]')
    s.put(1, 3, 18, 'simulated:physics_assembler[face=floor,facing=south]')
    outboard(s, 3, 20)
    return s
if __name__ == '__main__':
    s = trawler(); print(s.size(), len(s.b)); n, t = book(s) if len(sys.argv) > 1 else (s, ''); print(report(t)); picture(n, '/root/lab/out/trawler.png', water=2.3, views=((38, 18), (215, 22), (90, 4), (20, 50)))
