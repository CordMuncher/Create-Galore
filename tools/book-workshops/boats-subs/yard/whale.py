from sub import *
from boats import door
GLASS = 'create_submarine:copper_pressurizer'
def whale(skin='create:cut_asurine', belly='tfmg:white_rebar_concrete', fin='create:polished_cut_asurine', wood='birch', cloth='light_blue', glass=GLASS, name='Whale'):
    """A friendly whale: a big round head with eyes and a smile, a white belly, flippers, twin screws beside a tail that lifts into its
    flukes, and a spout that is the hatch."""
    s = Ship(name); P = wood + '_planks'
    b = Body(0, 24, [(0, 2.2), (.6, 3.4), (2, 4.5), (5, 5.2), (10, 5.1), (14, 4.2), (18, 2.6), (21, 1.5), (24, 1.1)], [(0, 6.4), (.6, 7.8), (2, 8.9), (5, 9.6), (10, 9.3), (14, 8.4), (18, 7.6), (21, 7.6), (24, 8.2)],
             [(0, 2.4), (.6, 1.2), (2, .4), (5, -.05), (10, .1), (14, 1), (18, 3), (21, 5), (24, 6.4)], 2.5)
    def mat(x, y, z):
        if z < 2 and y in (4, 5, 6) and abs(x) < 3: return glass                       # looks out through its mouth
        if y in (5, 6) and z in (4, 5) and abs(x) > 3: return 'smooth_quartz' if (y, z) == (6, 4) else 'black_concrete'
        return belly if y < (4 if z < 3 else 3 if z < 9 else 2 if z < 13 else 0) else skin
    shell(s, [b], mat)
    floor(s, 2, P); wall(s, 9, P, [(2, 3)], wood)
    # The blowhole is the hatch: a collar on its back, a ladder down the bulkhead.
    top = max(y for x, y, c in s.solid if x == 0 and c == 8)
    for y in range(3, top + 1): s.put(0, y, 8, 'ladder[facing=north]'); s.put(0, y, 9, s.b.get((0, y, 9), P))
    for x, z in ((-1, 8), (1, 8), (0, 7), (0, 9), (-1, 7), (1, 7), (-1, 9), (1, 9)): s.put(x, top + 1, z, f'{family(belly)[1]}[type=bottom]' if abs(x) and z != 8 else belly)
    s.put(0, top + 1, 8, 'iron_trapdoor[half=bottom,open=false,facing=north]')
    helm(s, 3, 3)
    twin_drive(s, 3, 10, 18, xe=2, xs=3, px=4)
    air_plant(s, -1, 3, 10)
    ballast_plant(s, -3, 5, 10, feed=[(-1, 6, 11)], side=-1)
    tanks(s, [(x, 7, z) for z in (10, 11) for x in range(-2, 3)], vent=(0, 8, 10))
    # Cabin: a double bed, a galley, a rug.
    K = dict(c=f'{cloth}_carpet', b='bookshelf', a='simulated:physics_assembler[face=floor,facing=north]', B='barrel[facing=west,open=false]', C='crafting_table', S='farmersdelight:stove[facing=west,lit=false]', h='chest[facing=west,type=single]', f='potted_azure_bluet',
             H=f'{cloth}_bed[facing=west,part=head]', F=f'{cloth}_bed[facing=west,part=foot]')
    lay(s, 3, 5, -3, 'b.ccc.S\nHFccc.B\nHF....C\nb....ah', K); s.put(-3, 4, 5, 'potted_azure_bluet'); s.put(0, 7, 5, 'lantern[hanging=true]')
    # Flippers and flukes.
    sl = family(fin)[1]
    for z, a, c in ((6, 6, 6), (7, 6, 7), (8, 6, 8), (9, 7, 8), (10, 8, 8)):
        for x in range(a, c + 1): s.both(x, 2, z, f'{sl}[type=top]' if z > 6 else f'{sl}[type=top]')
    tip = [(21, 1, 1), (22, 1, 3), (23, 1, 5), (24, 2, 6), (25, 4, 6), (26, 5, 6)]
    for z, a, c in tip:
        for x in range(a, c + 1): s.both(x, 7, z, fin if x < c and z in (22, 23, 24) else f'{sl}[type=bottom]', over=False)
    return s, b
if __name__ == '__main__':
    s, b = whale(); V = ((40, 15), (215, 25), (90, 0), (0, 0)); n = s
    if len(sys.argv) > 1: n, t = book(s); print(report(t))
    print(balance(s, (15552 * .55, 4.5)), balance(s, (15552 * .55, 4.5), water=7.7))
    picture(n, '/root/lab/out/whale.png', water=None, views=V)
    for z in (3, 6, 10, 13, 16, 19, 22):
        print(z)
        for y in range(10, -1, -1): print(''.join(('#' if (x, y, z) in s.solid and (x, y, z) not in s.inner else '.' if (x, y, z) in s.inner else '+') if (x, y, z) in s.solid or (x, y, z) in s.b else ' ' for x in range(-6, 7)))
