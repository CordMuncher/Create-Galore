"""The working and finishing parts the ships are put together from, each on its own: a schematic, its size, where it joins on, its limits.
python3 parts.py NAME...   (no name: list them)"""
from fleet import *
from sub import *
from rig import *
from boats import deck, house, door
from sloop import helm_gear
from steamer import tier, railing
P = 'spruce_planks'
def base(s, x0, x1, y, z0, z1, m=P):
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1): s.put(x, y, z, m, over=False)
def p_outboard(s):
    base(s, -2, 2, 0, 0, 3); base(s, -2, 2, 1, 4, 4); base(s, -2, 2, 0, 4, 4)
    for z in range(4): s.both(2, 1, z, P)
    s.both(1, 2, 4, 'spruce_slab[type=bottom]'); outboard(s, 1, 5)
def p_helm_gear(s):
    helm_gear(s, 0, 7, 1, blade=(2, 3), wheel_y=2)
    for z in range(0, 7): s.both(1, 1, z, P)
    base(s, -1, 1, 0, 0, 6)
def p_screw(s):
    base(s, -1, 1, 0, 0, 5); s.inner = {(x, y, z) for x in (-1, 0, 1) for y in (1, 2, 3) for z in range(0, 5)}; screw(s, 6, 1, 1)
def p_twin_screw(s):
    base(s, -3, 3, 0, -1, 4); s.inner = {(x, y, z) for x in range(-3, 4) for y in (1, 2, 3) for z in range(-1, 5)}; twin_screw_drive(s, 5, 1, 0)
def p_throttle(s): base(s, -1, 1, 0, 0, 1); throttle(s, 0, 1, 0, (1, 1, 0), 'up')
def p_paddle(s):
    for x in range(-2, 3): paddle(s, x, 4, 4, x == 2)
    for z in range(0, 5): s.both(3, 4, z, 'create:andesite_encased_cogwheel[axis=x,bottom_shaft=true,top_shaft=true]')
def p_tier(s): base(s, -3, 3, 0, -1, 9); tier(s, 1, 3, 2, 0, 8, 1, [(0, 0, 'north'), (0, 8, 'south')], 4, 'smooth_quartz', 'spruce', 'mangrove'); railing(s, 5, 3, -1, 9, 'mangrove_fence')
def p_funnel(s): base(s, -1, 1, 0, -1, 1); funnel(s, 0, 0, 1, 6)
def p_square_rig(s): base(s, -1, 1, 0, -1, 1); pole(s, 0, 0, 1, 12); square(s, -1, 5, 10, 4, lambda x, y: 'red' if x % 2 == 0 else 'white', 'aeronauticswinds:yard'); s.put(0, 13, 0, 'supplementaries:wind_vane')
def p_derrick(s): base(s, -1, 1, 0, -4, 1); pole(s, 0, 0, 1, 7); spar(s, -4, -1, 6, 0, axis='z'); s.put(0, 5, -4, 'chain[axis=y]'); s.put(0, 4, -4, 'hybrid_aquatic:spruce_crate')
def room(s, x0, x1, y0, y1, z0, z1):
    s.inner = {(x, y, z) for x in range(x0, x1 + 1) for y in range(y0, y1 + 1) for z in range(z0, z1 + 1)}
def p_air_plant(s): room(s, -3, 3, 0, 5, -1, 6); base(s, -2, 2, 0, -1, 5); air_plant(s, -1, 1, 0); s.put(1, 0, 3, 'create_submarine:ballast_vent')
def p_ballast(s):
    room(s, -1, 5, 1, 5, -1, 6); base(s, 0, 2, 0, 0, 3); ballast_plant(s, 0, 1, 0, feed=[(2, 2, 1)], side=1)
    tanks(s, [(x, 3, z) for x in (1, 2, 3) for z in (0, 1, 2)], vent=(4, 3, 1))
def p_twin_drive(s): twin_drive(s, 1, 0, 6); s.both(3, 0, 0, P)
def p_sub_helm(s): base(s, -2, 2, 0, 0, 1); helm(s, 1, 0)
def p_hatch(s):
    m = 'tfmg:yellow_rebar_concrete'
    for x, z in ((-1, -1), (0, -1), (1, -1), (-1, 0), (1, 0), (-1, 1), (0, 1), (1, 1)):
        for y in range(0, 4): s.put(x, y, z, m if y < 2 or z >= 0 else 'create_submarine:copper_pressurizer')
    for y in range(0, 4): s.put(0, y, 0, 'ladder[facing=north]')
    s.put(0, 4, 0, 'iron_trapdoor[half=bottom,open=false,facing=north]')
# name: (function, joins, limits, driven in)
PARTS = dict(
    outboard=(p_outboard, 'Boat Engine one block aft of the transom, its cell level with the helmsman\'s feet; transom one block high in front of it, open above', 'waterline within 0.2 blocks of the bottom of the engine\'s cell for full thrust, nothing left 1.7 below it; one engine drives 400 mass at 9 blocks/s, 90 at 14', 'launch, cruiser, trawler, narrowboat'),
    helm_gear=(p_helm_gear, 'wheel on the deck, an odd row of encased cogwheels under it, a Swivel Bearing outside the stern', 'the rudder is glued and the bearing right-clicked once; wheel limit 40; 4 to 14 degrees/s', 'brigantine, steamer, longship, U-boat'),
    screw=(p_screw, 'shaft straight aft through the hull as an encased shaft', '32 RPM: no push past 9.6 blocks/s', 'steamer (4.3 blocks/s at 691 mass)'),
    twin_screw=(p_twin_screw, 'room x -3..3, 2 high, 3 long; one shaft aft on the centre line', '64 RPM: no push past 19 blocks/s; both engines need fuel', 'steamer (8.2 blocks/s at 691 mass)'),
    throttle=(p_throttle, 'on any floor within 256 blocks of the drive', 'prints at full ahead; needs a frequency of its own', 'steamer and all four submarines'),
    paddle_wheel=(p_paddle, 'two arms of encased cogwheels from the after deck; its own engine or the hold\'s', 'for show: it pushes nothing', 'steamer'),
    tier=(p_tier, 'any flat deck; the next tier stands on its roof, one narrower each side', 'keep the mass of all tiers under a third of the ship', 'steamer'),
    funnel=(p_funnel, 'any full block', 'only the lowest block smokes and has the enabled state; the rest are extensions', 'trawler, narrowboat, steamer'),
    square_rig=(p_square_rig, 'mast foot on the keel or deck', 'pulls best with the wind behind, a third as well from the side, not at all past 120 degrees; 6 to 13 canvas blocks are enough', 'longship, brigantine'),
    derrick=(p_derrick, 'mast foot on the deck', 'for show', 'trawler'),
    air_plant=(p_air_plant, '3 wide, 5 long, one pipe down to a vent in the bottom', 'nothing on top of the Electrolyzer or Diffuser; submarine 20 seconds after it starts', 'all four submarines'),
    ballast=(p_ballast, 'engine, 1:4 gear and pump 3 wide, 2 high, 4 long; tanks overhead with a vent touching one of them', 'one tank for every 75 mass; the sea comes to the middle of the tanks when it is up', 'all four submarines'),
    twin_drive=(p_twin_drive, 'an engine, transmission and shaft each side, screws outside the hull', '32 RPM; screws level with the middle of the wet hull', 'all four submarines'),
    sub_helm=(p_sub_helm, 'floor 5 wide and 2 deep behind the glass', 'links in pairs: one frequency for the throttle, one for each side', 'explorer, whale, Nautilus'),
    hatch=(p_hatch, 'a ladder against a bulkhead under it', 'trapdoors rated 100 m, ladder 21 m', 'explorer'))
if __name__ == '__main__':
    import os
    os.makedirs(f'{OUT}/schematics/parts', exist_ok=True); os.makedirs(f'{OUT}/renders/parts', exist_ok=True)
    for n in sys.argv[1:] or print(*PARTS) or []:
        s = Ship('part ' + n); s.solid = set(); s.inner = set(); PARTS[n][0](s); f, t = book(s)
        try: shutil.copyfile(f'/root/lab/out/{f}.txt.nbt', f'{OUT}/schematics/parts/{n}.nbt')
        except FileNotFoundError: print(n, 'not built:', report(t)[:300])
        shutil.copyfile(f'/root/lab/out/{f}.json', f'{OUT}/schematics/parts/{n}.model.json')
        picture(f, f'{OUT}/renders/parts/{n}.png', views=((40, 22),), W=600, H=440); print(n, s.size()[3:], len(s.b))
