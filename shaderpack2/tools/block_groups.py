#!/usr/bin/env python3
"""Writes the material groups of shaders/block.properties: which of the modpack's blocks are metal, machines, wood, cloth
and so on (lib/surface.glsl says how each takes light). The pack has over eleven thousand blocks from about ninety
mods and most of them are in no tag that says what they are made of, but their names do. Block tags do the rest (they
stand in the file itself, over the generated part).

The names come from the block states in the mods' own jars, read over the net from the addresses in pack/mods (only each
jar's list of files, not the jar). Run it after adding or removing a mod with blocks:

    python3 -I shaderpack2/tools/block_groups.py            # rewrites the generated part of block.properties
    python3 -I shaderpack2/tools/block_groups.py --names F  # keeps the list of names in F, or takes it from there

A block already named in the hand-written part keeps that number, and a name no rule knows stays plain (stone)."""
import collections, concurrent.futures, io, json, pathlib, re, sys, textwrap, time, urllib.request, zipfile

HERE = pathlib.Path(__file__).resolve().parent
PROPS = HERE.parent / "shaders" / "block.properties"
MODS = HERE.parent.parent / "pack" / "mods"
START = "# --- Written by tools/block_groups.py from here on"

METALS = ("brass|copper|zinc|iron|steel|bronze|gold|golden|silver|aluminum|lead|nickel|netherite|platinum|titanium|"
          "tungsten|metal|locometal|sheetmetal|constantan|electrum|chromium|thallasium|terminite|aeternium")
# Mods whose blocks are machines unless their names say otherwise: wood and metal in one texture.
MACHINE_MODS = {"create", "tfmg", "simulated", "aeronautics", "aeroworks", "createaddition", "create_connected",
                "create_submarine", "create_high_seas", "createpropulsion", "create_flight_control", "railways",
                "createbigcannons", "createcasing", "create_enchantment_industry", "create_dragons_plus",
                "create_integrated_farming", "createoreexcavation", "create_hypertube", "createrailwaysnavigator",
                "create_power_loader", "create_wizardry", "createnuclear", "northstar", "alloyed", "createdeco",
                "dndecor", "smog", "adchimneys", "adpother", "aeronautics_utility_objects", "aeronauticswinds",
                "aeroencasedpipe", "trainutilities", "create_jetpack", "ratatouille", "createcafe", "createframed",
                "copycats"}
STONES = ("granite|diorite|andesite|calcite|dripstone|deepslate|tuff|asurine|crimsite|limestone|ochrum|scoria|scorchia|"
          "veridium|basalt|blackstone|dolomite|gabbro|netherrack|packed_mud|amethyst|stone|quartz|marble|slate")

# The first rule that finds its words in a block's name (without the mod's) decides; None leaves it plain.
RULES = [
    (None, r"(^|_)(ore|ores|raw|sapling|leaves|flower|crop|potted|mushroom|torch|candle|fire|lava|water|bulb|lamp|"
           r"lantern|chandelier|froglight|sculk|coral|kelp|grass|fern|moss|vine|roots?|molten|honey|tea|syrup)(_|$)"),
    (17, r"(decal|display_board|blackboard|notice_board|hazard_stripes|checker_block|mosaic)"),
    (16, r"(window|glass|(^|_)pane$)"),
    (11, r"(wool|carpet|_sail(_|$)|sail_frame|_seat$|cushion|curtain|cloth|envelope$|awning|flag|bunting|velvet|"
         r"canvas|_rug|tatami|couch|fancy_bed|hammock|sack$|doormat)"),
    (5, r"(cannon|autocannon)_"),
    (None, r"(pressure_plate|_jar$|fondue)"),
    (9, r"(terracotta|crockery|_concrete|_(cup|bowl|plate|pot)$|chimney_pot)"),
    (8, r"((oak|spruce|birch|jungle|acacia|cherry|mangrove|bamboo|crimson|warped|skyroot|wood|wooden|plank|planks|"
        r"timber|pewen|thornwood)(_\w+)*_(roof|shutter|blinds|parapet|chair|bench|table|shelf|counter|drawer|desk|"
        r"cupboard|nightstand|trim|cabinet|door|trapdoor|planks|stairs|slab|fence|gate|ladder|barrel|chest|mosaic|"
        r"beam|lattice)|fine_wood|bookshelf|cutting_board|lectern|barrel$|(^|_)crate$)"),
    (7, r"(casing|encased|cogwheel|gearbox|funnel|tunnel|toolbox|postbox|depot|gauge|bogey|(^|_)track)"),
    (5, r"(^|_)(" + METALS + r")(_|$)"),
    (6, r"(polished_|smooth_(stone|quartz|basalt|sandstone)|_tiles?(_|$)|marble|obsidian|soap_block|flint_block)"),
    (None, r"(^|_)(" + STONES + r")(_|$)"),
    (None, r"(brick|cobble|millstone|crushing_wheel|copycat|creative|zinc_ore|experience|_block$)"),
]


# Vanilla's blocks and the tags of each group, in the file's order (of two tags a block is in, the one that comes first
# in the file decides; a block named by itself wins over any tag).
KNOWN_ORDER = [
    (17, ("drawn pictures and signs: no relief.", "minecraft:target minecraft:loom minecraft:cartography_table "
          "minecraft:command_block minecraft:structure_block minecraft:jigsaw")),
    (10, ("glazed tiles: shiny, no relief.", "%c:glazed_terracottas")),
    (12, ("ice.", "minecraft:ice minecraft:packed_ice minecraft:blue_ice minecraft:frosted_ice")),
    (13, ("snow.", "%minecraft:snow")),
    (14, ("sand and powder.", "%minecraft:sand %c:sands %minecraft:concrete_powder")),
    (11, ("cloth: wool, sails, seats, curtains, envelopes.", "%minecraft:wool %minecraft:wool_carpets %minecraft:beds "
          "minecraft:moss_carpet")),
    (6, ("polished stone, tiles and the like: floors with a shine.", "minecraft:polished_andesite "
         "minecraft:polished_andesite_slab minecraft:polished_andesite_stairs minecraft:polished_diorite "
         "minecraft:polished_diorite_slab minecraft:polished_diorite_stairs minecraft:polished_granite "
         "minecraft:polished_granite_slab minecraft:polished_granite_stairs minecraft:polished_deepslate "
         "minecraft:polished_deepslate_slab minecraft:polished_deepslate_stairs minecraft:polished_blackstone "
         "minecraft:polished_blackstone_slab minecraft:polished_blackstone_stairs minecraft:polished_tuff "
         "minecraft:polished_tuff_slab minecraft:polished_tuff_stairs minecraft:polished_basalt "
         "minecraft:smooth_basalt minecraft:quartz_block minecraft:quartz_slab minecraft:quartz_stairs "
         "minecraft:chiseled_quartz_block minecraft:smooth_quartz minecraft:smooth_quartz_slab "
         "minecraft:smooth_quartz_stairs minecraft:quartz_pillar minecraft:quartz_bricks minecraft:smooth_stone "
         "minecraft:smooth_stone_slab minecraft:deepslate_tiles minecraft:deepslate_tile_slab "
         "minecraft:deepslate_tile_stairs minecraft:obsidian minecraft:dark_prismarine minecraft:purpur_block "
         "minecraft:purpur_pillar minecraft:diamond_block minecraft:emerald_block minecraft:lapis_block "
         "minecraft:amethyst_block")),
    (5, ("metal all over: iron, gold, copper until it weathers, brass, zinc, steel, painted sheets.",
         "minecraft:iron_block minecraft:gold_block minecraft:netherite_block minecraft:copper_block "
         "minecraft:cut_copper minecraft:cut_copper_slab minecraft:cut_copper_stairs minecraft:chiseled_copper "
         "minecraft:copper_grate minecraft:copper_door minecraft:copper_trapdoor minecraft:waxed_copper_block "
         "minecraft:waxed_cut_copper minecraft:waxed_cut_copper_slab minecraft:waxed_cut_copper_stairs "
         "minecraft:waxed_chiseled_copper minecraft:waxed_copper_grate minecraft:waxed_copper_door "
         "minecraft:waxed_copper_trapdoor minecraft:exposed_copper minecraft:exposed_cut_copper "
         "minecraft:waxed_exposed_copper minecraft:waxed_exposed_cut_copper minecraft:iron_bars minecraft:chain "
         "minecraft:cauldron minecraft:water_cauldron minecraft:lava_cauldron minecraft:hopper %minecraft:anvil "
         "minecraft:heavy_weighted_pressure_plate minecraft:light_weighted_pressure_plate minecraft:lightning_rod "
         "minecraft:iron_door minecraft:iron_trapdoor")),
    (7, ("machines and casings: wood and metal in one texture, told apart by the texel's colour.",
         "minecraft:piston minecraft:sticky_piston minecraft:piston_head minecraft:smithing_table "
         "minecraft:stonecutter minecraft:grindstone %minecraft:rails")),
    (8, ("worked wood: planks, doors, furniture, stripped logs, shelves.", "%minecraft:planks %minecraft:wooden_slabs "
         "%minecraft:wooden_stairs %minecraft:wooden_doors %minecraft:wooden_trapdoors %minecraft:wooden_fences "
         "%c:fence_gates/wooden %minecraft:wooden_pressure_plates %minecraft:wooden_buttons %c:stripped_logs "
         "%c:stripped_woods %c:bookshelves %c:barrels/wooden minecraft:crafting_table minecraft:fletching_table "
         "minecraft:lectern minecraft:composter minecraft:ladder minecraft:note_block minecraft:jukebox")),
    (9, ("fired clay and concrete.", "%minecraft:terracotta %c:concretes minecraft:bricks minecraft:brick_slab "
         "minecraft:brick_stairs minecraft:brick_wall minecraft:flower_pot")),
    (15, ("the ground: earth, grass, gravel, mud.", "%minecraft:dirt %c:gravels %minecraft:nylium minecraft:farmland "
          "minecraft:dirt_path minecraft:clay minecraft:soul_sand minecraft:soul_soil")),
    (16, ("glass.", "%c:glass_blocks %c:glass_panes")),
]
KNOWN = {g: known for g, (what, known) in KNOWN_ORDER}


class Remote(io.RawIOBase):
    """A file on the net read in pieces, so a jar's list of files doesn't cost the whole jar."""
    PIECE = 1 << 19

    def __init__(self, url):
        self.url, self.at, self.pieces = url, 0, {}
        with self.ask(0, 0) as r:
            self.size = int(r.headers["Content-Range"].split("/")[1])

    def ask(self, a, b):
        return urllib.request.urlopen(urllib.request.Request(
            self.url, headers={"Range": f"bytes={a}-{b}", "User-Agent": "block-groups"}), timeout=60)

    def seekable(self):
        return True

    def readable(self):
        return True

    def tell(self):
        return self.at

    def seek(self, offset, whence=0):
        self.at = offset + (0 if whence == 0 else self.at if whence == 1 else self.size)
        return self.at

    def piece(self, i):
        for attempt in range(5):
            if i in self.pieces:
                break
            try:
                with self.ask(i * self.PIECE, min((i + 1) * self.PIECE, self.size) - 1) as r:
                    self.pieces[i] = r.read()
            except OSError:
                if attempt == 4:
                    raise
                time.sleep(1 + attempt)
        return self.pieces[i]

    def readinto(self, into):
        done = 0
        while done < len(into) and self.at < self.size:
            i, start = divmod(self.at, self.PIECE)
            part = self.piece(i)[start:start + len(into) - done]
            into[done:done + len(part)] = part
            done += len(part)
            self.at += len(part)
        return done


def names_in(jar, nested=True):
    out = set()
    for n in jar.namelist():
        m = re.match(r"assets/([^/]+)/blockstates/(.+)\.json$", n)
        if m:
            out.add(f"{m[1]}:{m[2]}")
        elif nested and n.startswith("META-INF/jarjar/") and n.endswith(".jar"):
            out |= names_in(zipfile.ZipFile(io.BytesIO(jar.read(n))), False)
    return out


def names_of(meta):
    url = re.search(r'^url = "(.*)"', meta.read_text(), re.M)
    return names_in(zipfile.ZipFile(io.BufferedReader(Remote(url[1]), 1 << 16))) if url else set()


def all_names():
    metas = sorted(MODS.glob("*.pw.toml"))
    with concurrent.futures.ThreadPoolExecutor(24) as pool:
        return sorted(set().union(*pool.map(names_of, metas)))


def group_of(name):
    mod, block = name.split(":", 1)
    if mod == "minecraft":
        return None
    for group, words in RULES:
        if re.search(words, block):
            return group
    return 7 if mod in MACHINE_MODS else None


def main():
    args = sys.argv[1:]
    kept = pathlib.Path(args[1]) if args[:1] == ["--names"] else None
    if kept and kept.is_file():
        names = json.loads(kept.read_text())
    else:
        names = all_names()
        if kept:
            kept.write_text(json.dumps(names))
    head = PROPS.read_text().split(START)[0].rstrip("\n")
    named = set(re.findall(r"(?<![%\w])([a-z0-9_.-]+:[a-z0-9_./-]+)", head + " ".join(KNOWN.values())))
    groups = collections.defaultdict(list)
    for n in names:
        g = group_of(n)
        if g is not None and n not in named:
            groups[g].append(n)
    text = head + "\n\n" + START + ": what blocks are made of (lib/surface.glsl).\n"
    for g, (what, known) in KNOWN_ORDER:
        lines = textwrap.wrap(known + " " + " ".join(groups[g]), 116, break_long_words=False, break_on_hyphens=False)
        text += f"\n# {g}: {what}\nblock.{g} = " + " \\\n    ".join(lines) + "\n"
    PROPS.write_text(text)
    print({g: len(v) for g, v in sorted(groups.items())}, "of", len(names))


if __name__ == "__main__":
    main()
