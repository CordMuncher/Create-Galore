#!/usr/bin/env python3
"""Gives a test world the Nether and the End (rig worlds are made with the overworld alone): add_dims.py SAVE/level.dat,
with the game closed, or it saves over it. Needs pip's nbtlib."""
import sys

import nbtlib
from nbtlib import Compound, String

level = nbtlib.load(sys.argv[1])
dimensions = level['Data']['WorldGenSettings']['dimensions']
dimensions['minecraft:the_nether'] = Compound(
    type=String('minecraft:the_nether'),
    generator=Compound(type=String('minecraft:noise'), settings=String('minecraft:nether'),
                       biome_source=Compound(type=String('minecraft:multi_noise'), preset=String('minecraft:nether'))))
dimensions['minecraft:the_end'] = Compound(
    type=String('minecraft:the_end'),
    generator=Compound(type=String('minecraft:noise'), settings=String('minecraft:end'),
                       biome_source=Compound(type=String('minecraft:the_end'))))
level.save()
print('dimensions:', ', '.join(dimensions))
