# The test world

`vision`, seed 8675309, with Terralith and Tectonic's land. Daylight cycle, weather, mob spawning and random ticks are off, so
a picture can be taken again. `build.py` built these into it:

| Spot | Where (x y z) | Command |
|---|---|---|
| Homestead: cabin, field, lantern path, a white wall to read colours on | 392 102 282 | `build.py homestead 392 102 282` |
| Create workshop | 392 102 334 | `build.py workshop 392 102 334` |
| Jetty and boathouse on the south-east bay | 600 62 452 | `build.py dock 600 62 452` |
| A busy base: storage, machines, pens (not in the packed world; for `rig.py do "draws 5"`) | 470 118 210 | `build.py base 470 118 210` |
| Cave with a torch, a lantern, ores and a pool | 440 30 330 | `build.py cave 440 30 330` |

The land's own: a hill village at 440 to 490, 95, 320 to 390, a wood at 200 to 400, 100, 60 to 230, a river east of it, open
sea west of x 200, a stony meadow east of the village. The viewpoints are in `../scenes.json`.

The scenes `nether`, `nether_fortress` and `end` need those two dimensions in the world: `add_dims.py SAVE/level.dat` puts
them in (with the game closed). The first visit makes the land there, which takes a minute or two.
