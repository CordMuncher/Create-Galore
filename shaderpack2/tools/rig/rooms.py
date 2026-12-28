#!/usr/bin/env python3
"""Builds the test rooms of scenes.json's room_* scenes into the running rig's world: the places where a lamp's shadow,
bounced light and what lies off the screen decide the picture. They lie under the meadow west of the homestead, out of
the other scenes' sight; only the one with the window stands above it, at the wood's edge. They are written as one
function of a small datapack, so building takes seconds. Run it once per world, and again to repair it.

    rooms.py [WORLD]          # after rig.py start"""
import json, math, os, pathlib, random, subprocess, sys

HERE = pathlib.Path(__file__).resolve().parent
SLIM = pathlib.Path(os.environ.get('SLIM', '/home/user/cg-slim'))
out = []


def fill(x0, y0, z0, x1, y1, z1, block):
    out.append(f'fill {x0} {y0} {z0} {x1} {y1} {z1} {block}')


def put(x, y, z, block):
    out.append(f'setblock {x} {y} {z} {block}')


def room(x0, z0, x1, z1, top, wall, floor, roof):
    """A closed box: the floor at 108, the roof at the height top."""
    fill(x0, 109, z0, x1, top, z1, wall)
    fill(x0 + 1, 109, z0 + 1, x1 - 1, top - 1, z1 - 1, 'air')
    fill(x0 + 1, 108, z0 + 1, x1 - 1, 108, z1 - 1, floor)
    fill(x0, top, z0, x1, top, z1, roof)


# A white room with one window to the east, a red wall and a blue one, in a wooden house on a small level plot
fill(344, 109, 248, 362, 120, 262, 'air')
fill(344, 98, 249, 358, 107, 261, 'dirt')
fill(344, 108, 249, 358, 108, 261, 'grass_block')
fill(345, 109, 250, 357, 115, 260, 'spruce_planks')
room(346, 251, 356, 259, 114, 'white_concrete', 'birch_planks', 'white_concrete')
fill(346, 109, 251, 356, 113, 251, 'red_concrete')
fill(346, 109, 259, 356, 113, 259, 'light_blue_concrete')
fill(356, 110, 254, 356, 112, 256, 'air')
fill(357, 110, 254, 357, 112, 256, 'air')

# The rest is written as if it stood on the meadow and put DOWN blocks lower
above = len(out)

# One lantern behind a fence, an open trapdoor, iron bars and stairs
room(331, 251, 343, 261, 114, 'birch_planks', 'spruce_planks', 'dark_oak_planks')
fill(338, 109, 252, 338, 110, 254, 'oak_fence')
fill(338, 109, 256, 338, 110, 256, 'spruce_trapdoor[facing=west,open=true]')
fill(338, 109, 257, 338, 110, 258, 'iron_bars')
fill(338, 109, 259, 338, 109, 260, 'oak_stairs[facing=east]')
fill(338, 110, 259, 338, 110, 260, 'oak_slab[type=top]')
put(341, 109, 256, 'oak_fence')
put(341, 110, 256, 'lantern')

# Four lamps of four colours round four pillars
room(331, 264, 343, 274, 114, 'white_concrete', 'smooth_quartz', 'white_concrete')
for x in (335, 339):
    for z in (267, 271):
        fill(x, 109, z, x, 113, z, 'quartz_pillar')
put(332, 109, 265, 'soul_lantern')
put(342, 109, 265, 'shroomlight')
put(337, 109, 273, 'redstone_torch')
put(342, 109, 270, 'pearlescent_froglight')

# A dark room beside a lit one, with a crack one block wide between them
room(346, 263, 360, 273, 114, 'stone_bricks', 'oak_planks', 'spruce_planks')
fill(353, 109, 264, 353, 113, 272, 'stone_bricks')
fill(353, 109, 268, 353, 111, 268, 'air')
put(358, 112, 268, 'lantern')
put(358, 113, 268, 'chain')

# A lantern behind a big cogwheel that turns
room(331, 277, 343, 287, 114, 'birch_planks', 'spruce_planks', 'dark_oak_planks')
put(338, 111, 282, 'create:large_cogwheel[axis=x]')
put(339, 111, 282, 'create:creative_motor[facing=west]')
put(341, 113, 281, 'lantern[hanging=true]')

# A hall with a polished floor; its lamps and the coloured half of its walls stand over the picture's edge
room(346, 277, 362, 287, 117, 'white_concrete', 'polished_deepslate', 'dark_oak_planks')
fill(347, 108, 279, 361, 108, 280, 'create:brass_block')
fill(362, 113, 278, 362, 116, 286, 'red_concrete')
fill(346, 113, 287, 362, 116, 287, 'yellow_concrete')
for x in (351, 356, 360):
    for z in (280, 284):
        fill(x, 115, z, x, 116, z, 'chain')
        put(x, 114, z, 'lantern')

DOWN = 38
out[above:] = [' '.join(str(int(w) - DOWN) if n in ((2, 5) if c.startswith('fill') else (2,)) else w
                        for n, w in enumerate(c.split(' '))) for c in out[above:]]

# A cave with one torch
fill(330, 38, 250, 352, 58, 274, 'stone')
rock = random.Random(4)
for _ in range(16):
    cx, cy, cz, r = rock.uniform(336, 346), rock.uniform(44, 47), rock.uniform(256, 268), rock.uniform(2.2, 3.6)
    for y in range(int(cy - r), int(cy + r) + 1):
        for z in range(int(cz - r), int(cz + r) + 1):
            w = r * r - (y - cy) ** 2 - (z - cz) ** 2
            if w > 0:
                w = math.sqrt(w)
                fill(max(332, round(cx - w)), max(42, y), z, min(350, round(cx + w)), max(42, y), z, 'air')
put(341, 42, 262, 'cobblestone')
put(341, 43, 262, 'torch')

pack = SLIM / 'saves' / (sys.argv[1] if len(sys.argv) > 1 else 'vision') / 'datapacks' / 'rig_rooms'
where = pack / 'data' / 'rig' / 'function'
where.mkdir(parents=True, exist_ok=True)
(pack / 'pack.mcmeta').write_text(json.dumps({'pack': {'pack_format': 48, 'description': 'Test rooms for the rig'}}))
(where / 'rooms.mcfunction').write_text('\n'.join(out) + '\n')
subprocess.run([sys.executable, str(HERE / 'rig.py'), 'do', 'cmd gamemode spectator', 'view 348 130 262 0 90', 'frames 3', 'chunks 100',
                'cmd forceload add 330 249 362 290', 'cmd reload', 'frames 10', 'cmd datapack enable "file/rig_rooms"', 'frames 5', 'cmd function rig:rooms', 'cmd forceload remove all', 'frames 5', 'chunks 100'], check=True)
