#!/usr/bin/env python3
"""About how many milliseconds a frame of Daylite costs on three real cards, worked out without one.

    python3 daylite/tools/gpu_stats.py --ways --json STATS          how long each program is, per level
    python3 daylite/tools/rig_cost.py run SCENES DL-low ... --save COUNTS     how much each of them has to do
    python3 daylite/tools/frame_price.py COUNTS STATS [--packs DL-low=low,DL-medium=medium,...] [--scenes a,b] [--parts] [--csv OUT]

What the numbers rest on:
- How many vertices, pixels and threads each pass gets is counted in the game (the rig's order "counts") and is the same
  on any card; passes at the render or window size are scaled to the card's.
- What each of them costs is the length of its program in the eyes of AMD's compiler (gpu_stats.py), times one number, FIT.
  It was 1.8, which makes Vector 0.7.5's light and cloud passes come out as measured on an RTX 4080 SUPER. Painted Daylight's on
  the same card (2026-12-27, a busy base, 1440p, DLAA) took 4.3 ms for the lighting, the lamps, the clouds and the mirrors
  where 1.8 says 9 to 12, and 0.7 for the bounce light, the air and the maps instead of 1.2. So it is 0.9 now, and one of these
  may be half or twice what it says; a loop counts as eight turns whatever it takes.
- Drawing the world and the sun's shadow map at all (draw calls, triangles, Distant Horizons) is no program's length. It is
  taken from the same card with Vector 0.7.5, whose programs there cost next to nothing: 2.2 ms for the world (1.7 to 2.7)
  and 2.1 for a shadow map 128 blocks round. A pack can add to the first and can't take from it.
  Painted Daylight's 2.5 ms bears out the first. Its 5.1 for the shadow map, 96 blocks round, says nothing about the second (1.4
  here): the card waited there for the processor to hand over the mobs, and the meter counts that in.
- The two smaller cards are the big one's numbers times what they are slower by (CARDS), from their makers' figures and
  the upscalers' own published times. Nothing was measured on either: read them as "about half to twice".
Not in here: Minecraft itself, the interface, the processor's side (rig_cost.py draws counts that)."""
import argparse, csv, json, pathlib, sys

FIT = 0.9
SIMDS, HERTZ = 192, 2.5e9  # the card gpu_stats.py compiles for
COUNTED = 1280 * 720       # what the rig drew at (render and window alike)
WORLD_BASE, SHADOW_BASE = 2.1, 2.1  # ms on the 4080 SUPER: the world; a shadow map 128 blocks round
# How many of the grid's groups look round again in a frame (program/surroundings.csh: every 8th to 32nd frame, on Low every
# 16th to 64th), by SHADE_QUALITY, and how much longer their rays are than the compiler's count of eight steps a loop.
TURNS, TURN_LONGER = {"0": 0.0, "1": 1 / 30, "2": 1 / 15}, 2.5
# Of the coloured light's blocks, how many are at work: hardly any where you stand, at most half on a brisk walk through a
# village (lamp_tester.py walk).
AWAKE = 0.1
# How a vertex's cost is shared among kinds of blocks (gpu_stats.py --ways) in a meadow with trees. A guess.
MIX = {"stone": 0.45, "turf": 0.2, "grass": 0.15, "leaves": 0.2}
NEAR_VERTICES = 720_000    # vertex runs of the chunks themselves, 12 chunks round; the rest are Distant Horizons'

# window, render size, times slower in programs, in drawing, and what the upscaler takes (ms)
CARDS = {
    "RTX 4080 SUPER, 1440p, DLSS Quality": (2560 * 1440, 1707 * 960, 1.0, 1.0, 1.3),
    "RTX 3070 laptop, 1080p, DLSS Quality": (1920 * 1080, 1280 * 720, 2.8, 1.9, 1.3),
    "GTX 1650, 1080p, FSR Performance": (1920 * 1080, 960 * 540, 12.0, 5.0, 1.7),
}
GROUPS = {"begin": "maps", "deferred": "corners", "deferred1": "light", "deferred2": "light", "deferred3": "light", "composite2": "upscale prep",
          "final": "final"}
WORLD = {"terrain_solid": "gbuffers_terrain", "terrain_cutout_mipped": "gbuffers_terrain", "terrain_cutout": "gbuffers_terrain",
         "entities": "gbuffers_entities", "block_entities": "gbuffers_block", "terrain_translucent": "gbuffers_water",
         "tripwire": "gbuffers_water", "rain_snow": "gbuffers_weather", "sky": "gbuffers_skybasic", "hand": "gbuffers_hand"}
WINDOW = {"final"} | {"composite%d" % i for i in range(3, 14)}


def ms(runs, stat, share=1.0):
    """A number of vertices, pixels or threads through a program, on the 4080 SUPER."""
    return runs / stat.get("wave", 64) * share * stat["Inverse Throughput"] * FIT / (SIMDS * HERTZ) * 1000


def of_level(stats, name, level):
    return stats.get(name, {}).get(level, {})


def price(counts, stats, level, card, options, ways, night, shows=None):
    """{part: ms} of one pack in one scene on one card. shows: how much of the picture is sky, near land, far land."""
    window, render, slower, slower_drawing, upscaler = CARDS[card]
    out = {}

    def add(part, value, drawing=False):
        out[part] = out.get(part, 0.0) + value * (slower_drawing if drawing else slower)
    distance = float(options.get("shadowDistance", 0)) if options.get("SUN_SHADOWS", True) not in (False, "false") else 0
    add("world: drawing", WORLD_BASE, True)
    for name, n in counts.items():
        vertices, pixels, threads = n[1], n[5], n[6]
        short = name.split(":")[-1]
        if name.startswith("gbuffers:"):
            program = WORLD.get(short)
            stat = of_level(stats, program, level) if program else {}
            if not stat:
                continue
            to = render / COUNTED
            group = "water and glass" if program == "gbuffers_water" else "world: programs"
            if program == "gbuffers_terrain":
                near = min(vertices, NEAR_VERTICES)
                kinds = ways.get("gbuffers_terrain", {}).get(level)
                cycles = sum(MIX[k] * kinds[k]["vert"] for k in MIX) if kinds else stat["vert"]["Inverse Throughput"] / 2
                add("world: plants and vertices", ms(near, {**stat["vert"], "Inverse Throughput": cycles}))
                far = of_level(stats, "dh_terrain", level)
                if far:
                    add("world: plants and vertices", ms(vertices - near, far["vert"]))
                solid = sum(MIX[k] * kinds[k]["frag"] for k in MIX) if kinds else stat["frag"]["Inverse Throughput"] / 2
                # Small triangles light whole groups of four pixels: about half as many again.
                add(group, ms(pixels * 1.5 * to, {**stat["frag"], "Inverse Throughput": solid}))
            else:
                own = ways.get(program, {}).get(level, {}).get("water")
                frag = {**stat["frag"], "Inverse Throughput": own["frag"]} if own else stat["frag"]
                add(group, ms(vertices, stat["vert"]) + ms(pixels * 1.2 * to, frag))
        elif name.startswith("shadow"):
            stat = of_level(stats, "shadow_cutout", level) or of_level(stats, "shadow", level)
            kinds = ways.get("shadow_cutout", {}).get(level)
            if stat and vertices:
                cycles = sum(MIX[k] * kinds[k]["vert"] for k in MIX) if kinds else stat["vert"]["Inverse Throughput"] / 2
                add("shadow map: programs", ms(vertices, {**stat["vert"], "Inverse Throughput": cycles}))
        else:
            stat = of_level(stats, name, level)
            group = "bloom" if name.startswith("composite") and name != "composite2" else GROUPS.get(name, "maps" if name.startswith(("begin", "prepare")) else "other")
            # Bloom's and the final pass's work goes with the window; the maps' is the same everywhere.
            to = (window if name in WINDOW else 1.0 * COUNTED if name.startswith(("begin", "prepare")) else render) / COUNTED
            stage, runs = ("comp", threads) if "comp" in stat else ("frag", pixels)
            if runs and stage in stat:
                stat = stat[stage]
                own = ways.get(name, {}).get(level)
                if own:
                    # Which ways its pixels take here: the bloom's by the scene's clock, else about evenly.
                    if "sky at night" in own:
                        own = {**own, "sky": own["sky at night"] if night else own["sky"]}
                    kinds = [own[k] for k in own if k not in ("day", "night", "sky at night") or k == ("night" if night else "day")]
                    cycles = sum(k[stage] for k in kinds) / len(kinds)
                    if name == "deferred1" and shows:
                        cycles = sum(own[k][stage] * share for k, share in zip(("sky", "near", "far"), shows))
                    if "turn" in own:
                        turn = TURNS.get(str(options.get("SHADE_QUALITY")), 1.0) * TURN_LONGER
                        cycles = own["turn"][stage] * turn + own["rest"][stage]
                    if "awake" in own:
                        cycles = own["awake"][stage] * AWAKE + own["asleep"][stage] * (1.0 - AWAKE)
                    stat = {**stat, "Inverse Throughput": cycles}
                add(group, ms(runs * to, stat))
    if distance:
        add("shadow map: drawing", SHADOW_BASE * (distance / 128.0) ** 1.5, True)
    out["upscaler"] = upscaler
    return out


def main():
    a = argparse.ArgumentParser()
    a.add_argument("counts", type=pathlib.Path)
    a.add_argument("stats", type=pathlib.Path)
    a.add_argument("--packs", default="DL-low=low,DL-medium=medium,DL-high=high,DL-ultra=ultra")
    a.add_argument("--root", type=pathlib.Path, default=pathlib.Path(__file__).resolve().parent.parent / "shaders")
    a.add_argument("--scenes")
    a.add_argument("--csv", type=pathlib.Path)
    a = a.parse_args()
    sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
    from gpu_stats import levels_of
    every, told = json.loads(a.counts.read_text())["counts"], json.loads(a.stats.read_text())
    ways = told.pop("ways", {})
    shows = json.loads(a.counts.read_text()).get("shows", {})  # {scene: [sky, near, far]}, else a third each
    levels = levels_of(a.root)
    packs = [p.split("=") for p in a.packs.split(",")]
    rows = []
    for card in CARDS:
        for scene, by_pack in every.items():
            if a.scenes and scene not in a.scenes.split(","):
                continue
            found = {level: price(by_pack[p], told, level, card, levels.get(level, {}), ways, "night" in scene, shows.get(scene)) for p, level in packs if p in by_pack}
            if not found:
                continue
            print("\n== %s: %s (ms)" % (card, scene))
            print("%-30s" % "" + "".join("%9s" % l for l in found))
            parts = sorted({p for f in found.values() for p in f} - {"upscaler"})
            for p in [*parts, "upscaler"]:
                print("%-30s" % p + "".join("%9.2f" % f.get(p, 0) for f in found.values()))
                rows += [(card, scene, l, p, round(f.get(p, 0), 3)) for l, f in found.items()]
            print("%-30s" % "the pack, upscaler aside" + "".join("%9.2f" % (sum(f.values()) - f["upscaler"]) for f in found.values()))
    if a.csv:
        with a.csv.open("w", newline="") as f:
            csv.writer(f).writerows([("card", "scene", "level", "part", "ms"), *rows])


if __name__ == "__main__":
    main()
