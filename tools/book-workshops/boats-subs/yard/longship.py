from rig import *
from boats import deck
from sloop import helm_gear
def longship(hull='spruce_planks', strake='dark_oak_planks', trim='dark_oak', c1='red', c2='white', shields=('red', 'yellow', 'white', 'black'), name='Longship', sail=(5, 10, 4)):
    s = Ship(name); T = trim + '_planks'; st = trim + '_stairs'
    H = Hull(plan=[(0, .6), (1.6, 1.2), (4.4, 1.9), (6, 2.6), (19, 2.6), (20.6, 1.9), (23.4, 1.2), (25, .6)], keel=[(0, 2.6), (1.5, 1.4), (4, 0), (21, 0), (23.5, 1.4), (25, 2.6)],
             sheer=[(0, 5), (2, 5), (3.5, 4), (6, 3), (19, 3), (21.5, 4), (23, 5), (25, 5)], bilge=[(0, 3), (4, 2.2), (8, 1.6), (17, 1.6), (21, 2.2), (25, 3)], flat=[(0, .2), (4, .7), (8, 1.4), (17, 1.4), (21, .7), (25, .2)], turn=.7)
    s.strakes(H, lambda x, y, z, t: strake if t == 0 else hull, cap=T)
    deck(s, 1, hull, over=True)
    # Dragon stem: a neck that curves up and forward, the head looks ahead.
    for d, zz in ((-1, -1), (1, 25)):  # stem and stern posts mirror each other
        f, b = ('south', 'north') if d < 0 else ('north', 'south')
        s.put(0, 3, zz, f'{st}[facing={f},half=top]'); s.put(0, 4, zz, T); s.put(0, 5, zz, T); s.put(0, 5, zz - d, T)
        s.put(0, 6, zz - d, f'{st}[facing={b},half=bottom]')
        s.put(0, 6, zz, T); s.put(0, 7, zz, T); s.put(0, 7, zz + d, f'{st}[facing={f},half=top]')
        s.put(0, 8, zz + d, T); s.put(0, 8, zz, f'{st}[facing={b},half=bottom]'); s.put(0, 9, zz + d, T)
    s.put(0, 9, -3, f'{st}[facing=south,half=top]'); s.put(0, 9, -4, f'{trim}_slab[type=top]'); s.put(0, 10, -2, f'{st}[facing=south,half=bottom]'); s.put(0, 10, -3, f'{trim}_slab[type=bottom]')
    for x, f in ((1, 'east'), (-1, 'west')): s.put(x, 9, -2, f'{trim}_button[face=wall,facing={f},powered=false]'); s.put(x, 10, -2, f'{trim}_trapdoor[facing={f},half=bottom,open=true]') if 0 else None
    s.put(0, 10, 26, f'{st}[facing=north,half=bottom]'); s.put(0, 9, 27, f'{trim}_slab[type=top]')
    # Shields hang outside the rail.
    for i, z in enumerate(range(7, 18)): s.both(3, 2, z, f'create:{shields[i % len(shields)]}_valve_handle[facing=east]')
    # Mast, yard and striped sail in front of it.
    pole(s, 0, 13, 1, 12, 'aeronauticswinds:mast')
    square(s, 12, *sail, lambda x, y: c1 if x % 2 == 0 else c2, 'aeronauticswinds:yard')
    s.put(0, 13, 13, 'lantern[hanging=false]') if 0 else s.put(0, 13, 13, 'supplementaries:wind_vane')
    # Rowing benches, chests, helm.
    for z in (7, 9, 11, 15, 17): s.both(1, 2, z, f'{trim}_slab[type=bottom]')
    s.put(0, 2, 8, 'barrel[facing=up,open=false]'); s.both(1, 2, 18, 'chest[facing=north,type=single]')
    # Raised stern: the helmsman stands on it, the cogwheels run under it to the rudder outside the stern post.
    for z in range(19, 25):
        for x in range(-2, 3):
            if (x, 2, z) in s.inner and x: s.put(x, 2, z, hull)
    helm_gear(s, 20, 25, 2, blade=(2, 2), wheel_y=3)
    s.put(1, 3, 21, 'simulated:physics_assembler[face=floor,facing=south]')
    return s
if __name__ == '__main__':
    s = longship(); print(s.size(), len(s.b)); s, t = book(s) if len(sys.argv) > 1 else (s, ''); print(report(t)); picture(s, '/root/lab/out/longship.png', water=1.4, views=((48, 16), (215, 25)))
