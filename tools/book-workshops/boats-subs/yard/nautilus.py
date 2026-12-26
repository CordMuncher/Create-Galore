from sub import *
from boats import door
GLASS = 'create_submarine:copper_pressurizer'
def nautilus(hull='waxed_oxidized_cut_copper', plate='create:waxed_oxidized_copper_shingles', rib='waxed_weathered_cut_copper', brass='waxed_cut_copper', wood='dark_oak', cloth='red', glass=GLASS, name='Nautilus'):
    """Captain Nemo's ship: a ram bow, a saw-toothed crest over a wheelhouse with two bulging eyes, a salon with a great round
    window each side, the engine room aft and twin screws beside a finned tail."""
    s = Ship(name); P = wood + '_planks'
    b = Body(0, 31, [(0, .55), (3, .9), (6, 2.4), (10, 4.1), (14, 4.7), (22, 4.7), (25, 3.8), (28, 2), (31, .5)], [(0, 5), (3, 5.4), (6, 6.4), (10, 8.2), (14, 9.1), (21, 9), (25, 7.9), (28.5, 6), (31, 5)],
             [(0, 4), (3, 3.6), (6, 2.6), (10, .8), (14, -.1), (21, 0), (25, 1.1), (28.5, 3), (31, 4)], 2.2)
    dome = Body(7.6, 14.2, [(7.6, 0), (8.2, 2.3), (9.4, 3.7), (11.5, 3.9), (13, 3.2), (14.2, 1.3)], [(7.6, 9), (8.6, 10.2), (10.5, 11.1), (12.5, 11), (14.2, 9.6)], 5, 2.6)
    def mat(x, y, z):
        if y >= 8 and 8 <= z <= 11 and abs(x) >= (1 if z < 9 else 2) and y in (8, 9): return glass                      # the eyes
        if 15 <= z <= 19 and abs(x) >= 3 and (z - 17) ** 2 + (y - 4.5) ** 2 < 5: return glass                      # the salon's windows
        if 14 <= z <= 20 and abs(x) >= 3 and (z - 17) ** 2 + (y - 4.5) ** 2 < 11: return brass
        if z in (6, 10, 14, 20, 24, 28): return rib
        return plate if (z // 2 + y) % 2 and y > 1 else hull
    shell(s, [b, dome], mat)
    top = lambda z: max(y for x, y, c in s.b if x == 0 and c == z)
    floor(s, 2, P); wall(s, 14, P, [(2, 3)], wood); wall(s, 20, P, [(1, 3)], wood)
    # Wheelhouse on the upper deck; one ladder serves both decks and the hatch.
    for x, y, z in sorted(s.inner):
        if y == 6 and z < 14: s.put(x, y, z, P, over=False)
        if z == 13 and y > 7: s.put(x, y, z, P if y < 9 else None)
    hatch = top(12)
    for y in range(3, hatch): s.put(0, y, 12, 'ladder[facing=north]'); s.put(0, y, 13, P if (0, y, 13) in s.inner else mat(0, y, 13))
    s.put(0, hatch, 12, 'iron_trapdoor[half=top,open=false,facing=south]')
    s.put(0, hatch, 13, full(hull)); helm(s, 7, 9)
    # Engine room.
    twin_drive(s, 3, 21, 28, xe=2, xs=3, px=4)
    air_plant(s, -1, 3, 21)
    ballast_plant(s, -2, 5, 21, feed=[(0, 6, 22), (0, 7, 22), (0, 7, 21), (0, 7, 20)], side=1)
    tanks(s, [(x, 7, z) for z in (17, 18, 19) for x in range(-2, 3)], vent=(1, 8, 18))
    # Salon: red carpet, a table by the windows, the library and the captain's organ; bunks and galley forward.
    K = dict(c=f'{cloth}_carpet', t=f'handcrafted:{wood}_table[shape=single,color={cloth}]', n=f'handcrafted:{wood}_chair[facing=north,color={cloth}]', s=f'handcrafted:{wood}_chair[facing=south,color={cloth}]', b='bookshelf',
             o='note_block', f='potted_fern', a='simulated:physics_assembler[face=floor,facing=north]', B='barrel[facing=up,open=false]', C='crafting_table', S='farmersdelight:stove[facing=west,lit=false]', h='chest[facing=west,type=single]')
    lay(s, 3, 15, -3, 'bb.cc..\nsc.cc.s\ntc.cc.t\nnc.cc.n\nb...ccb', K)
    s.put(-3, 4, 15, 'bookshelf'); s.put(-2, 4, 15, 'potted_fern'); s.put(3, 3, 15, 'lectern[facing=north,has_book=false]' if 0 else 'bookshelf'); s.put(3, 4, 15, 'bookshelf'); s.put(3, 4, 19, 'bookshelf'); s.put(-3, 4, 19, 'bookshelf')
    for z in (15, 16): s.put(0, 7 if z == 16 else 7, z, 'lantern[hanging=true]') if z == 16 else None
    lay(s, 3, 8, -2, '.....\nBC.hS', K)
    for x, z in ((-2, 10), (-3, 12)): s.put(x, 3, z, f'{cloth}_bed[facing=north,part=head]'); s.put(x, 3, z + 1, f'{cloth}_bed[facing=north,part=foot]')
    s.put(3, 3, 11, 'simulated:physics_assembler[face=floor,facing=west]'); s.put(0, 5, 9, 'lantern[hanging=true]')
    # The saw-toothed crest, fins on the tail.
    S, L = family(brass)
    for z in list(range(1, 8)) + list(range(15, 28)): s.put(0, max(y for x, y, c in s.solid if x == 0 and c == z) + 1, z, f'{S}[facing={"south" if z < 8 else "north"},half=bottom]')
    for z, h in ((28, 2), (29, 3), (30, 3)):
        t = max(y for x, y, c in s.solid if x == 0 and c == z); lo = min(y for x, y, c in s.solid if x == 0 and c == z)
        for k in range(1, h + 1): s.put(0, t + k, z, full(rib)); s.put(0, lo - k, z, full(rib))
        s.put(0, t + h + 1, z, f'{S}[facing=south,half=bottom]'); s.put(0, lo - h - 1, z, f'{S}[facing=south,half=top]')
    return s, b
if __name__ == '__main__':
    s, b = nautilus(); V = ((40, 15), (215, 25), (90, 0), (0, 0)); n = s
    if len(sys.argv) > 1: n, t = book(s); print(report(t))
    picture(n, '/root/lab/out/nautilus.png', water=None, views=V)
    print(balance(s, (15552 * .55, 4.5)), balance(s, (15552 * .55, 4.5), water=7.9))
    for z in (8, 10, 12, 13, 14, 17, 21, 24, 26):
        print(z)
        for y in range(11, -1, -1): print(''.join('#' if (x, y, z) in s.solid and (x, y, z) not in s.inner else '.' if (x, y, z) in s.inner else '+' if (x, y, z) in s.b else ' ' for x in range(-6, 7)))
