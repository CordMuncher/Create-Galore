# Vector

A shader pack for Iris lit by traced coloured light, written from the ground up for Create Galore. It hands DLSS and
FSR (through the Create Galore Bridge) everything they need, so they anti-alias or upscale it without patching. The
name is for its motion vectors: not only the camera's, but how each moving thing moved (Create's machines and
contraptions, ships, mobs, the hand), which is what lets DLSS and FSR keep them sharp. The Bridge's Upscaling &
Display screen picks the upscaler and the render resolution; the pack has no settings of its own for them.

**Work in progress: "painted daylight", version 1.4.** A fork of alpha 0.8.3 with a look of its own: the light of a landscape
painted out of doors. [ART.md](ART.md) is that look in eight rules, with the colours to aim for and a list of what never to
do; everything below serves it. It lives on its own branch and is not in the modpack yet; 0.8.3 stays as it is. Grass that
gives way to propellers, vehicles and animals (the air wash) and smog need the Create Galore Bridge built from this branch.
With an older Bridge the pack runs without them. The first Create Galore pack (`shaderpack/`) stays as a research build; the
two share only the DLSS hand-off and the mods' plumbing (Colorwheel, Distant Horizons), not their lighting.

## What it does

- **A copy of the world around you, fixed to the world.** The Create Galore Bridge keeps a box of blocks around you
  (128 x 96 x 128 by default) from the game's own block data: it reads a chunk when it loads and a block when it
  changes, never what the camera sees. Each block comes with its shape as it is drawn (up to twelve boxes, to the
  16th), its colour and its light. The box moves 8 blocks at a time and each block keeps its place in it, so a ray
  between two points gives the same answer wherever you stand. Plants and flat layers (carpets, snow, barnacles,
  pressure plates) let light through; stained glass tints it, and water dims it red first by how far it goes through
  it, as it does the sun's. Cut-out faces let light through their clear
  pixels and stop it at the rest: a trapdoor's windows, a grate's slots, the gaps between iron bars, the clear middle of
  glass inside its frame, the gaps in leaves. The Bridge (1.167.0 and later) reads each face's texture once into
  16 x 16 masks, and a ray reads the pixels it crosses, blurred as wide as its cone is there; with an older Bridge,
  clear glass and bars let all light through and leaves some. A distance field lets rays skip empty space. Without
  the Bridge, the pack lights with Minecraft's own light.
- **Coloured block light, traced.** Every light (a table of vanilla's lights with their colours and strengths, the
  same table for a light placed and the same light held, or any block Minecraft says gives light, coloured from its
  texture) is traced through the copy, so light stops at walls, passes beside a fence post or over a slab exactly as
  their shapes allow, and takes the colour of the glass it passes through. A part thinner than a light is wide there
  (a fence's rail in front of a torch's flame) hides only the share of the light it covers, so its shadow is soft and
  partial, never a hard cut. Light that only grazes an edge counts what lies on both sides of it, so no fine line gets
  through where two trapdoors meet at a corner or past the frame of a grate. Per block for everything, and per pixel
  near you for sharp shadows from lamps, sampled at a fraction of the pixels and filtered over frames. Which lights a
  spot gets is kept per 8-block patch of the world, never per part of the screen, so it doesn't change as you look
  around. A block's light is traced again only where something within about 24 blocks of it changed that light
  can tell (a block placed or broken, a lamp lit or put out; not growing crops, drifting smog or a redstone wire), and
  every 256 to 512 frames anyway; a lamp whose light can't show on a pixel is skipped there. Ships and their lamps
  aren't in the copy, so what is on board also takes Minecraft's own light.
- **Bounce light.** Sunlight, skylight and block light bounce off the blocks around you and take on their colour
  (far off, every other frame).
- **Lamps make pools**: nearly even light for the few blocks round a lamp, then a soft step down, so the light has an
  edge you can stand outside of. Pale round the flame, deeper in colour towards the rim, gold on grass (a lamp's colour
  takes over most of a green's there instead of turning it olive). What a lamp lights sends its colour on: a lantern-lit
  red carpet warms the beams over it. Where daylight falls a lamp counts for less, so a room with a window is lit by
  the window. Fires, torches and lanterns breathe: a few hundredths brighter and dimmer over seconds, never a flicker.
- **Nights are blue and readable**: the moon draws the land, the night sky fills its shadows, and both show a surface
  more by its lightness than by its colour, as eyes see by moonlight, while a lamp beside it still shows the colours.
  A cloud before the moon takes half its light at most. Where a lamp's gold meets that blue the ground goes from one to
  the other by way of a dim dusky rose (the sum of both would be grey), and the more lamplight there is round a place the
  less blue it is, so a yard full of torches is one warm place with a soft rim, not a blue one with gold spots.
- **The lights of home**: a lamp too far off to fill a pixel is drawn a pixel and a half wide, all in its flame's
  colour, so it neither flickers nor goes out; a lamplit room seen from afar at night shines brighter through its
  windows; Distant Horizons' wooden and metal walls with lamplight on them get their windows drawn in (it keeps
  neither windows nor rooms), and its lamps shine by how bright they are.
- **Ambient occlusion** on screen for nooks and corners, from nearby walls only, over everything but mobs and the hand.
- **Hot texels glow**: a torch's flame, not its stick; lava, glowstone and froglights all over.
- **Lava lights its surroundings** wide and soft, one light for each 2 x 2 patch of it that shows, from the hot air
  just over it, so a pool sunk in a floor lights the floor round it; its glow bounces too.
- **The sun and the moon** cast steady shadows from a shadow map (no noise, so nothing flickers), coloured through
  glass and through water with its caustics, with a clean, slightly soft edge. Leaves let light through the outside of
  their clump, and grass doesn't shade itself. Past the map, out to about 1000 blocks and in Distant Horizons'
  terrain too, mountains shade mountains and forests their floors: far sun shadows from the ground's height, one per
  4 x 4 blocks, worked out a slice per frame and kept, softer further off; a far ridge also shades the valley you
  stand in at sunset. The map's last quarter fades into them (and into what Minecraft's sky light says), so its edge
  never shows as a line. The heights come from Distant Horizons through the Bridge 1.175.0 (pack 0.6.65) or later,
  which reads only what changed; without them the map fades into the sky light alone.
- **The sky**: painted hour by hour. Seven hours of the day (noon, afternoon, gold, sunset, dusk, the blue hour,
  night) each have the sky's colours from the horizon up, on the sun's side and across from it, written down as they
  should look on the finished screen (`tools/sky_paint.py`, which works out the light that gets them there): a deep
  blue noon over a pale warm horizon, a long gold, dusk in bands of gold, rose, lilac and blue, a blue hour, a night
  that is blue and never black. The morning has colours of its own: gold by the sun, a clear cool blue away from it,
  and a narrow band of rose between the two. The light the sky gives the land still comes from a physically based atmosphere. Under the
  horizon, past the edge of the land that is drawn, the sky goes on in the horizon's own colour, so no dark band shows
  there. Stars by the thousand in their own colours, steady (no twinkle) and at least a pixel and a half wide so the
  upscaler keeps them: the brightest come out first at dusk, and a bright moon hides the faint ones and the Milky Way,
  which has dark dust lanes along it. The sun, round, with a tight glow. The moon about twice Minecraft's size
  (option Moon Size), its surface from NASA's maps of the Moon: its seas and craters, lit from the side its phase
  says so the craters stand out along the line between light and dark, a cool silver (about a tenth bluer than red,
  as the sun is a warm white), with the Earth's faint light on its dark part and a halo of the moonlight the air
  scatters, half as bright about ten degrees out. The sun and the moon set behind the ground, also where it isn't
  drawn yet. The far haze takes the sky's colour. Sunlight on the land turns warmer at
  dawn and dusk. Rain closes the sky into a cool silver grey, lighter low down than overhead, thickens the far
  haze, and hides the sun, the moon and the stars.
- **Clouds**: tall heaps of cumulus drawn as real volumes, their flat bases gathering round Y 230 (option Cloud
  Height), always above the pollution's smog, so they never hide what goes on below them: cream heads, soft
  lilac-blue undersides, a shining edge towards the sun, and few enough of them to have shapes you remember. A slow
  weather map says where the sky is clear blue, scattered, broken or nearly closed, and how high the clouds there
  grow; as the cover rises the clouds swell and new ones grow from small puffs between them, and a sky that closes
  fills in with a sheet: long rolls from below, dark where they hang low, with the day coming through where it is
  thin, and from above a sea of heads and valleys with the tallest heaps standing out of it. Rain closes the whole
  sky. **With the Winds & Weather mod the
  weather is the mod's** (option Follow Winds & Weather, on by default; the Bridge 1.194.0, pack 0.6.89, or later).
  (The Bridge 1.207.0 or later also holds the clouds' shapes steady in an old world, where the mod's own weather map
  drifts faster the longer the world has been played, until every cloud changes shape several times a second.)
  The mod makes the world's weather in patches a few kilometres across that sweep over the land at 5 to 12 blocks a
  second, and draws its own clouds for them in place of Minecraft's, which this pack switches off. So the Bridge
  hands the pack a map of the mod's cloud field far round you (a point every 160 blocks, 10 kilometres across) and
  the pack's clouds take how much of the sky they fill from it: none where the mod has none, a few small clouds in
  its fair weather, a quarter of the sky in its middle (half a world is fairer than that), broken cloud beyond, and
  over its wet cores, a twentieth of a world, a closed deck, lower and deeper the heavier the weather, with the sun
  breaking through where it is only just closed; a storm is a dark deck that fills the cloud layer. The clouds'
  shapes stay the pack's own (the mod's flat kinds, overcast, drizzle, fog and mist, stay low). You see weather coming: a closed deck far off keeps its darkness through the haze, a dark band under the
  fair clouds that grows as it nears, and from under one the fair weather beyond is a bright strip along the
  horizon. Under a closed sky the sky's light goes grey, the haze thickens a little, the clouds' shadows let next
  to no sun through and the cloud bases get little light back from the ground; rain is the game's own, as before,
  and still closes the whole sky. Without the mod, with an older Bridge or with the option off, the weather is the
  pack's own slow map. The clouds
  are modelled, not grown out of noise: about ninety of them, each a tower of bubbles with lower shoulders, that carry
  smaller bubbles, built once and stored as how far every point of a sky 4096 blocks across is from the nearest cloud
  (`tools/cloud_field.py`). So a look through the sky crosses clear air in long strides, lands on a cloud's surface
  exactly (it goes back for a closer look where a stride came down too deep), and finds the same cloud there in every
  frame. The heaps of a few blocks up to thirty on the big ones are
  added while drawing, the smaller the nearer they are, each with a lit side and a shade of its own, so a cloud you fly
  past has a firm, broken surface. Every cloud goes straight down to a flat base. What colour a cloud has in the sun and in the shade is the hour's (`tools/sky_paint.py` again), its shape
  says which of the two shows: cream where the sun strikes it, warmer where it turns away, lilac deep inside, lighter
  where it is open to the sky. They fade into the sky's colour far off and reach 6000 blocks. Seen from above, they
  stay in front of the land's haze, the water and glass. Far above them a few long brush strokes of high cloud
  (`tools/cloud_streaks.py`). **Fly through a cloud and you leave a lane in it**: it opens 20 blocks round you, so a
  crew can see their own deck, and closes behind you over most of a minute; standing still it closes round you too.
  Only your own way opens one (the Bridge doesn't list what flies). The
  game's clock moves the clouds (they don't jump, they are where they were when you reload, and with the daylight cycle
  stopped they stop too) at about a block a second (option Cloud Speed), the wind's direction wandering over days.
  Every pixel is worked out every frame from scratch, at the full render size, with no noise in it and nothing kept
  from the frame before, so nothing crawls, trails or has to settle; DLSS gets their own motion. Option Cloud Quality
  says how finely a look steps through them. Their shadows cross the land and the sea with soft edges some 50
  blocks wide (option Cloud Shadows), and hold still while you climb or drop. Option Realistic Clouds off gives Minecraft's clouds, lit orange and pink at
  dusk and dawn.
- **One wind** (`lib/gust.glsl`) moves everything out of doors: gusts come over the land as long bent fronts some 75
  blocks apart, one every eight or nine seconds, each with strong and weak stretches of its own, along the way the
  clouds and the waves go; rain and storms blow harder and leave no lulls. The pattern repeats every 2048 blocks and
  every hour exactly.
  - **Plants** (`lib/plants.glsl`): grass, flowers and crops bend from the root, both halves of a tall one as one, and
    show the pale side of their blades, so a gust runs over a meadow as a light; leaves lean and roll by the limb and stir
    by the bough, never by the twig: their faces cross each other at flat angles, and a wave only a few blocks long made
    them slide through one another; vines lift off their wall, water plants wave, hanging lanterns swing. Under a roof and in caves it is
    still. Plants of the pack's mods are in the list too (`block.properties`). All of it has true motion vectors, and the
    shadows sway along up to 44 blocks from you. What your machines blow about and who walks through the grass comes from
    the Bridge (`lib/wash.glsl`).
  - **Trees** are lit as round masses: the block copy says how deep in its crown a leaf sits and which way is out
    (`program/crown.csh`, `lib/crown.glsl`), so a crown has a lit side, a cool heart with quiet texture and a rim that
    glows against the sun, and its outline is frayed with leaves (each leaf face reaches a little past its block and
    tilts its own way; no corner is added).
  - **Greens** are drawn toward one family, so a cold hill or a late spring isn't teal and a warm plain in midsummer
    isn't mustard; autumn and savannas keep their gold. A field has slow patches of warmer and cooler grass, and trees
    differ (`lib/foliage.glsl`), Distant Horizons' land included.
- **Water** (its own options screen):
  - **Waves**: a wind sea in nine sizes, from a long swell with crests some 50 blocks apart down to ripples a fifth
    of a block apart, each half the size of the one before. Every size is the same baked pattern of real wind waves
    (running down the wind and about 45 degrees either side of it), laid down at its own scale and swung at its own
    rate, so crests travel, catch each other up and dissolve instead of sliding by as a fixed picture. Their slopes
    are those of a real sea in a fresh breeze (about 7 degrees on open water), so the surface has relief you can
    see, the sky in it is broken by the waves and the sun lays a path of glitter on it. The wind is the clouds'
    wind. The longest waves only build where there is open water up-wind (a pond stays rippled but calm, a sea
    rolls), and stretches hundreds of blocks across run calmer or choppier. The pattern repeats every 1024 blocks
    and every hour exactly, so it never jumps. Waves too fine for a pixel to show become roughness that spreads the
    sun's glint and the reflection instead of flickering. Close by the water stays calm and clear, so you look into
    it; from some 18 blocks out its crests grow sharp and stand up, their tops thin and full of light and their
    troughs deep. Rain roughens the small waves and drops rings on open water (option Rain Rings); walking into water
    sends a ring out from you, and a propeller over it presses it flat, sends rings out from under itself and, blowing
    hard, tears spray off it.
  - **Far water** keeps its relief: the long swell still shows where the small waves are finer than a pixel, the same
    gusts that bend the grass run out over it as dark ruffled patches, with smooth pale lanes along the wind between
    them, and in a strong wind the steepest crests break into white caps. In dry weather the haze lies thinner right over the sea, so the horizon is water and not mist.
  - **The road of light** under a low sun or the moon, out to the horizon: broad strokes, each the lit face of a wave,
    lying in a faint band, gold and then copper as the sun goes down and silver under the moon. No stroke is ever finer
    than the waves a pixel can hold, so it moves with the sea and never sparkles. A high sun leaves only a soft gleam.
  - **The shore**: on water with some room to it, a line of foam comes in every six seconds, a little sooner here and
    later there, thins out, and runs up the sand as a thin sheet that draws back and leaves a dark wet line. A post or a
    lone rock has only a soft edge, a pond hardly any, and a farm's channel none. Water that doesn't stand a full block
    high, spilled over a floor or running down a slope, makes no shore at all. How far each column of blocks is from
    the shore, from a fall and from open water is a map of the 128 x 128 columns round you, a sixteenth of it worked out
    each frame from the block copy.
  - **Wakes**: you, other players, mobs, boats and Sable's ships push the water aside as they go, so ripples spread
    from them and trail a V behind whatever moves, narrower the faster it goes; a still one leaves the water flat.
    A ship's wake goes by its weight (the water its hull pushes aside) and its band by its draft, so a laden hull
    throws rows of tall crests and a skiff a small ripple, and a pointed bow or stern cuts the water to a tip. Two
    fields, both fixed to the world so a wake stays where it was made: a fine one for the 64 blocks round you, for
    swimmers' and mobs' ripples, and a wide one over 256 blocks (half a block fine) for the ships' waves and the
    foam. Nothing is worked out once nothing has moved in the water for 45 seconds. The Bridge 1.176.0 (pack 0.6.66)
    or later lists what moves through the water and how big and heavy a ship is, and 1.207.0 or later lists ships
    up to 120 blocks off; with an older one than 1.175.0 there are no wakes.
  - **Foam**: a hull under way throws white water off its bow and along its sides and leaves a track of it that
    thins into threads and holes and is gone after about twenty seconds; the heavier the ship, the thicker. The steepest
    waves of a wake foam too, and so does the water where something drops into it.
  - **Boats are dry inside**: no film of water over a rowing boat's floor, and in a ship's hull, which the Bridge's list of
    ships tells from the sea round it, no light lines, no blue light and no wet line on the walls. A
    cabin's polished walls no longer mirror the sea bed through the floor.
  - **Reflections** (option Water Reflections): Low the sky and its clouds; Medium what is on screen, then the sky;
    High the world itself traced through the block copy with its blocks' textures (the Bridge hands over the block
    atlas and each block's face maps), lit as the world is lit, so the reflection is the same from wherever you look
    and holds what is off screen; what the copy doesn't hold as solid blocks (mobs, Create's machines, Sable's ships,
    plants, lamps) comes from the screen where it is nearer. One look per pixel at every quality; Ultra
    reaches further. The sky and clouds water mirrors come from a map of the cloud layer as it looks from sea level
    (256 directions round, 96 up, finer towards the horizon), worked out a part each frame; each mirrored look
    reads it towards where it meets the clouds, so every stretch of water mirrors the clouds over it, they hold
    still on it as you climb or drop, and nothing in it flickers; rough and far water read a soft copy. Seen from
    under the surface, a reflection reaches only as far as the water lets light through (48 blocks in all). The textures need the Bridge 1.174.0 (pack 0.6.64) or later; with an older one a
    reflected block shows its average colour. Water you look steeply down into mirrors only some three hundredths of
    what is over it: there it is the sky alone, without a trace.
  - **Colour**: light is absorbed red first, so water deepens from clear turquoise over sand to blue, tinted by the
    biome's water colour; a floor fades into the water's own colour within about 15 blocks of water, and deep water
    is a clear blue body in the sun rather than black, and a dark violet blue under an evening's gold. With a low sun in front of you, the faces of the waves turned
    your way glow with the light coming through them. What lies under the water is bent by the waves (option
    Refraction), never pulling nearer things in. Seen from under the surface, the sky shows only through Snell's
    window and the rest is a mirror.
  - **Caustics**: the waves focus sunlight into a moving net of bright lines on what lies under them (option
    Caustics): for each spot the light is followed back up to where it came through the surface, and how much the
    waves gather or spread it there comes from the surface's own curvature (baked beside the waves), so the lines
    are as smooth as the waves and hold still from frame to frame. A fine net in the shallows, wider and softer
    with depth as the small ripples blur out; the brightest lines roll off softly and the net loses its contrast
    with depth. Once per 2 x 2 pixels. The sun reaches under water along the water in the block copy, so a dock's
    shade stays on the floor under it.
  - **Falling water** leaves its edge as clear glass, tears into strands as it speeds up, each drawn out longer the
    faster it falls, and is white where it lands, with a churned pool at its foot and rings running out from it. It is as
    thick as the fall is (what stands far behind a thin fall doesn't make it a deep one, and a sea behind it shows as
    sea); a side behind a pane (the sea through a window, a tank) stays clear. A stream's ripples are drawn out along the
    way it runs, and whiten where it is steep.
  - **Under water**: a clear blue-green, brighter up towards the surface and darker with every block down, light shafts from the sun shaded by what stands over it (option Light
    Shafts), and the surface seen from below.
  - Distant Horizons' water uses the same waves, colour, floor and sky with clouds, so a sea looks the same across
    the edge of the loaded chunks, and takes over from Minecraft's pixel by pixel over the last 16 blocks before it
    (both judge a pixel by the same spot on the water, so none is left out by both).
- **Light in the air**: a soft halo in the air round each of the sixteen lamps that count most from where you stand
  (night, indoors, underground, more in rain; option Light Fog), worked out exactly for each look, so it has no grain
  and stands as still as the lamp; the same lamps' paths of light on water; water and lava around you.
- **Air you can see** (the Overworld's, `lib/air.glsl`), so a view goes in planes: near things crisp, the next hills
  bluer in their shade, the farthest a pale shape in the sky's colour. Looking down from a height, the land right below
  you keeps its darks.
  - **Beams** where sunlight is broken: between trunks, under leaves, past an eave, through a window (stained glass
    colours them). In the open there are none, and at noon outdoors hardly any.
  - **Mist** in banks with a top and an edge: in valleys and over water, from late at night until the middle of the
    morning, a little at dusk, and after rain while the land is still wet. No two mornings have the same. A low sun
    paints it gold on its own side and cream away from it; where only the sky gets in it is blue.
  - **Rain** closes the distance in with silver veils that drift by.
  - **Smog**: Create: Smog's own, a dull yellow-grey haze under the clouds, as thick as the Bridge says it is.
  - None of it has any grain: the light in the air is kept in cells fixed to the world, and each look sums up its air
    exactly.
- **Bloom**, with a bloom fog that softens far lights at dusk and night, in rain and underground; big bright patches
  (lava, fire, glowstone, the sun) bloom more, twice as much in the Nether.
- **A fixed exposure**: day, night and caves look as dark as they are; the tone curve eases highlights to white and
  deepens the mid-tones a little.
- **Night vision, blindness and a Warden's darkness** (`lib/eyes.glsl`) do what they do in Minecraft: the first lifts
  every shade so far that a cave's walls show, the others leave you a few steps or a small room to see.
- **Create's machines and contraptions** (Colorwheel) and **Distant Horizons** are lit like the rest of the world.
- **Far hills are slopes, not stairs** (`lib/far_slope.glsl`): from six chunks out the light sees the lean of the land,
  worked out from the Bridge's far heights, so a hillside in the distance is a broad plane of light and shade instead of a
  net of bright and dark steps. Cliffs, woods and buildings keep their own faces.
- **The Nether**: three colours that never mix. The rock near by is a dark plum brown in cool ash light, with a warm edge
  from below, where the embers' glow is stronger. The air is dark smoke, as thick as the biome's fog says (basalt deltas'
  ash and the soul sand valley's the thickest, the warped forest the clearest) and thicker under the ceiling, with a
  burnt orange glow far behind it and embers low over the lava; biomes that aren't red keep their own hue in it. And the
  lava is orange to gold at any distance, since what glows shines through the smoke: from a few steps away a crust of
  dark plates, with cracks that open and close as the heat wanders under them.
- **The End**: pale lilac light on dark violet. A violet sky with a slow drifting nebula of purple and pink clouds with
  green wisps, stars that twinkle, and a small pink-white sun whose light draws the islands' tops and casts their
  shadows; dark violet air between, and a pale lilac mist low round the islands and far out, before which the far
  islands stand as shapes.
- **Surfaces out of the game's own textures** (`lib/surface.glsl`, options under Surfaces): no resource pack needed, and
  it works for every mod in the pack. A texture's light and dark is read as its height, so grout, the seams of planks
  and the lumps of cobblestone catch low light and lamps, close by and fading out by 40 blocks. What is lighter than
  the rest of its texture is worn smooth, what is darker is rough. What a block is made of comes from thirteen groups
  (`block.properties`, written by `tools/block_groups.py` from the names of all blocks in the pack); in Create's
  machines, which mix wood and metal in one texture, each texel's colour says which it is, so a brass casing's frame
  shines and its planks don't. Further off a texture quietens to its broad colour, and in the shade its light and
  dark come closer together.
- **Shiny surfaces mirror** (option Shiny Surfaces, `program/surface_reflect.csh`): brass, copper, iron and zinc take
  the colour of the sky and the light round them in their own tone, polished floors, glazed tiles, ice and puddles show
  the blocks round them, traced through the voxel copy as the water's reflection is, and stained glass shows the sky at
  a slant. One look a pixel, no noise, nothing filtered.
- **Rain wets the ground** (option Wet Ground): in half a minute it darkens and shines, puddles gather in hollows, at
  the foot of walls and in the texture's deep spots, with rings where drops fall, and lanterns draw long streaks over
  it. Under a roof it stays dry. It dries in two minutes.
- **Snow** sparkles in the sun and takes light softly, **packed and blue ice** have depth.
- **Highlights** from every nearby lamp on polished blocks, metal and machines; rough blocks keep a faint sheen.
- **DLSS and FSR** get the surface behind particles, so slow smoke doesn't turn into a shifted window onto the scene.
- **The bad frame mark**: every pass that hands the frame on replaces an infinite or invalid value with nothing (one
  would spread over the whole screen through the bloom) and a small square at the middle of the left edge shows where
  it was caught (option Bad Frame Mark).
- **Held lights** light the world in their own colour, from the hand that holds them; your hand and what
  you hold in it get soft light only: the sky's, the lamps' and the bounce light round your eyes and a soft share of
  the sun where you stand in it, all worked out per block and eased, with no cast shadows and no traced light, so
  nothing on them flickers. DLSS and FSR are given the hand's depth as the game stores it (a hand's breadth), so they
  keep it still. Glowing particles
  (flames, sparks, portal particles) glow, and the End portal shows its starfield and gives light. All particles are
  drawn after the lighting (`particles.ordering = AFTER`), behind your hand. Iris on NeoForge ignores that setting,
  and the Bridge (1.166.0 and later) carries it out. With an older Bridge, flames show over your hand.
- **The block outline and leads** are drawn into the scene before the lighting, so they show as in vanilla.

## Later milestones

Material maps from resource packs; soft sun shadows traced through the copy; moving Create contraptions and ships in the copy, and mobs and the player shading lamp light (now they only
cast sun shadows).

## Own denoisers and Ray Reconstruction

The pack doesn't use Ray Reconstruction yet. Where it smooths its own noisy light over frames or pixels, the code says
`OWN DENOISER` (`grep -rn "OWN DENOISER" shaderpack2/shaders`), so a Ray Reconstruction mode knows what to take
off:

- `program/pixel_light_filter.csh`: the lamp light traced per pixel, brought back up to every pixel over frames and
  from nearby samples. Off under Ray Reconstruction, which wants the raw samples; it also wants every pixel traced
  each frame (RR doesn't take one pixel in a square at a time).
- `program/gi.csh`: the bounce light, gathered per block over frames. A light store in the world rather than a
  filter on the screen, so it can likely stay.

The clouds have none: each pixel's look is exact (`program/clouds.csh`).

## Building

    python3 shaderpack2/programs.py          # writes the program files Iris looks for (after adding or removing one)
    python3 shaderpack2/tools/compile_check.py  # compiles every program and option variant with glslangValidator
    shaderpack2/build.sh                     # zips the pack into shaderpack2/dist/
    python3 shaderpack2/tools/cloud_field.py # models the clouds again (shaders/textures/cloud_field.dat)
    python3 shaderpack2/tools/cloud_streaks.py # paints the high thin ones (shaders/textures/cloud_streaks.dat)
    python3 shaderpack2/tools/sky_paint.py   # the sky's and the clouds' colours by the hour (shaders/lib/sky_paint.glsl); again after a change to lib/post.glsl
    python3 shaderpack2/tools/cloud_noise.py # remakes the clouds' noise (shaders/textures/cloud_noise.dat)
    python3 shaderpack2/tools/wave_noise.py  # remakes the waves and their curvature (shaders/textures/water_waves.dat, water_curve.dat)
    python3 -I shaderpack2/tools/block_groups.py  # sorts the mods' blocks by what they are made of (block.properties)
    python3 shaderpack2/tools/moon_map.py    # remakes the moon's surface (shaders/textures/moon.png) from NASA's maps
    python3 shaderpack2/tools/light_tester/light_tester.py SCENE.py OUT.png  # the block light without Minecraft

`tools/light_tester/` runs the pack's own block light programs (the voxel copy, the distance field, the light per
block and the light per pixel) on a scene of blocks written in Python, in a stand-in for Iris, and draws it at any
resolution in under a minute on the CPU: for problems too fine or too slow to chase in the game. See the script's
notes for its options; `scene_leaks.py` and `scene_regress.py` are examples.

`tools/view_tester/view_tester.py` draws the sky, the clouds and the open sea the same way (the pack's own sky,
cloud and water code in a stand-in for Iris) in a second or two a view, at any time of day, height and weather:
`python3 shaderpack2/tools/view_tester/view_tester.py OUT.png name:time,yaw,pitch[,height[,rain[,fov[,day]]]]`;
`ROOT=` an older copy of `shaders/` draws the same views with it, for a before and after; `WEATHER=` gives it the
Winds & Weather mod's weather as the Bridge hands it over (`"0.7,0.5,0.6"` the same everywhere, `"a,d,h;a,d,h@X"` a
front X blocks east; see the script's notes).

`tools/wind_tester.py` films the wind in seconds, without the game: a meadow, a few trees and a lantern moved by the pack's
own `lib/plants.glsl`, to tune how things move (`wind_tester.py OUT.mp4 seconds=8 start=20 rain=1`, or `OUT.png frames=9
step=0.7` for stills).

`tools/rig/` runs the real game without a screen or a graphics card (a slim client under Xvfb, drawn on the CPU at
about a frame a second, so slow but exact): `setup.sh` once, `launch.sh WORLD`, `sync.sh` to copy the pack in
(`FREEZE=` holds the water's clock for stills), `view.sh OUT.png X Y Z YAW PITCH` for a picture from a spot,
`motion.sh` for pictures while the camera turns or flies, `clip.sh OUT.mp4 SECONDS` for a film at real speed of what the
pack moves (from a copy made with `STEP=24`, whose clock counts frames), `cmd.sh` and `key.sh` for commands and keys. `setup.sh`
copies the modpack's own settings for every mod (`pack/config`), so the mods behave as they do in the pack: on its
own defaults Winds & Weather draws local rain the pack has switched off. Weather for a picture: `aeroweather set
TYPE INTENSITY TICKS RADIUS` holds the mod's weather round the player (`aeroweather query` reads it back), and
`weather clear` stops the mod's rain regions from starting the game's rain for as long as it runs. The Bridge's
cost meter (F10) works in it, so a change's cost per pass can be compared before and after. The bad frame mark
(`lib/bad_frame.glsl`, a small square at the middle of the left edge) counts frames, so at the rig's pace it stays
up for about two and a half minutes: look for it in every picture, a red one means a pass wrote an infinite or
not-a-number value into the lit scene.

`tools/gpu_stats.py` says what a graphics card's compiler makes of each compute program (registers, spills,
instructions), without a card.

## How it is laid out

- `shaders/program/` holds every program; the files Iris looks for by name (`gbuffers_terrain.fsh`, `composite1.fsh`,
  ...) in `shaders/`, `shaders/world-1/` and `shaders/world1/` only set their defines and include one, and are
  written by `programs.py`.
- `shaders/lib/` holds what the programs share.
- The passes, in order: the air's tables (`setup`, `begin`), the frame's light (`begin2`), the voxel copy from the
  Bridge's block grid (`begin3`), the wakes (`begin4`), the far sun shadows (`begin5`), the trees' crowns (`begin6`),
  the shore (`begin7`); the sun's shadow map (`shadow_*`); the distance field, the light per block (and beside it the
  lamps with a halo, `shadowcomp2_a`) and the
  bounce light (`shadowcomp1` to `3`); the world into the G-buffer; the light per pixel and its filter (`deferred`,
  `deferred1`); the caustics (`deferred2`); the clouds (`deferred3`, the Overworld only); what shiny surfaces mirror (`deferred4_a`); the lighting (`deferred4`); the Overworld's air (where mist can lie, how much sun gets to each place in it, the sum
  along each look: `deferred5` to `7`); water, glass and particles lit as they are drawn; the water's
  reflection and the sun's shafts in it (`composite_a`, `composite_b`); the light in the air (`composite1`); the DLSS
  point (`composite2`); the bloom (`composite3` to `13`); the final pass.
- **Nothing is worked out twice.** What hangs on the blocks alone is kept and only done again where a block changed:
  the copy of the world (a block that is what it was keeps its word), the distance field, the light per block, and which
  lamps each block can't see at all or sees whole, so the light per pixel only traces the edges of shadows. The bounce
  light takes a turn a frame while something settles and one in four after that. The sun's shadow map reaches 96
  blocks; past it the ground's heights shade the land. Mobs are in it to 34 blocks (options Animal Shadows and Animal
  Shadow Distance): at a base full of them the processor sets the frame rate, and it draws every one of them twice.
- **Nothing is drawn to be thrown away.** Distant Horizons draws its land under Minecraft's own chunks too, about half of
  a frame's triangles; the card drops those whole (`dh.vsh`), and a whole block's sides turned from the sun don't go
  into the shadow map. A plant asks once a frame for its gust, and for machines and feet only where there are any.
- The pack keeps all its data in images, no storage buffers: Iris takes those only at bindings 0 to 8, and Flywheel
  (Create's machines through Colorwheel) binds its own at 0 to 9 every frame. Iris allows 16 custom images; the pack
  uses all 16 (two of them the Bridge's block grid and palette), several of them holding more than one table side by side
  (see `shaders.properties`).
- `tools/compile_check.py` also checks what Iris refuses when it loads the pack: storage buffers, more than 16 images,
  compute dispatch sizes that aren't plain numbers, and images or samplers no `image.` line makes.

The pack is our own code; it contains no third-party code.

## Credits

The moon's surface (`shaders/textures/moon.png`) is made from NASA's CGI Moon Kit (the Lunar Reconnaissance Orbiter's
colour mosaic and elevation map, https://svs.gsfc.nasa.gov/4720/), in the public domain. Credit: NASA's Scientific
Visualization Studio.
