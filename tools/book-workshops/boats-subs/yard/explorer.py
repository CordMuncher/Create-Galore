from sub import *
from boats import door
GLASS = 'create_submarine:copper_pressurizer'
def explorer(hull='tfmg:yellow_rebar_concrete', trim='tfmg:orange_rebar_concrete', belly='tfmg:white_rebar_concrete', wood='spruce', cloth='light_blue', glass=GLASS, name='Explorer'):
    """A round little submarine for two: a glass nose to look out of, a cabin with a bed and a galley, the engine room aft."""
    s = Ship(name); P = wood + '_planks'
    b = Body(-.3, 20, [(-.3, 0), (.4, 2), (1.5, 3.2), (3.5, 4.2), (6, 4.7), (11, 4.7), (13, 4.4), (15, 3), (17, 1.8), (20, .4)], [(-.3, 4.4), (.4, 6.4), (1.5, 7.6), (3.5, 8.45), (6, 9.1), (10, 9), (13, 8.2), (16, 6.4), (20, 5)],
             [(-.3, 4.4), (.4, 2.5), (1.5, 1.2), (3.5, .2), (6, -.1), (11, 0), (13.5, .9), (16, 2.2), (20, 3.9)], 2.25)
    def mat(x, y, z):
        if z < 4 and y > 2: return glass
        if z == 4 and y > 1: return trim
        if y in (4, 5) and z in (6, 7): return glass if abs(x) > 3 else hull
        if y < 2: return belly
        return trim if y == 2 or z > 17 else hull
    shell(s, [b], mat)
    floor(s, 2, P)
    # Tower, hatch and the ladder down the bulkhead.
    for y in (9, 10):
        for x, z in ((-1, 7), (0, 6), (1, 7), (-1, 8), (1, 8), (0, 9), (-1, 9), (1, 9)): s.put(x, y, z, glass if y == 10 and z < 8 else trim if y == 10 else hull)
        s.put(0, y, 7, None)
    s.put(0, 8, 7, None); s.put(0, 8, 8, None)
    s.put(0, 11, 8, 'iron_trapdoor[half=bottom,open=false,facing=north]'); s.put(0, 11, 7, 'iron_trapdoor[half=bottom,open=false,facing=south]')
    for x, y, z in sorted(s.inner):
        if z == 9 and not (x == 2 and y in (3, 4)): s.put(x, y, z, P)
    door(s, 2, 3, 9, 'north', wood)
    for y in range(3, 11): s.put(0, y, 8, 'ladder[facing=north]')
    helm(s, 3, 3)
    # Engine room: drives each side, air plant down the middle, ballast pump on the left, tanks overhead.
    twin_drive(s, 3, 10, 17)
    air_plant(s, -1, 3, 10)
    ballast_plant(s, -3, 5, 10, feed=[(-1, 6, 11)], side=-1)
    tanks(s, [(x, 7, z) for z in (9, 10, 11) for x in (-1, 0, 1)], vent=(0, 8, 10))
    # Cabin.
    s.put(-3, 3, 6, f'{cloth}_bed[facing=north,part=head]'); s.put(-3, 3, 7, f'{cloth}_bed[facing=north,part=foot]')
    s.put(3, 3, 5, 'farmersdelight:stove[facing=west,lit=false]'); s.put(3, 3, 6, 'barrel[facing=west,open=false]'); s.put(3, 3, 7, 'crafting_table'); s.put(3, 3, 8, 'chest[facing=west,type=single]')
    s.put(-3, 3, 8, 'bookshelf'); s.put(-2, 3, 8, 'simulated:physics_assembler[face=floor,facing=north]')
    s.put(0, 7, 5, 'lantern[hanging=true]')
    # Tail fins, skids, lamps.
    for y, z0, z1 in ((6, 17, 20), (7, 18, 20), (8, 19, 20)):
        for z in range(z0, z1 + 1): s.put(0, y, z, trim, over=False)
    s.put(0, 8, 18, f'{family(trim)[0]}[facing=south,half=bottom]'); s.put(0, 7, 17, f'{family(trim)[0]}[facing=south,half=bottom]'); s.put(0, 9, 20, f'{family(trim)[1]}[type=bottom]')
    s.put(0, 11, 9, 'lightning_rod[facing=up]')
    s.both(2, 9, 6, 'createdeco:brass_catwalk_railing[north_fence=true,east_fence=true,south_fence=false,west_fence=false]') if 0 else None
    return s, b
if __name__ == '__main__':
    s, b = explorer()
    if len(sys.argv) > 1:
        n, t = book(s); print(report(t)); picture(n, '/root/lab/out/explorer.png', water=None, views=((40, 15), (215, 25), (90, 0), (0, 0)))
    else: picture(s, '/root/lab/out/explorer.png', water=None, views=((40, 15), (215, 25), (90, 0), (0, 0)))
    inside = lambda c: c in s.inner
    for z in range(1, 18):
        print(z)
        for y in range(8, -1, -1): print(''.join(('#' if (x, y, z) in s.solid and (x, y, z) not in s.inner else (lambda b: '.' if not b else 'B' if 'tank' in b else b.split(':')[1][0])(s.b.get((x, y, z)))) if (x, y, z) in s.solid else (s.b.get((x,y,z),'x: ').split(':')[1][0]) for x in range(-5, 6)))
