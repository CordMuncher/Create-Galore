# Daylite

Vector's painted daylight for a fraction of its cost: a shader pack for Iris, made for the Create Galore pack and its
Bridge mod. It aims for the same picture (`shaderpack2/ART.md` is the look of both) and keeps what makes Vector its own:
plants, water and mist answer to your machines, and the frame is built for DLSS and FSR. What it leaves out is the light
that Vector traces for every pixel and every lamp. Daylite lights the world with a shadow map, the game's own light levels
and a small grid round you that knows what each place sees of the sky and gets from the things near it.

## The goal

**You should have to look twice to tell a Daylite picture from a Vector one, and it should cost about a third of it on
Medium and about half of it on Ultra.**

What the pack itself may cost on an RTX 4080 SUPER at 1440p with DLSS Quality (1707 x 960 drawn), in milliseconds a frame,
the upscaler (1.3) left out. Vector's own part stands at about 10.3 by day. Nobody has measured either on a card yet. The
world and the shadow map are what that card took for them in Vector 0.7.5, whose programs there did next to nothing: the
time goes into chunks, triangles and Distant Horizons, so no shader work gets far below it, and a level saves on them only by
drawing less (a shorter shadow distance, or no shadow map).

| | Low | Medium | High | Ultra |
|---|---|---|---|---|
| Whole frame, by day | 2.5 (24%) | 3.5 (34%) | 4.3 (42%) | 5.5 (53%) |
| The world drawn once | 2.0 | 2.0 | 2.1 | 2.1 |
| Sun shadow map | none | 0.8 | 1.0 | 1.2 |
| Corners | none | 0.05 | 0.1 | 0.2 |
| Coloured light | none | none | none | 0.3 |
| Lighting, sky, clouds, air: one pass | 0.3 | 0.45 | 0.85 | 1.4 |
| Maps, bloom, final | 0.2 | 0.2 | 0.25 | 0.3 |
| Water that fills the view, on top | 0.1 | 0.3 | 0.7 | 1.1 |

## The four levels

| | Low | Medium | High | Ultra |
|---|---|---|---|---|
| For | laptops, weak cards | most players | a good card | a strong card |
| Sun | the lie of the land, clouds, Minecraft's sky light | shadow map, 64 blocks | sharper, 80 blocks, soft edges | finest, 96 blocks |
| Shade | what lies round each place: sky, bounce light, soft shadows | the same, quicker | the same | the same |
| Corners | Minecraft's smooth lighting | from the depth buffer | the same | finer |
| Lamps | Minecraft's light in amber | the same | the same | each lamp's own colour, mixing, round corners |
| Clouds | the same clouds, shapes and light | surer outlines | finer heaps close by, each in the shade of the next | the surest outlines |
| Water | waves, sky, wakes, foam, wash | bends what is under it | mirrors the shore | finer, further |
| Surfaces | colour | gloss, wet ground | relief, puddles | shiny things mirror |
| Air | haze of distance | mist | sunbeams | the same |

On every level: grass, leaves and water move with the one wind, part for you and lie flat under a rotor; boats leave wakes
and foam; the hours, the sky, the haze and the grade are the painted daylight's.

## How a frame is built

1. Small maps, a share a frame: the air's tables, the clouds' shadows and mirror image, the far land's shadows, the wakes.
   And a coarse map of how far the view goes before it meets a cloud, new every frame.
2. The sun's shadow map (not on Low).
3. A few cells of the grid that knows what lies round each place near you: how much sky it sees, what the blocks there send
   it, whether the sun gets there (`lib/surroundings.glsl`). Short rays through the Bridge's copy of the blocks find it out.
4. The world once, into a G-buffer of 16 bytes a pixel (`lib/buffers.glsl`): colour, normal, light levels, gloss, motion.
5. One full-screen pass (`program/light.fsh`): light on every surface, the sky, the clouds and the air, in one go.
6. What is see-through over it. Everything puts the air in front of itself, so no pass comes after it for that.
7. The hand-off to DLSS or FSR (`program/dlss.fsh`), then bloom and the final grade.

Rays go through the blocks in step 3 only: two dozen for each cell of 2 blocks, a few thousand cells a frame, never one for a
pixel or a lamp. Ultra's coloured light spreads from block to block: whole blocks stop it, a fence doesn't. Both read the
Bridge's copy of the blocks round you, 96 x 64 x 96 of them.

That coloured light (`program/colored_light.csh`) is a box of 96 x 64 x 96 blocks round the camera. Each block keeps its four
strongest lamps, where they stand and how much of their light finds its way there (`lib/lamp_list.glsl`), so a pool of light
is round and has the lamp's true distance in it, and what walls send back in their own colour. Half the blocks take a turn
each frame, and those round which nothing changes sleep. `lib/colored_light.glsl` is what the other passes ask:
`lamps_on()` for a surface, `lamps_in_air()` for a point in the air.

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
- `daylite/build.sh` makes the zip.
- The rig that runs the real game without a screen is Vector's: `shaderpack2/tools/rig`
  (`OPTS="..." ./sync.sh Daylite ../../../daylite/shaders`).

Clean room: no other pack's source is opened or copied. Papers, talks and maths are fine.
