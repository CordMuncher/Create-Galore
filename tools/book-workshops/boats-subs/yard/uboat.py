from sub import *
from sloop import helm_gear
GLASS = 'create_submarine:iron_pressurizer'
def uboat(hull='tfmg:rebar_concrete', bottom='tfmg:gray_rebar_concrete', trim='tfmg:black_rebar_concrete', wood='dark_oak', cloth='gray', glass=GLASS, name='U-boat'):
    """A lean patrol submarine: a round pressure hull 7 wide under a planked casing deck, a conning tower with a gun platform,
    twin screws. Bow room, bunks, control room under the tower, engine room aft."""
    s = Ship(name); P = wood + '_planks'
    b = Body(.6, 27, [(.6, .5), (2, 1.2), (4.5, 2.4), (7, 3.3), (10, 3.55), (21, 3.5), (24, 2.6), (27, 1)], [(.6, 6.6), (3, 6.8), (6, 7), (22, 7), (25, 6.8), (27, 6)],
             [(.6, 3.6), (2, 2), (4, .8), (7, .05), (20, .05), (23, .8), (27, 3)], 2.1)
    def mat(x, y, z): return bottom if y < 3 else hull
    shell(s, [b], mat)
    # The casing: a planked deck over the pressure hull, carried out over the stem and the tail.
    for z in range(0, 30):
        w = 0 if z in (0, 29) else 1
        for x in range(-w, w + 1): s.put(x, 7, z, f'{wood}_slab[type=bottom]' if z else f'{family(hull)[1]}[type=bottom]')
        for x in range(-w, w + 1):
            for y in (5, 6):
                if (x, y, z) not in s.solid and (y == 6 or z < 3) and (z < 27 or x): s.put(x, y, z, hull)
    s.put(0, 4, 0, f'{family(hull)[0]}[facing=south,half=top]')
    # Conning tower: the helm is up here behind glass. A gun platform behind it, two periscopes.
    ring = lambda z: 1 if z in (8, 13) else 2
    for y in (7, 8, 9, 10):
        for z in range(8, 14):
            for x in range(-ring(z), ring(z) + 1):
                rim = abs(x) == ring(z) or z in (8, 13)
                s.put(x, y, z, (P if y == 7 else hull) if y in (7, 10) and not rim else glass if y == 9 and z < 11 and rim else None if not rim else hull)
    for z in (14, 15, 16):
        for x in range(-2, 3): s.put(x, 8, z, f'{wood}_slab[type=top]')
        s.both(2, 9, z, f'iron_bars[north=true,south={str(z < 16).lower()},east=false,west={str(z == 16).lower()}]')
    for x in (-1, 0, 1): s.put(x, 9, 16, 'iron_bars[north=false,south=false,east=true,west=true]')
    s.box(-1, 7, 15, 1, 7, 15, hull); s.put(0, 9, 15, 'supplementaries:cannon[facing=south]'); s.put(0, 7, 4, trim); s.put(0, 8, 4, 'supplementaries:cannon[facing=north]')
    for y in (11, 12): s.put(1, y, 13, 'iron_bars[north=false,south=false,east=false,west=false]')
    s.put(-1, 11, 13, 'lightning_rod[facing=up]')
    floor(s, 1, P)
    # Helm: wheel, throttle and Onboard Computer in the tower; the wheel's cogwheels run aft under the casing to the rudder.
    helm(s, 8, 10, steer=False, sender=(1, 8, 12, 'up')); helm_gear(s, 10, 27, 6, blade=(3, 3), wheel_y=8)
    # The ladder: control room to tower to hatch.
    for y in range(2, 6): s.put(-1, y, 13, 'create:copper_casing')
    for y in range(2, 10): s.put(-1, y, 12, 'ladder[facing=north]')
    for y in (6, 7): s.put(-1, y, 13, hull)
    for z in range(9, 14): s.both(2, 6, z, hull)
    for x in (-1, 0, 1): s.put(x, 8, 7, f'{family(hull)[0]}[facing=south,half=bottom]')
    for x in (-1, 0, 1): s.put(x, 11, 9, f'{family(hull)[1]}[type=bottom]')
    for y in (8, 9): s.put(-1, y, 13, hull)
    s.put(-1, 10, 12, 'iron_trapdoor[half=top,open=false,facing=south]')
    air_plant(s, -1, 2, 14)
    ballast_plant(s, -2, 4, 14, feed=[(0, 5, 15), (0, 5, 14), (-1, 5, 14), (1, 5, 14)], side=1)
    tanks(s, [(d * 2, 5, z) for z in range(10, 15) for d in (-1, 1)])
    s.both(2, 5, 9, 'create_submarine:ballast_vent')
    twin_drive(s, 3, 19, 26, xe=1, xs=2, px=3, wheel=False)
    shoulders(s, mat, 3, 24, 4, 6, skip={(3, 5, 9), (4, 4, 17), (3, 4, 17), (4, 5, 17)})
    return s, b
if __name__ == '__main__':
    s, b = uboat(); V = ((40, 15), (215, 25), (90, 0), (0, 0)); n = s; print(leaks(s))
    if len(sys.argv) > 1: n, t = book(s); print(report(t))
    picture(n, '/root/lab/out/uboat.png', water=None, views=V)
    print(balance(s, (15552 * .55, 4.5)), balance(s, (15552 * .55, 4.5), water=5.5))
    for z in (4, 8, 11, 14, 17, 20, 22, 25, 27):
        print(z)
        for y in range(9, -1, -1): print(''.join(('#' if (x, y, z) in s.solid and (x, y, z) not in s.inner and s.b.get((x, y, z), '').split('[')[0] in (full('tfmg:rebar_concrete'), 'tfmg:gray_rebar_concrete') else (lambda q: '.' if not q else 'B' if 'tank' in q else q.split(':')[1][0])(s.b.get((x, y, z)))) if (x, y, z) in s.solid or (x, y, z) in s.b else ' ' for x in range(-5, 6)))
