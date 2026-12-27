#!/usr/bin/env python3
"""Builds the test world's scenes with commands through rig.py (the game has to run, in the world to build in):

    build.py homestead X Y Z     # a cabin, a field, a path with lanterns (Y: the ground's top block)
    build.py workshop X Y Z      # a Create workshop: cogs, brass, copper, a water wheel, windows
    build.py dock X Y Z          # a jetty with lanterns and a boathouse (Y: the water's top block)
    build.py cave X Y Z          # a hollow with a stair, ores, a lamp, a torch and a pool
    build.py base X Y Z          # what makes the processor sweat: storage, machines, pens and torches on 60 x 56 blocks

The spots the scenes use are in world/README.md."""
import pathlib, subprocess, sys

RIG = pathlib.Path(__file__).resolve().parent.parent / 'rig.py'


class Site:
    """Commands in blocks from the spot's corner."""

    def __init__(self, x, y, z):
        self.at, self.cmds = (x, y, z), []

    def p(self, x, y, z):
        return '%d %d %d' % (self.at[0] + x, self.at[1] + y, self.at[2] + z)

    def fill(self, a, b, block, how=''):
        self.cmds.append(('fill %s %s %s %s' % (self.p(*a), self.p(*b), block, how)).strip())

    def set(self, p, block):
        self.cmds.append('setblock %s %s' % (self.p(*p), block))

    def level(self, a, b, ground, up=18, down=6, edge='grass_block'):
        """A flat piece of land from a to b: air above, earth below."""
        self.fill((a[0], 1, a[1]), (b[0], up, b[1]), 'air')
        self.fill((a[0], -down, a[1]), (b[0], -1, b[1]), 'dirt')
        self.fill((a[0], 0, a[1]), (b[0], 0, b[1]), edge)


def homestead(s):
    s.level((-4, -4), (30, 30), 'grass_block')
    # The cabin: 9 by 7, stone foot, log posts, plank walls, a pitched roof of dark stairs.
    s.fill((6, 0, 8), (14, 0, 14), 'cobblestone')
    s.fill((6, 1, 8), (14, 4, 14), 'oak_planks')
    s.fill((7, 1, 9), (13, 4, 13), 'air')
    s.fill((7, 0, 9), (13, 0, 13), 'spruce_planks')
    for x in (6, 14):
        for z in (8, 14):
            s.fill((x, 1, z), (x, 4, z), 'stripped_oak_log')
    for i in range(5):  # the roof's two slopes, ridge along x
        s.fill((5, 4 + i, 7 + i), (15, 4 + i, 7 + i), 'dark_oak_stairs[facing=south]')
        s.fill((5, 4 + i, 15 - i), (15, 4 + i, 15 - i), 'dark_oak_stairs[facing=north]')
        if i < 4:
            for x in (6, 14):
                s.fill((x, 5 + i, 9 + i - (i > 3)), (x, 5 + i, 13 - i), 'oak_planks') if 9 + i <= 13 - i else None
    s.fill((5, 8, 11), (15, 8, 11), 'dark_oak_slab[type=bottom]')
    s.fill((7, 4, 9), (13, 4, 13), 'air')
    s.fill((9, 1, 8), (9, 2, 8), 'air')
    s.set((9, 1, 8), 'spruce_door[half=lower,facing=south]')
    s.set((9, 2, 8), 'spruce_door[half=upper,facing=south]')
    for x in (7, 11, 12):
        s.set((x, 2, 8), 'glass_pane[east=true,west=true]')
    for x in (8, 9, 11, 12):
        s.set((x, 2, 14), 'glass_pane[east=true,west=true]')
    for z in (10, 11, 12):
        s.set((14, 2, z), 'glass_pane[north=true,south=true]')
        s.set((14, 3, z), 'glass_pane[north=true,south=true]')
    s.fill((6, 1, 11), (6, 9, 11), 'bricks')
    s.set((6, 10, 11), 'campfire[lit=true]')
    # Inside: a table, a bed, a stove, a rug, a lantern under the beam.
    s.fill((7, 3, 11), (13, 3, 11), 'stripped_spruce_log[axis=x]')
    s.set((10, 2, 11), 'lantern[hanging=true]')
    s.set((7, 1, 13), 'furnace[facing=north,lit=true]')
    s.set((8, 1, 13), 'crafting_table')
    s.set((12, 1, 9), 'red_bed[facing=east,part=foot]')
    s.set((13, 1, 9), 'red_bed[facing=east,part=head]')
    s.fill((9, 1, 11), (11, 1, 12), 'red_carpet')
    s.set((13, 1, 13), 'bookshelf')
    s.set((13, 2, 13), 'potted_azure_bluet')
    s.set((12, 1, 13), 'barrel[facing=up]')
    # The path, lantern posts, a fence, the garden.
    for i, z in enumerate(range(7, -5, -1)):
        x = 9 + (i // 4)
        s.fill((x - 1, 0, z), (x, 0, z), 'dirt_path')
    for x, z in ((6, 4), (13, -1), (17, 6)):
        s.fill((x, 1, z), (x, 2, z), 'spruce_fence')
        s.set((x, 3, z), 'lantern')
    s.fill((17, 0, 9), (25, 0, 17), 'farmland[moisture=7]')
    s.fill((21, 0, 9), (21, 0, 17), 'water')
    s.fill((17, 1, 9), (20, 1, 17), 'wheat[age=7]')
    s.fill((22, 1, 9), (23, 1, 17), 'carrots[age=7]')
    s.fill((24, 1, 9), (25, 1, 17), 'wheat[age=4]')
    s.fill((16, 1, 8), (26, 1, 8), 'oak_fence[east=true,west=true]')
    s.fill((16, 1, 18), (26, 1, 18), 'oak_fence[east=true,west=true]')
    s.fill((26, 1, 8), (26, 1, 18), 'oak_fence[north=true,south=true]')
    for x, z, f in ((4, 9, 'poppy'), (4, 10, 'cornflower'), (4, 12, 'oxeye_daisy'), (5, 13, 'poppy'), (4, 14, 'allium'),
                    (11, 7, 'dandelion'), (12, 7, 'pink_tulip'), (7, 7, 'orange_tulip'), (13, 7, 'azure_bluet')):
        s.set((x, 1, z), f)
    for x, z in ((0, 2), (1, 5), (2, 3), (15, 2), (17, 1), (20, 3), (22, 5), (24, 2), (2, 18), (6, 20), (9, 19), (12, 22),
                 (0, 12), (1, 15), (19, 5), (26, 4), (4, 24), (15, 25), (20, 22), (23, 26)):
        s.set((x, 1, z), 'short_grass')
    s.fill((1, 1, 22), (3, 2, 24), 'hay_block')
    s.set((3, 3, 23), 'hay_block[axis=x]')
    # Two trees you can stand under, and a white wall with a corner to read the light's colours on.
    s.cmds.append('place feature minecraft:fancy_oak %s' % s.p(22, 1, 24))
    s.cmds.append('place feature minecraft:oak %s' % s.p(-1, 1, 8))
    s.cmds.append('place feature minecraft:cherry %s' % s.p(12, 1, 24))
    s.fill((-3, 1, -3), (-3, 3, 1), 'white_concrete')
    s.fill((-2, 1, -3), (0, 3, -3), 'white_concrete')


def workshop(s):
    s.level((-3, -3), (22, 16), 'grass_block')
    # The hall: 17 by 11, brick piers, big windows south, a shingled roof with skylights, doors open to the north.
    s.fill((0, 0, 0), (16, 0, 10), 'polished_andesite')
    s.fill((0, 1, 0), (16, 6, 10), 'bricks')
    s.fill((1, 1, 1), (15, 6, 9), 'air')
    for x in (2, 6, 10, 14):
        s.fill((x - 1, 2, 10), (x + 1, 5, 10), 'create:framed_glass')
        s.fill((x - 1, 3, 0), (x + 1, 5, 0), 'create:framed_glass')
    s.fill((7, 1, 0), (9, 4, 0), 'air')
    s.fill((-1, 7, -1), (17, 7, 11), 'create:copper_shingle_slab' if False else 'spruce_slab[type=bottom]')
    s.fill((3, 7, 4), (13, 7, 6), 'create:framed_glass')
    s.fill((1, 0, 4), (15, 0, 6), 'spruce_planks')
    # The machines: a motor driving large cogs along the back wall, a press and a mixer on brass, tanks, belts of light.
    s.set((1, 2, 8), 'create:creative_motor[facing=east]')
    s.fill((2, 2, 8), (14, 2, 8), 'create:shaft[axis=x]')
    s.set((4, 2, 8), 'create:large_cogwheel[axis=x]')
    s.set((8, 2, 8), 'create:large_cogwheel[axis=x]')
    s.set((4, 3, 7), 'create:cogwheel[axis=x]')
    s.set((12, 2, 8), 'create:flywheel[axis=x]')
    s.fill((2, 1, 2), (4, 1, 2), 'create:brass_casing')
    s.set((3, 2, 2), 'create:depot')
    s.set((3, 4, 2), 'create:mechanical_press[facing=east]')
    s.set((2, 2, 2), 'create:brass_casing')
    s.set((2, 3, 2), 'create:brass_casing')
    s.fill((12, 1, 1), (13, 4, 2), 'create:fluid_tank')
    s.fill((15, 1, 1), (15, 3, 3), 'create:copper_casing')
    s.set((15, 4, 2), 'copper_block')
    s.fill((10, 1, 2), (10, 1, 2), 'create:basin')
    s.set((10, 3, 2), 'create:mechanical_mixer')
    s.fill((1, 1, 5), (1, 2, 6), 'create:andesite_casing')
    s.set((1, 3, 5), 'create:cuckoo_clock[facing=east]')
    s.fill((15, 1, 7), (15, 1, 8), 'iron_block')
    s.set((15, 2, 7), 'gold_block')
    s.set((15, 2, 8), 'create:railway_casing')
    for x in (4, 8, 12):
        s.set((x, 6, 5), 'lantern[hanging=true]')
        s.fill((x, 6, 5), (x, 6, 5), 'create:rose_quartz_lamp[powering=true]' if False else 'lantern[hanging=true]')
    # Outside: a water wheel in its race, a chimney with a fire, a brass sign of a gate.
    s.fill((18, 0, 2), (18, 0, 12), 'water')
    s.set((18, 3, 6), 'create:large_water_wheel[axis=x]')
    s.fill((5, 1, -2), (5, 4, -2), 'create:brass_casing')
    s.fill((11, 1, -2), (11, 4, -2), 'create:brass_casing')
    s.fill((5, 5, -2), (11, 5, -2), 'create:brass_block')
    s.set((5, 6, -2), 'lantern')
    s.set((11, 6, -2), 'lantern')


def dock(s):
    s.fill((0, 1, 0), (2, 1, 22), 'spruce_planks')
    for z in range(1, 23, 5):
        for x in (0, 2):
            s.fill((x, -5, z), (x, 2, z), 'stripped_spruce_log')
        s.set((0, 3, z), 'lantern')
    s.fill((3, 1, 8), (9, 1, 16), 'spruce_planks')
    s.fill((3, 2, 16), (9, 4, 16), 'spruce_planks')
    s.fill((9, 2, 8), (9, 4, 16), 'spruce_planks')
    s.fill((3, 5, 7), (10, 5, 17), 'dark_oak_slab[type=bottom]')
    s.set((3, 2, 8), 'spruce_fence')
    s.fill((3, 2, 8), (3, 4, 8), 'spruce_fence')
    s.set((6, 4, 12), 'lantern[hanging=true]')
    s.set((8, 2, 15), 'barrel[facing=up]')
    s.set((7, 2, 15), 'barrel[facing=north]')
    s.cmds.append('summon boat %s {Type:"spruce",NoGravity:0b}' % s.p(5, 1, 3))


def cave(s):
    s.fill((-1, -1, -1), (15, 9, 13), 'deepslate')
    s.fill((0, 0, 0), (14, 6, 12), 'air')
    s.fill((0, 0, 0), (14, 0, 12), 'stone')
    s.fill((2, 1, 9), (6, 1, 12), 'stone')
    s.fill((9, 0, 7), (13, 0, 11), 'water')
    s.fill((9, -1, 7), (13, -1, 11), 'clay')
    s.fill((0, 5, 0), (5, 6, 4), 'deepslate')
    for p, b in (((0, 2, 6), 'gold_ore'), ((0, 3, 7), 'gold_ore'), ((14, 2, 3), 'diamond_ore'), ((7, 1, 13), 'copper_ore'),
                 ((8, 2, 13), 'copper_ore'), ((14, 1, 5), 'redstone_ore'), ((3, 1, 3), 'cobblestone'), ((4, 1, 3), 'cobblestone')):
        s.set(p, b)
    s.set((4, 2, 10), 'torch')
    s.set((11, 6, 3), 'lantern[hanging=true]')
    s.fill((12, 1, 1), (13, 1, 2), 'amethyst_block')
    s.set((12, 2, 1), 'amethyst_cluster[facing=up]')
    s.set((1, 1, 11), 'glow_lichen[down=true]')
    s.fill((6, 1, 0), (6, 6, 0), 'dripstone_block')


def base(s):
    """A base somebody has played in for weeks: everything Minecraft and Create draw one by one, and plenty of it."""
    s.level((0, 0), (59, 55), 'stone_bricks', up=14, down=3, edge='stone_bricks')
    for z in (6, 9, 12, 15, 18):
        s.fill((4, 1, z), (43, 1, z), 'chest[facing=south]')
    for x in range(4, 44, 2):
        s.set((x, 1, 21), 'oak_sign[rotation=0]')
        s.set((x, 1, 23), 'white_banner[rotation=8]')
    for x in range(4, 24, 3):
        s.set((x, 1, 26), 'red_bed[facing=south,part=foot]')
        s.set((x, 1, 27), 'red_bed[facing=south,part=head]')
    # The machines: shafts and cogs that turn, and presses, mixers, basins and depots, which have a renderer each.
    for z in range(30, 46, 2):
        s.set((3, 1, z), 'create:creative_motor[facing=east]')
        s.fill((4, 1, z), (23, 1, z), 'create:cogwheel[axis=x]' if z % 4 else 'create:shaft[axis=x]')
        s.fill((4, 3, z), (15, 3, z), 'create:mechanical_press' if z % 4 else 'create:mechanical_mixer')
        s.fill((4, 2, z + 1), (15, 2, z + 1), 'create:basin' if z % 4 else 'create:depot')
    # Pens, with as many beasts as such pens have.
    for n, kind in enumerate(('cow', 'sheep', 'pig', 'chicken', 'villager')):
        x = 27 + n * 6
        s.fill((x, 1, 30), (x + 5, 1, 45), 'oak_fence')
        s.fill((x + 1, 1, 31), (x + 4, 1, 44), 'air')
        for i in range(16):
            s.cmds.append('summon %s %s {NoAI:1b,PersistenceRequired:1b}' % (kind, s.p(x + 1 + i % 3, 1, 31 + i // 3 * 2)))
    for x in range(46, 58, 2):
        for z in range(6, 24, 3):
            s.cmds.append('summon armor_stand %s' % s.p(x, 1, z))
    s.fill((2, 1, 2), (57, 5, 2), 'oak_planks')
    for x in range(4, 56, 2):
        for y in (2, 4):
            s.cmds.append('summon item_frame %s {Facing:3b,Item:{id:"minecraft:clock",count:1}}' % s.p(x, y, 3))
    for x in range(2, 58, 5):
        for z in (4, 11, 20, 25, 29, 47, 52):
            s.set((x, 1, z), 'torch')


def main():
    if len(sys.argv) != 5:
        sys.exit(__doc__)
    site = Site(*map(int, sys.argv[2:5]))
    {'homestead': homestead, 'workshop': workshop, 'dock': dock, 'cave': cave, 'base': base}[sys.argv[1]](site)
    orders = ['cmd gamemode spectator', 'view %d %d %d 0 60' % (site.at[0], site.at[1] + 30, site.at[2] - 10), 'chunks 200']
    subprocess.run([sys.executable, str(RIG), 'do', *orders, *('cmd ' + c for c in site.cmds)], check=True)


main()
