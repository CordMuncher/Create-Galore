from rig import *
from boats import deck, door
ENC = 'create:andesite_encased_cogwheel[axis=y,top_shaft=%s,bottom_shaft=false]'
def helm_gear(s, wheel_z, stern_z, y, blade=(2, 2), m='create_high_seas:rudder[axis=x]', wheel_y=None, casing='andesite'):
    """The working helm for a sailing ship. A Steering Wheel on the deck turns a row of encased cogwheels at height y that runs
    aft, one block each, to a Swivel Bearing outside the stern at stern_z; a High Seas Rudder of blade = (blocks fore and
    aft, blocks deep) hangs under the bearing on its own glue and swings with the wheel."""
    assert (stern_z - wheel_z) % 2, 'an odd number of cogwheels, or the ship turns the wrong way'
    wy = wheel_y or y + 1
    for z in range(wheel_z, stern_z): s.put(0, y, z, (ENC % ('true' if z == wheel_z else 'false')).replace('andesite', casing))
    for h in range(y + 1, wy): s.put(0, h, wheel_z, 'create:shaft[axis=y]')
    s.put(0, wy, wheel_z, 'simulated:steering_wheel[facing=south,on_floor=true]')
    s.put(0, y, stern_z, 'simulated:swivel_bearing[facing=down,assembled=false,powered=false]')
    for a in range(blade[0]):
        for h in range(blade[1]): s.put(0, y - 1 - h, stern_z + a, m)
    s.glue = getattr(s, 'glue', []) + [((0, y - blade[1], stern_z), (0, y - 1, stern_z + blade[0] - 1))]
    s.swivel = (0, y, stern_z)
def sloop(hull='betterend:umbrella_tree_planks', stripe='smooth_quartz', bottom='mangrove_planks', wood='spruce', sail='white', name='Sloop', helm='engine', jibs=True):
    s = Ship(name); P = wood + '_planks'; S = wood + '_slab[type=%s]'
    H = Hull(plan=[(0, .6), (1.5, 1.3), (3.5, 2.2), (7, 3.4), (15, 3.4), (18, 2.4)], keel=[(0, 2.6), (1.5, 1.2), (3, 0), (11, 0), (14.5, 1), (18, 2)], sheer=[(0, 6), (2, 6), (4.5, 5), (8, 4), (18, 4)],
             bilge=[(0, 3), (4, 2), (8, 1.4), (12, 1.5), (18, 2)], flat=[(0, .4), (4, 1.2), (8, 2.4), (12, 2.2), (18, 1)], turn=.65)
    s.strakes(H, lambda x, y, z, t: bottom if y < 2 else stripe if t == 0 else hull, stem=P, cap=P)
    # Foredeck, side decks, a cockpit floor one block lower, the cabin's sole lower still.
    for x, y, z in sorted(s.inner):
        cabin = 6 <= z <= 11
        if y == (4 if z < 5 else 3) and z < 12 and not (cabin and abs(x) < 2): s.put(x, y, z, S % 'top')
        if y == 2 and z >= 12: s.put(x, y, z, S % 'top')
    # Cabin trunk with portholes; the companionway opens aft.
    for z in range(6, 12):
        for x in range(-2, 3):
            if abs(x) == 2 or z == 6: s.put(x, 3, z, P); s.put(x, 4, z, 'create:ornate_iron_window_pane[east=false,north=true,south=true,west=false]' if abs(x) == 2 and z in (7, 9, 10) else stripe)
            s.put(x, 5, z, S % 'bottom')
    for z in range(7, 12):
        for x in (-1, 0, 1): s.put(x, 1, z, S % 'top')
    s.put(0, 2, 11, f'{wood}_stairs[facing=south,half=bottom]')
    s.put(-1, 2, 7, 'red_bed[facing=north,part=head]'); s.put(-1, 2, 8, 'red_bed[facing=north,part=foot]'); s.put(1, 2, 7, 'chest[facing=west,type=single]'); s.put(1, 2, 8, 'crafting_table'); s.put(1, 2, 9, 'barrel[facing=west,open=false]')
    s.put(0, 4, 8, 'lantern[hanging=true]')
    for z in (13, 14): s.both(2, 3, z, f'{wood}_stairs[facing=east,half=bottom]')
    # Mast, boom, gaff mainsail, jib on the bowsprit.
    pole(s, 0, 5, 4, 17); spar(s, 6, 13, 6, 0, axis='z')
    fore_aft(s, 0, {**{y: (6, 12, None, None) for y in range(7, 10)}, **{10 + i: (6 + i, 12, 'upper', None) for i in range(7)}}, lambda y, z: sail)
    if jibs:
        for z in range(-4, 0): s.put(0, 6, z, f'aeronauticswinds:yard[axis=z,negative={str(z > -4).lower()},positive=true]')
        jib(s, -4, 4, 7, color=lambda y, z: sail)
    if helm == 'rudder': helm_gear(s, 13, 18, 2)
    else: outboard(s, 3, 18); s.put(0, 1, 17, 'create_high_seas:rudder[axis=x]')  # a fixed rudder: it tells the sails which end is the bow
    s.put(2, 3, 16, 'simulated:physics_assembler[face=floor,facing=west]')
    return s
if __name__ == '__main__':
    s = sloop(); n, t = book(s); print(report(t)[:1500]); picture(n, '/root/lab/out/sloop.png', water=2.8, views=((48, 12), (215, 22)))
