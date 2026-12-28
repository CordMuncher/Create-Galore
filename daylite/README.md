# Daylite

Vector's painted daylight for a fraction of its cost: a shader pack for Iris, made for the Create Galore pack and its
Bridge mod. It aims for the same picture (`shaderpack2/ART.md` is the look of both) and keeps what makes Vector its own:
plants, water and mist answer to your machines, and the frame is built for DLSS and FSR. What it leaves out is the light
that Vector traces for every pixel and every lamp. Daylite lights the world with a shadow map, the game's own light levels
and a small grid round you that knows what each place sees of the sky and gets from the things near it.

## The goal

**You should have to look twice to tell a Daylite picture from a Vector one, and it should cost about 40% of it on Medium and
about half of it on Ultra.** (The first aim for Medium was a third. The estimate says 43%, and most of that is drawing the
world, which costs the same in any pack.)

What the pack itself costs on an RTX 4080 SUPER at 1440p with DLSS Quality (1707 x 960 drawn), in milliseconds a frame,
the upscaler (1.3) left out, by day over a meadow. **These are estimates** (see "What a frame costs"), and so is Vector's own part, about
7.2 there. The world is what that card took for it with Vector, twice measured: the time goes into chunks, triangles and Distant
Horizons, so no shader work gets far below it. A level saves on it and on the
shadow map only by drawing less (a shorter shadow distance, or no shadow map).

| | Low | Medium | High | Ultra |
|---|---|---|---|---|
| Whole frame, by day | 2.3 (32%) | 3.1 (43%) | 3.5 (49%) | 3.8 (53%) |
| The world drawn once, with its plants | 2.15 | 2.15 | 2.25 | 2.25 |
| Sun shadow map | none | 0.75 | 1.05 | 1.35 |
| Lighting, sky, clouds, air: one pass | 0.07 | 0.08 | 0.13 | 0.13 |
| Corners, coloured light, maps, bloom, final | 0.07 | 0.07 | 0.09 | 0.09 |
| Water that fills the view, on top | 0.05 | 0.1 | 0.2 | 0.2 |

## The four levels

| | Low | Medium | High | Ultra |
|---|---|---|---|---|
| For | laptops, weak cards | most players | a good card | a strong card |
| Sun | the lie of the land, clouds, Minecraft's sky light | shadow map, 64 blocks | sharper, 80 blocks, soft edges | finest, 96 blocks |
| Shade | what lies round each place: sky, bounce light, soft shadows | the same, quicker | the same | the same |
| Corners | Minecraft's smooth lighting | from the depth buffer | the same | finer |
| Lamps | Minecraft's light in amber | the same | each lamp's own colour, mixing, round corners | the same, and blocks, fences, stairs and cogwheels throw shadows in it |
| Clouds | the same clouds, shapes and light | surer outlines | finer heaps close by, each in the shade of the next | the surest outlines |
| Water | waves, sky, wakes, foam, wash; its colour laid over what is under it | bends what is under it | mirrors the shore | finer, further |
| Surfaces | colour | gloss, wet ground | relief, puddles | shiny things mirror |
| Air | haze of distance, evening gold | mist, curtains of rain, smog | sunbeams | the same |

On every level: grass, leaves and water move with the one wind, part for you and lie flat under a rotor; boats leave wakes
and foam; the hours, the sky, the haze and the grade are the painted daylight's.

## How a frame is built

1. Small maps, a share a frame: the air's tables, the clouds' shadows and mirror image, the far land's shadows, the wakes, where
   mist can lie, and what all of the water shares (`lib/water_maps.glsl`): the sky and the land it mirrors, the wind on it, the
   light lines under it. After the shadow map, where the sun gets to in the air round you (High and Ultra), and with coloured
   light the sixteen lamps nearest you (`lib/near_lamps.glsl`).
   And a coarse map of how far the view goes before it meets a cloud, new every frame. Fly through a cloud and you leave a
   lane in it, on every level (`lib/cloud_lane.glsl`): a small map, only made while there is one.
2. The sun's shadow map (not on Low).
3. A few cells of the grid that knows what lies round each place near you: how much sky it sees, what the blocks there send
   it, whether the sun gets there (`lib/surroundings.glsl`). Short rays through the Bridge's copy of the blocks find it out.
4. The world once, into a G-buffer of 16 bytes a pixel (`lib/buffers.glsl`): colour, normal, light levels, gloss, motion.
5. One full-screen pass (`program/light.fsh`): light on every surface, the sky, the clouds and the air, in one go.
6. What is see-through over it. Everything puts the air in front of itself, so no pass comes after it for that. (Water leaves
   out the inside of a boat itself: Iris holds back the mask Minecraft has for it.)
7. The hand-off to DLSS or FSR (`program/dlss.fsh`), then bloom and the final grade.

Rays go through the blocks in step 3, two dozen for each cell of 2 blocks, a few thousand cells a frame, and on Ultra in step 5
for the lamps' shadows, below. The coloured light of High and Ultra spreads from block to block: whole blocks stop it, a
fence doesn't.
Both read the Bridge's copy of the blocks round you, 96 x 64 x 96 of them.

That coloured light (`program/colored_light.csh`) is a box of 96 x 64 x 96 blocks round the camera. Each block keeps its four
strongest lamps, where they stand and how much of their light finds its way there (`lib/lamp_list.glsl`), so a pool of light
is round and has the lamp's true distance in it, and what walls send back in their own colour. Half the blocks take a turn
each frame, and those round which nothing changes sleep. `lib/colored_light.glsl` is what the other passes ask:
`lamps_on()` for a surface, `lamps_in_air()` for a point in the air.

Where lamps of different colours meet, the strongest at a place gives it its colour, else they would add up to white. Glints on
polished floors come from the sixteen lamps nearest you, not from a block's four: those change from block to block, and a glint
would be cut there.

On Ultra (`LAMP_SHADOWS`) each surface asks the lamps its block knows of whether it sees them: one walk from block to block to
each, sixteen blocks at most, that tests whole blocks and the boxes of a shape (`lib/lamp_shadow.glsl`). A lamp in sight gives what
its distance says, not what came round from block to block, so light through a gap is as bright as the room it comes from. The
edges are soft by how deep the ray goes into what stands in the way, so there is nothing to smooth from frame to frame. Mobs,
ships and moving contraptions throw no shadow in lamplight, a cogwheel's stands still, and grates and bars throw half of one.
In the rig a room with one lamp takes the light pass a fifth longer, a cabin with several about half: by the table above some
0.1 ms. Where no lamp is near nothing is walked, though the longer program may cost a card a little there as well.

A ship's blocks aren't in the Bridge's copy, nor are the lamps on board. Where Minecraft's own light level says far more
than the lamps of the copy give, a ship, what stands on it and your hand are lit by that level, as on Low and Medium
(`lamps_on()`, `aboard`). The G-buffer keeps a bit for a ship's blocks; the vertex stage knows them by their matrix.

## What a frame costs

Timed on a real card so far: version 0.2 on an RTX 4080 SUPER at a busy base, from a boat, at 1440p with DLAA (no lower
resolution) and without frame generation. Painted Daylight 1.2 was timed at dusk, Daylite by night.

| | Medium | High | Ultra | Painted Daylight |
|---|---|---|---|---|
| Frames a second | 78 | 67 | 65 | 45 |
| The card, ms a frame (the upscaler counted) | 10.0 | 12.2 | 12.8 | 18.7 |
| The processor, ms a frame (waiting counted) | 12.4 | 14.7 | 15.1 | 21.8 |

It depends on where you look: over that whole session Medium ran at 54 to 80, High at 42 to 68, Ultra at 44 to 65 and Painted
Daylight at 34 to 47.

By day over a meadow, in milliseconds, the upscaler left out. **These are estimates**, made before that:

| | Low | Medium | High | Ultra |
|---|---|---|---|---|
| RTX 4080 SUPER, 1440p, DLSS Quality | 2.3 | 3.1 | 3.5 | 3.8 |
| RTX 3070 laptop, 1080p, DLSS Quality | 4.3 | 5.8 | 6.6 | 7.2 |
| GTX 1650, 1080p, FSR Performance | 12 | 16 | 18 | 19 |
| Time in the software renderer, of Vector's: meadow, shore, village at night | 46, 33, 33% | 45, 44, 41% | 59, 59, 56% | 61, 72, 56% |
| The processor's time at a busy base, of Vector's (without shaders 29%) | 70% | 72% | 76% | 83% |
| Memory on the card at 1440p (Vector: 1177 MB) | 335 MB | 355 MB | 422 MB | 502 MB |

How sure this is:

- **At a busy base the processor sets the pace, not the card.** Painted Daylight ran at 43 frames a second there on an RTX 4080 SUPER with
  the card waiting. A pack adds two things there. Mobs are drawn a second time for the shadow map, which is a quarter of the frame's time with
  Vector; Low and Medium leave them out, High and Ultra keep the near ones. And with any pack loaded every mob and chest takes the game longer
  to write. The row is timed in the rig with a driver that draws nothing; runs of one pack lie up to a fifth apart.
- **Drawing the world and the shadow map is most of it on the card** (2.1 of Low's 2.3 ms). The world was measured on a 4080 SUPER with
  Vector 0.7.5 and again with Painted Daylight, and swings by a quarter. The shadow map was measured once, and how much less a shorter one
  costs is a guess.
- **The pack's own programs** come from how long AMD's compiler makes them, set against Vector's passes measured on that card. Any one of them
  may take half or twice as long.
- **The two smaller cards** are the big one's numbers times what they are slower by. Read them as "half to twice".
- **The software renderer** is the real game, timed, on a processor. It makes too much of vertices, so it says
  which of two packs is dearer and not by how many milliseconds.

Loading the pack takes about half as long as Vector.

## What is shared with Vector

`shared.py` lists the files that are the same in both packs (sky, wind, plants, waves, wakes, foam, the tone curve and so on)
and copies them from `shaderpack2/`. Change them there, then run it. `python3 daylite/shared.py --check` says what differs.
A file that Daylite needs otherwise leaves the list and becomes its own.

## Working on it

- `python3 daylite/programs.py` after adding or removing a program.
- `python3 daylite/tools/check.py [part of a name]` compiles every program at every level.
- `python3 daylite/tools/lamp_tester.py settle|walk|crowd|leaks` runs the coloured light without the game: how fast a lamp
  settles, what walking changes, whether many lamps stay steady, whether a wall lets light through.
- `python3 daylite/tools/cloud_tester.py` draws the clouds without the game, beside Vector's: any hour, height and weather, with the
  texture reads a pixel, the time and how much jumps when you move. `daylite/tools/cloud_bake.py` bakes their light and small heaps.
- `python3 daylite/tools/price_branch.py BRANCH` says what a branch adds to a frame, per program and level, without the game;
  `gpu_stats.py --ways` how long each program is, `memory.py` what a level keeps on the card.
- `python3 daylite/tools/rig_cost.py run SCENE PACK ...` times packs in the rig, and with `--save` counts what each pass has
  to do; `rig_cost.py draws VIEW PACK ...` tells what each pack asks of the processor there. `frame_price.py` makes milliseconds on
  three real cards of the counts. The top of each file says what its numbers rest on.
- `daylite/build.sh` makes the zip.
- The rig that runs the real game without a screen is Vector's: `shaderpack2/tools/rig`
  (`OPTS="..." ./sync.sh Daylite ../../../daylite/shaders`).

Clean room: no other pack's source is opened or copied. Papers, talks and maths are fine.
