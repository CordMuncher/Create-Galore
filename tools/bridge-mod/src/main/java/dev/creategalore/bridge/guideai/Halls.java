package dev.creategalore.bridge.guideai;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * Lays out Create production halls from a list of stations (load, crush, mix, wash, blast, smoke, press, sort, store) in a
 * building of a style, and a few whole machines: a smelt-and-cook hall, a precision mechanism works and a glasshouse. Every
 * station was run with real items on a test server; what the belts, fans and funnels carry at a time and
 * how the smoke gets out is set by those runs.
 *
 * <p>In a line x runs with the items (west to east), z from the front (0) to the back wall (7), y up from the floor (0). The
 * main belt lies at y=1, z=4 with its stores at y=2, since a funnel feeds a belt only from on top of it. Two rails of
 * Encased Chain Drives run along the back: the fast one (y=3, z=6) turns at -32 RPM and works fans, presses, mixers and
 * crushing wheels, the slow one (y=1, z=6) at -16 RPM and works the belts, which so run east. The finished layout is turned
 * half round, so its front faces the player like any other model.
 */
final class Halls {
    /** The belt's row. */
    private static final int B = 4;
    /** The widest a hall can be and still be a model: its line, both end walls and the eaves. */
    private static final int LONGEST = Models.MAX_SIZE - 4;
    private static final int GRID = 4;

    static final List<String> STYLES = List.of("foundry", "mill", "brassworks");
    static final List<String> ROOFS = List.of("saw", "gable");
    static final List<String> STATIONS = List.of("load", "crush", "mix", "heat_mix", "buffer", "wash", "blast", "smoke", "haunt", "press", "sort", "store");
    private static final Map<String, String> AIR = Map.of("blast", "minecraft:lava", "smoke", "minecraft:campfire[facing=west]",
            "wash", "minecraft:water", "haunt", "minecraft:soul_campfire[facing=west]");
    /** What a line's store hands out when the player's list leaves it open: what the first air on the line can treat. */
    private static final Map<String, String> TREATS = Map.of("blast", "smeltable !smokable", "smoke", "smokable", "wash", "washable", "haunt", "hauntable");

    private static final String ENGINE = "simulated:red_portable_engine[facing=north]";
    static final List<String> DRIVES = List.of("engine", "water");
    /** What the machines ask for at 32 RPM, and what a Water Wheel gives, in su. */
    private static final Map<String, Integer> STRESS = Map.of("crush", 512, "press", 256, "mix", 128, "heat_mix", 128,
            "wash", 64, "blast", 64, "smoke", 64, "haunt", 64);
    private static final int WHEEL = 256;
    private static final String STORE = "minecraft:barrel[facing=up]";
    private static final String FRAME = "adpother:iron_filter_frame";

    /** A belt in andesite casing. */
    private static final CompoundTag CASED = new CompoundTag();

    static {
        CASED.putString("Casing", "ANDESITE");
    }

    private Halls() {
    }

    /** One station: what it does, what its funnels take ({@link Wiring#filter}), and how many at a time (0 = the usual). */
    record Station(String does, List<String> takes, int amount) {
        static Station of(String does, int amount, String... takes) {
            return new Station(does, List.of(takes), amount);
        }
    }

    record Spec(String design, String style, String roof, String drive, List<Station> stations) {
    }

    /** A line as a preset: its stations, the look it was drawn in and what it does. */
    private record Line(String style, String roof, String about, Station... stations) {
    }

    private static final Map<String, Line> LINES = new LinkedHashMap<>();
    static {
        LINES.put("kiln", new Line("foundry", "saw", "smelts anything a blast furnace can: about 400 ingots a minute",
                Station.of("load", 16, "smeltable !smokable"), Station.of("blast", 0), Station.of("store", 0)));
        LINES.put("smokehouse", new Line("mill", "gable", "cooks food: about 330 a minute",
                Station.of("load", 16, "smokable"), Station.of("smoke", 0), Station.of("store", 0)));
        LINES.put("laundry", new Line("mill", "saw", "washes gravel, sand and crushed ore: about 230 a minute",
                Station.of("load", 16, "washable"), Station.of("wash", 0), Station.of("store", 0)));
        LINES.put("ore_works", new Line("foundry", "saw", "crushes raw ore and stone and washes it into nuggets: about 80 raw a minute",
                Station.of("crush", 64), Station.of("buffer", 16), Station.of("wash", 0), Station.of("store", 0)));
        LINES.put("bakery", new Line("mill", "gable", "crushes wheat to flour, washes it to dough and bakes it: about 50 bread a minute",
                Station.of("crush", 5, "minecraft:wheat"), Station.of("wash", 0), Station.of("smoke", 0), Station.of("store", 0)));
        LINES.put("brass_works", new Line("brassworks", "saw", "mixes copper and zinc over a Blaze Burner and presses the brass into sheets: "
                + "about 12 a minute; the burner needs fuel", Station.of("heat_mix", 0), Station.of("press", 0), Station.of("store", 0)));
        LINES.put("alloy_works", new Line("foundry", "gable", "mixes andesite and iron nuggets into andesite alloy: about 18 a minute",
                Station.of("mix", 0), Station.of("store", 0)));
        LINES.put("press_works", new Line("brassworks", "saw", "presses ingots into sheets: about 13 a minute, all one press can do",
                Station.of("load", 16), Station.of("press", 0), Station.of("store", 0)));
        LINES.put("storage_sorter", new Line("mill", "gable", "sorts anything into six stores, the rest into a seventh",
                Station.of("load", 0),
                Station.of("sort", 0, "consumable #c:foods smokable", "#c:raw_materials #c:ingots #c:nuggets #c:ores #c:plates",
                        "#minecraft:logs #minecraft:planks furnace_fuel"),
                Station.of("sort", 0, "#c:gems #c:dusts", "#c:stones #c:cobblestones #c:sands #c:gravels #minecraft:dirt",
                        "compostable #c:seeds #c:crops"),
                Station.of("store", 0)));
    }
    private static final List<String> CROPS = List.of("wheat", "carrots", "potatoes", "beetroots");

    /** Every design hall takes. */
    static List<String> designs() {
        List<String> out = new ArrayList<>(List.of("line", "smelt_and_cook", "mechanisms"));
        out.addAll(LINES.keySet());
        for (String crop : CROPS) out.add("glasshouse_" + crop);
        return out;
    }

    static JsonObject definition() {
        JsonObject station = new JsonObject();
        station.addProperty("type", "object");
        JsonObject s = new JsonObject();
        JsonObject takes = new JsonObject();
        takes.addProperty("type", "array");
        JsonObject text = new JsonObject();
        text.addProperty("type", "string");
        s.add("does", text);
        takes.add("items", text);
        s.add("takes", takes);
        JsonObject number = new JsonObject();
        number.addProperty("type", "integer");
        s.add("amount", number);
        close(station, s);
        JsonObject stations = new JsonObject();
        stations.addProperty("type", "array");
        stations.add("items", station);
        JsonObject o = new JsonObject();
        o.addProperty("type", "object");
        JsonObject p = new JsonObject();
        p.add("design", text);
        p.add("style", text);
        p.add("drive", text);
        p.add("stations", stations);
        close(o, p);
        JsonObject a = new JsonObject();
        a.addProperty("type", "array");
        a.addProperty("description", "See design_guide machine.");
        a.add("items", o);
        return a;
    }

    private static void close(JsonObject o, JsonObject props) {
        o.add("properties", props);
        JsonArray req = new JsonArray();
        props.keySet().forEach(req::add);
        o.add("required", req);
        o.addProperty("additionalProperties", false);
    }

    private static String word(JsonObject o, String key) {
        return GuideText.string(o, key).strip().toLowerCase(Locale.ROOT).replace(' ', '_').replace('-', '_');
    }

    static Spec spec(JsonObject o, List<String> problems) {
        String design = word(o, "design"), style = word(o, "style"), roof = "", drive = word(o, "drive");
        if (drive.isEmpty()) drive = DRIVES.get(0);
        if (!DRIVES.contains(drive)) problems.add("hall drive must be one of " + String.join(", ", DRIVES));
        if (drive.equals("water") && design.startsWith("glasshouse_")) problems.add("a glasshouse is driven from its roof, so its drive is engine");
        // A roof can follow the style ("mill gable").
        for (String r : ROOFS) if (style.endsWith("_" + r)) {
            roof = r;
            style = style.substring(0, style.length() - r.length() - 1);
        }
        if (design.isEmpty()) design = "line";
        if (!designs().contains(design)) problems.add("hall design must be one of " + String.join(", ", designs()));
        if (!style.isEmpty() && !STYLES.contains(style)) problems.add("hall style must be one of " + String.join(", ", STYLES));
        List<Station> stations = new ArrayList<>();
        if (o.has("stations") && o.get("stations").isJsonArray()) for (JsonElement e : o.getAsJsonArray("stations")) {
            if (!e.isJsonObject()) continue;
            JsonObject st = e.getAsJsonObject();
            String does = word(st, "does");
            if (!STATIONS.contains(does)) {
                problems.add("a hall's station does one of " + String.join(", ", STATIONS) + ", not \"" + does + "\"");
                continue;
            }
            List<String> takes = new ArrayList<>();
            if (st.has("takes") && st.get("takes").isJsonArray())
                for (JsonElement t : st.getAsJsonArray("takes")) if (t.isJsonPrimitive() && !t.getAsString().isBlank()) takes.add(t.getAsString());
            for (String t : takes) {
                String bad = Wiring.filterProblem(List.of(t));
                if (bad != null) problems.add(bad);
            }
            stations.add(new Station(does, takes, Math.max(0, Math.min(64, Diagrams.intOr(st, "amount", 0)))));
        }
        Line line = LINES.get(design);
        if (stations.isEmpty() && line != null) stations.addAll(List.of(line.stations()));
        if (style.isEmpty()) style = line != null ? line.style() : design.equals("mechanisms") ? "brassworks" : "foundry";
        if (roof.isEmpty()) roof = line != null ? line.roof() : "saw";
        if (design.equals("line") && stations.isEmpty()) problems.add("a hall line needs its stations");
        return new Spec(design, style, roof, drive, stations);
    }

    static Airships.Layout design(Spec spec, List<String> problems) {
        Hall h;
        if (spec.design().equals("smelt_and_cook")) h = twin(spec, problems);
        else if (spec.design().equals("mechanisms")) h = shuttle(spec);
        else if (spec.design().startsWith("glasshouse_")) h = glasshouse(spec);
        else h = line(spec, problems);
        return h == null || !problems.isEmpty() ? null : h.layout(problems);
    }

    // ---------- a line ----------

    private static Hall line(Spec spec, List<String> problems) {
        List<Station> plan = arranged(spec.stations(), problems);
        if (!problems.isEmpty()) return null;
        Hall h = new Hall(spec.style());
        for (int i = 0; i < plan.size(); i++) h.station(plan, i);
        if (h.x > LONGEST) {
            problems.add("that line is " + (h.x + 4) + " blocks long and a model holds " + Models.MAX_SIZE + " (crush and the air stations "
                    + "take 8 blocks, the others 4, and " + LONGEST + " is the most): split it into two halls, the first one's store "
                    + "feeding the second");
            return null;
        }
        int engine = h.engine;
        h.rails(engine);
        h.floor();
        h.shell(spec.roof());
        for (int x : h.stacks) h.chimney(x, 17);
        h.drive(spec.drive(), engine, plan.stream().mapToInt(s -> STRESS.getOrDefault(s.does(), 0)).sum());
        Line known = LINES.get(spec.design());
        h.about = "A Create hall in " + spec.style() + " style that " + (known != null && spec.stations().equals(List.of(known.stations()))
                ? known.about() : "runs, in order: " + String.join(", ", plan.stream().map(Station::does).toList())) + ".";
        return h;
    }

    /** The stations as they can work in a row: what's missing is added, and an order that can't work is refused with why. */
    private static List<Station> arranged(List<Station> asked, List<String> problems) {
        List<Station> plan = new ArrayList<>();
        for (int i = 0; i < asked.size(); i++) {
            Station s = asked.get(i);
            boolean first = plan.isEmpty();
            boolean starts = List.of("load", "crush", "mix", "heat_mix").contains(s.does());
            if (first && !starts) plan.add(Station.of("load", 16));
            if (!first && starts) {
                problems.add(s.does() + " has to be the first station of a hall (it holds the store the line starts from)");
                return plan;
            }
            String before = plan.isEmpty() ? "" : plan.get(plan.size() - 1).does();
            if (s.does().equals("blast") && !before.equals("load") && !before.equals("buffer")) {
                // Blasting air burns up whatever it can't smelt, so only a filtered store may feed it.
                plan.add(Station.of("buffer", 16, TREATS.get("blast")));
            }
            if (s.does().equals("sort") && (s.takes().isEmpty() || s.takes().size() > 3)) {
                problems.add("a sort station needs one to three entries in takes, one for each of its stores");
                return plan;
            }
            if (s.does().equals("store") && i < asked.size() - 1) {
                problems.add("store ends a hall; use buffer for a store in the middle of the line");
                return plan;
            }
            plan.add(s);
        }
        if (plan.isEmpty() || !plan.get(plan.size() - 1).does().equals("store")) plan.add(Station.of("store", 0));
        return plan;
    }

    /** The first air down the line from {@code i}, before the next store: what the store at {@code i} should hand out. */
    private static String treated(List<Station> plan, int i) {
        for (int k = i + 1; k < plan.size() && !plan.get(k).does().equals("buffer"); k++)
            if (AIR.containsKey(plan.get(k).does())) return TREATS.get(plan.get(k).does());
        return null;
    }

    /** The building under way: its cells as block states, the settings its blocks carry, and where things stand. */
    private static class Hall {
        final Map<BlockPos, String> cells = new LinkedHashMap<>();
        final List<JsonObject> settings = new ArrayList<>();
        final Map<String, BlockPos> ports = new LinkedHashMap<>();
        final List<String> notes = new ArrayList<>();
        final Map<String, String> style;
        final TreeSet<Integer> fast = new TreeSet<>(), slow = new TreeSet<>();
        final List<Integer> stacks = new ArrayList<>(), cased = new ArrayList<>();
        int back = 7, eaves = 5, x = 0, engine = 2;
        boolean twoDoors, turn = true;
        private Integer beltFrom;
        private int[] pulley = {};
        String about = "";

        Hall(String style) {
            this.style = style(style);
        }

        String s(String key) {
            return style.get(key);
        }

        void b(String block, int x, int y, int z) {
            b(block, x, y, z, x, y, z, false);
        }

        void b(String block, int x, int y, int z, int x2, int y2, int z2) {
            b(block, x, y, z, x2, y2, z2, false);
        }

        /** Fills a box; {@code keep} leaves what stands there already. "air" clears. */
        void b(String block, int x, int y, int z, int x2, int y2, int z2, boolean keep) {
            if (!block.equals("air") && !block.split("\\[")[0].contains(":")) block = "create:" + block;
            for (int i = Math.min(x, x2); i <= Math.max(x, x2); i++)
                for (int j = Math.min(y, y2); j <= Math.max(y, y2); j++)
                    for (int k = Math.min(z, z2); k <= Math.max(z, z2); k++) {
                        BlockPos p = new BlockPos(i, j, k);
                        if (keep && cells.containsKey(p)) continue;
                        if (block.equals("air")) cells.remove(p);
                        else cells.put(p, block);
                    }
        }

        void keep(String block, int x, int y, int z) {
            b(block, x, y, z, x, y, z, true);
        }

        /** A funnel's filter and how many it moves at a time. */
        void filter(int x, int y, int z, String takes, int amount) {
            filter(x, y, z, takes == null || takes.isBlank() ? List.of() : List.of(takes), amount);
        }

        void filter(int x, int y, int z, List<String> takes, int amount) {
            settings.add(Wiring.filter(new BlockPos(x, y, z), takes, amount));
        }

        /** A level belt from x to x2 on row z; items ride from the first to the second. */
        void belt(int x, int x2, int y, int z, int... pulleys) {
            int n = Math.abs(x2 - x), d = Integer.signum(x2 - x);
            for (int i = 0; i <= n; i++) {
                int at = i;
                String part = i == 0 ? "start" : i == n ? "end" : Arrays.stream(pulleys).anyMatch(q -> q == at) ? "pulley" : "middle";
                b("belt[facing=" + (d > 0 ? "east" : "west") + ",slope=horizontal,part=" + part + "]", x + i * d, y, z);
            }
        }

        /** A run of chain drives along x or up y, their shafts along z. */
        void chain(int x, int y, int x2, int y2, int z) {
            int ax = Math.min(x, x2), bx = Math.max(x, x2), ay = Math.min(y, y2), by = Math.max(y, y2);
            int n = bx - ax + by - ay;
            boolean along = by == ay;
            for (int i = 0; i <= n; i++) {
                String part = n == 0 ? "none" : i == 0 ? "start" : i == n ? "end" : "middle";
                b("encased_chain_drive[axis=z,axis_along_first=" + along + ",part=" + part + "]", along ? ax + i : ax, along ? ay : ay + i, z);
            }
        }

        // ---------- the belt line ----------

        void start(int x) {
            beltFrom = x;
            b("shaft[axis=z]", x, 1, 5);
            slow.add(x);
        }

        void end(int x) {
            int a = beltFrom;
            while (x - a + 1 > 18) { // a belt is 20 blocks at most: carry on with a new one
                belt(a, a + 15, 1, B, pulley);
                pulley = new int[0];
                a += 16;
                b("shaft[axis=z]", a, 1, 5);
                slow.add(a);
            }
            belt(a, x, 1, B, pulley);
            pulley = new int[0];
            beltFrom = null;
        }

        /** Reduction with a turn round: the fast rail's -32 to the slow rail's -16. */
        void gears(int x) {
            b("cogwheel[axis=z]", x, 3, 5);
            b("cogwheel[axis=z]", x, 2, 5);
            b("large_cogwheel[axis=z]", x + 1, 1, 5);
            fast.add(x);
            slow.add(x + 1);
        }

        void station(List<Station> plan, int i) {
            Station s = plan.get(i);
            String next = i + 1 < plan.size() ? plan.get(i + 1).does() : "", before = i > 0 ? plan.get(i - 1).does() : "";
            String takes = String.join(" ", s.takes());
            if (takes.isEmpty() && s.does().equals("load")) takes = java.util.Objects.requireNonNullElse(treated(plan, i), "");
            if (takes.isEmpty() && s.does().equals("buffer") && next.equals("blast")) takes = TREATS.get("blast");
            switch (s.does()) {
                case "load" -> load(takes, s.amount() > 0 ? s.amount() : next.equals("sort") ? 0 : 16);
                // Crushed straight into the air, a batch must stay small enough for it, and wheat triples.
                case "crush" -> crush(takes, s.amount() > 0 ? s.amount() : AIR.containsKey(next) ? 5 : 64);
                case "mix", "heat_mix" -> mix(s.does().equals("heat_mix"));
                case "buffer" -> {
                    // A tunnel's mouth stands over the next station's first block, which a buffer needs for its funnel.
                    if (AIR.containsKey(before)) x += GRID;
                    buffer(takes, s.amount() > 0 ? s.amount() : 16);
                }
                case "press" -> press();
                case "sort" -> sort(s.takes());
                case "store" -> store();
                default -> air(s.does());
            }
        }

        void load(String takes, int amount) {
            b(s("casing"), x, 1, B);
            b(STORE, x, 2, B);
            ports.put("goes in", new BlockPos(x, 2, B));
            b("brass_belt_funnel[facing=east,shape=retracted]", x + 1, 2, B);
            if (!takes.isEmpty() || amount > 0) filter(x + 1, 2, B, takes, amount);
            start(x + 1);
            gears(x + 2);
            x += GRID;
        }

        void store() {
            end(x + 2);
            b("brass_belt_funnel[facing=west,shape=retracted]", x + 2, 2, B);
            b(s("casing"), x + 3, 1, B);
            b(STORE, x + 3, 2, B);
            ports.put("comes out", new BlockPos(x + 3, 2, B));
            x += GRID;
        }

        /**
         * A tunnel with its fan at the near end, blowing along the belt the way items ride: six belt blocks in the air,
         * which is long enough for 16 items at a time at 16 RPM. Over lava and campfires it is a tall sealed chamber under a
         * chimney, with room for the smoke of two batches.
         */
        void air(String kind) {
            boolean smog = kind.equals("blast") || kind.equals("smoke");
            b("gearbox[axis=y]", x, 2, B);
            chain(x, 2, x, 3, 5);
            fast.add(x);
            b("encased_fan[facing=east]", x + 1, 2, B);
            b(AIR.get(kind), x + 2, 2, B);
            b(s("grate"), x + 3, 2, B);
            String w = smog ? s("chimney") : s("casing");
            int h = smog ? 6 : 3;
            b(w, x + 1, 1, 3, x + 8, h, 3);
            b(w, x + 1, 2, 5, x + 8, h, 5);
            b(w, x + 1, 1, 5, x + 8, 1, 5, true);
            b(w, x + 1, 3, B, x + 8, h, B);
            b(s("casing"), x + 8, 2, B); // the far mouth: the next station's first block over the belt
            b(s("glass"), x + 4, 2, 3, x + 7, 2, 3);
            if (smog) {
                b("air", x + 4, 3, B, x + 7, 5, B);
                cased.add(x + 1);
                cased.add(x + 8);
                stacks.add(x + 5);
            } else b(s("glass"), x + 4, 3, B, x + 7, 3, B);
            x += 2 * GRID;
        }

        /**
         * A basin under a mixer with a hopper and a store of its own on each side, so neither ingredient can crowd the other
         * out; it pours onto the belt. A Blaze Burner stands below when the recipe needs heat.
         */
        void mix(boolean heat) {
            int c = x + 1;
            b(heat ? "blaze_burner[blaze=kindled,facing=west]" : s("casing"), c, 1, B);
            b("basin[facing=east]", c, 2, B);
            b("mechanical_mixer", c, 4, B);
            for (int side = -1; side <= 1; side += 2) {
                b("minecraft:hopper[facing=" + (side < 0 ? "south" : "north") + "]", c, 2, B + side);
                b(STORE, c, 3, B + side);
                b(s("casing"), c, 1, B + side);
                ports.put(side < 0 ? "takes the first ingredient" : "takes the second ingredient", new BlockPos(c, 3, B + side));
            }
            b("gearbox[axis=x]", c + 1, 3, B);
            b("cogwheel[axis=y]", c + 1, 4, B);
            beltFrom = c + 1;
            pulley = new int[] {1};
            gears(c + 1);
            engine = 3;
            x += GRID;
        }

        /** One press: the belt waits under it until the whole batch is done, so a second in the row would have nothing to do. */
        void press() {
            b("mechanical_press[facing=north]", x + 2, 3, B);
            b("shaft[axis=z]", x + 2, 3, 5);
            fast.add(x + 2);
            x += GRID;
        }

        /**
         * A loading dock with crushing wheels: its store and belt a block higher, the wheels one over the other, the crushed
         * items out onto the line below. Its gears turn the wheels against each other.
         */
        void crush(String takes, int amount) {
            int c = x + 4;
            b(s("casing"), x, 1, B, x, 2, B);
            b(STORE, x, 3, B);
            ports.put("goes in", new BlockPos(x, 3, B));
            b("brass_belt_funnel[facing=east,shape=retracted]", x + 1, 3, B);
            filter(x + 1, 3, B, takes, amount);
            belt(x + 1, x + 3, 2, B, 1);
            b(s("casing"), x + 1, 1, B, x + 3, 1, B);
            b("crushing_wheel[axis=z]", c, 3, B);
            b("crushing_wheel[axis=z]", c, 1, B);
            int[][] cogs = {{c + 1, 3}, {c, 3}, {c - 1, 3}, {c - 2, 3}, {c - 2, 2}, {c - 2, 1}, {c - 1, 1}};
            for (int[] g : cogs) b("cogwheel[axis=z]", g[0], g[1], 5);
            chain(c - 1, 1, c, 1, 6);
            b("shaft[axis=z]", c, 1, 5);
            fast.add(c + 1);
            beltFrom = c + 1;
            pulley = new int[] {1}; // the large cog itself turns the belt, at its second block
            gears(c + 1);
            engine = 9;
            x += 2 * GRID;
        }

        /** The belt ends in a store and a new one starts behind it: big batches in, small ones out. */
        void buffer(String takes, int amount) {
            end(x);
            b("brass_belt_funnel[facing=west,shape=retracted]", x, 2, B);
            b(s("casing"), x + 1, 1, B);
            b(STORE, x + 1, 2, B);
            b("brass_belt_funnel[facing=east,shape=retracted]", x + 2, 2, B);
            filter(x + 2, 2, B, takes, amount);
            start(x + 2);
            x += GRID;
        }

        /** A row of stores in front of the belt, each with a filtered funnel taking its own items off. */
        void sort(List<String> stores) {
            for (int i = 1; i <= stores.size(); i++) { // the first block over the belt stays free
                b("brass_belt_funnel[facing=south,shape=pulling]", x + i, 2, B);
                b("minecraft:barrel[facing=north]", x + i, 2, 3);
                b(s("casing"), x + i, 1, 3);
                filter(x + i, 2, B, stores.get(i - 1), 64);
                ports.put("keeps " + stores.get(i - 1), new BlockPos(x + i, 2, 3));
            }
            x += GRID;
        }

        // ---------- the drive and the building ----------

        void rails(int engine) {
            fast.add(engine);
            chain(fast.first(), 3, fast.last(), 3, 6);
            if (slow.size() > 1) chain(slow.first(), 1, slow.last(), 1, 6);
            for (int at : cased) casing(at, B);
        }

        /** Andesite casing on a belt block, so no smoke gets past it. */
        void casing(int x, int z) {
            BlockPos p = new BlockPos(x, 1, z);
            String belt = cells.get(p);
            if (belt == null || !belt.contains("belt[")) return;
            cells.put(p, belt.replace("belt[", "belt[casing=true,"));
            settings.add(Wiring.data(p, CASED));
        }

        /** Floor, walls and roof round what stands there, which keeps its place. */
        void closed(String roof) {
            floor();
            Map<BlockPos, String> machine = new LinkedHashMap<>(cells);
            shell(roof);
            cells.putAll(machine);
        }

        /** Turns the fast rail at block {@code at} through the back wall: an engine in it, or Water Wheels behind it. */
        void drive(String kind, int at, int su) {
            if (kind.equals("water")) wheels(at, Math.max(1, (su + WHEEL - 1) / WHEEL));
            else b(ENGINE, at, 3, back);
        }

        /**
         * A water drive on the back wall: {@code n} wheels in a row under a flume, turned the same way by the water falling
         * past them and running off below, and a lean-to with two pairs of cogs that make 32 RPM of their 8.
         */
        void wheels(int at, int n) {
            int z = back, a = at - 1, c = at + 4, w0 = z + 5, w1 = w0 + n, fall = at + 3;
            String trim = s("trim"), wall = s("wall"), beam = s("beam"), through = "andesite_encased_shaft[axis=z]";
            b(trim, a, 0, z + 1, c, 0, w1);
            b(wall, a, 1, z + 1, c, 4, z + 1, true);
            b(wall, a, 1, z + 2, c, 4, z + 4);
            b("air", a + 1, 1, z + 2, c - 1, 4, z + 3);
            for (int x : new int[] {a, c}) {
                b(trim, x, 1, z + 2, x, 1, z + 4);
                b(s("glass"), x, 2, z + 2, x, 3, z + 3);
                b(turned(beam, "y"), x, 1, z + 4, x, 4, z + 4);
            }
            b(s("roof_stairs") + "[facing=north]", a, 5, z + 2, c, 5, z + 2);
            b(s("roof_slab") + "[type=bottom]", a, 5, z + 3, c, 5, z + 3);
            b(through, at, 3, z, at, 3, z + 1);
            b("cogwheel[axis=z]", at, 3, z + 2);
            b("large_cogwheel[axis=z]", at + 1, 2, z + 2);
            b("cogwheel[axis=z]", at + 1, 2, z + 3);
            b("large_cogwheel[axis=z]", at + 2, 3, z + 3);
            b(through, at + 2, 3, z + 4);
            // The race under the wheels and the flume over them.
            b(trim, at, 1, w0, c, 1, w1);
            b(trim, at, 2, w0, at, 2, w1);
            b(trim, c, 2, w0, c, 2, w1);
            b(trim, at, 2, w1, c, 2, w1);
            b(turned(beam, "z"), at + 2, 5, z + 4, at + 2, 5, w1);
            b(turned(beam, "z"), c, 5, z + 4, c, 5, w1);
            b(turned(beam, "x"), fall, 5, z + 4);
            b(turned(beam, "x"), at, 5, w1, c, 5, w1);
            for (int x : new int[] {at, c}) b(turned(beam, "y"), x, 3, w1, x, 4, w1);
            for (int i = w0; i < w1; i++) {
                b("water_wheel[facing=south]", at + 2, 3, i);
                b("minecraft:water", fall, 5, i);
                b("minecraft:water[level=8]", fall, 2, i, fall, 4, i);
                b("minecraft:water[level=1]", at + 2, 2, i);
                b("minecraft:water[level=2]", at + 1, 2, i);
            }
            b("shaft[axis=z]", at + 2, 3, w1);
        }

        void floor() {
            for (int i = 0; i < x; i++)
                for (int z = 0; z < 8; z++) keep((i / 2 + z / 2) % 2 != 0 ? s("floor") : s("floor2"), i, 0, z);
        }

        /** A brick stack over a tunnel: two flues side by side with filter frames in the foot, open to the sky. */
        void chimney(int x, int top) {
            stack(x, top, B - 1, B + 1, B, B, 4);
        }

        /** A stack two flues wide around x and x + 1, from z0 to z1 outside and f0 to f1 inside, {@code frames} high in frames. */
        void stack(int x, int top, int z0, int z1, int f0, int f1, int frames) {
            String w = s("chimney"), stairs = s("chimney_stairs");
            int a = x - 1, b = x + 2, foot = 6;
            for (int y = foot + 1; y < top; y++)
                for (int i = a; i <= b; i++)
                    for (int z = z0; z <= z1; z++) {
                        boolean corner = (i == a || i == b) && (z == z0 || z == z1);
                        b(y == 10 || y == top - 4 ? s("trim") : corner && y > 10 ? s("chimney_wall") : w, i, y, z);
                    }
            b("air", x, foot, f0, x + 1, top, f1);
            b(FRAME, x, foot, f0, x + 1, foot - 1 + frames, f1);
            for (int y : new int[] {10, top - 1}) { // foot and corbelled crown
                for (int i = a; i <= b; i++) {
                    b(stairs + "[facing=south,half=top]", i, y, z0 - 1);
                    b(stairs + "[facing=north,half=top]", i, y, z1 + 1);
                }
                for (int z = z0; z <= z1; z++) {
                    b(stairs + "[facing=east,half=top]", a - 1, y, z);
                    b(stairs + "[facing=west,half=top]", b + 1, y, z);
                }
            }
            for (int i = a; i <= b; i++) {
                b(s("trim_slab"), i, top, z0);
                b(s("trim_slab"), i, top, z1);
            }
            for (int i : new int[] {a, b}) {
                for (int z = z0 + 1; z < z1; z++) b(s("trim_slab"), i, top, z);
                b(w, i, top - 1, z0);
                b(w, i, top - 1, z1);
            }
        }

        static String turned(String block, String axis) {
            return block.contains("[") || !block.contains("log") ? block : block + "[axis=" + axis + "]";
        }

        void shell(String roof) {
            String wall = s("wall"), trim = s("trim"), window = s("window"), post = turned(s("post"), "y");
            int e = x;
            final int front = 0, w = -1;
            List<Integer> posts = new ArrayList<>();
            for (int k = 0; k < x / GRID; k++) posts.add(GRID * k - 1);
            posts.add(x);
            b(trim, w, 0, front, e, 0, back, true);
            for (int i = w - 1; i <= e + 1; i++) {
                keep(s("trim_stairs") + "[facing=south]", i, 0, front - 1);
                keep(s("trim_stairs") + "[facing=north]", i, 0, back + 1);
            }
            for (int z = front; z <= back; z++) {
                keep(s("trim_stairs") + "[facing=east]", w - 1, 0, z);
                keep(s("trim_stairs") + "[facing=west]", e + 1, 0, z);
            }
            for (int i : posts) // piers: full height, one block proud of the wall
                for (int o = -1; o <= 1; o += 2) {
                    int z = o < 0 ? front : back;
                    b(post, i, 1, z, i, eaves, z);
                    b(trim, i, 0, z + o);
                    b(trim, i, 1, z + o);
                    b(post, i, 2, z + o, i, eaves - 1, z + o);
                    b(trim, i, eaves, z + o);
                }
            for (int k = 0; k + 1 < posts.size(); k++) { // bays
                int a = posts.get(k) + 1, c = posts.get(k + 1) - 1;
                for (int i = a; i <= c; i++) {
                    b(trim, i, 1, front);
                    b(window, i, 2, front, i, eaves - 1, front);
                    b(wall, i, eaves, front);
                    keep(trim, i, 1, back);
                    b(wall, i, 2, back, i, eaves, back, true);
                    for (int o = -1; o <= 1; o += 2) {
                        int z = o < 0 ? front : back;
                        keep(s("trim_slab") + "[type=top]", i, 1, z + o);
                        b(s("wall_stairs") + "[facing=" + (o < 0 ? "south" : "north") + ",half=top]", i, eaves, z + o);
                    }
                }
                b(s("wall_stairs") + "[facing=west,half=top]", a, eaves - 1, front);
                b(s("wall_stairs") + "[facing=east,half=top]", c, eaves - 1, front);
                for (int i = a + (c - a) / 2; i <= c - (c - a) / 2; i++) b(window, i, 3, back, i, 4, back);
            }
            for (int i : new int[] {w, e}) { // end walls
                b(trim, i, 1, front + 1, i, 1, back - 1, true);
                b(wall, i, 2, front + 1, i, eaves, back - 1, true);
            }
            door(e, 2, 1);
            b(window, e, 2, 4, e, 3, 6);
            if (twoDoors) door(w, back - 3, -1);
            else {
                b(window, w, 3, 4, w, 4, 6);
                b(s("wall_stairs") + "[facing=south,half=top]", w, 4, 6);
                b(s("wall_stairs") + "[facing=north,half=top]", w, 4, 4);
            }
            if (roof.equals("gable")) gable(w, e, front);
            else saw(posts, e, front);
            for (int i : posts.subList(1, posts.size() - 1)) { // tie beams and lamps over the walkway
                b(turned(s("beam"), "z"), i, eaves, front + 1, i, eaves, back - 1, true);
                keep(s("lamp"), i, eaves - 1, 2);
            }
        }

        void door(int x, int z, int out) {
            String f = out > 0 ? "west" : "east", d = s("door"), trim = s("trim");
            b(s("trim_stairs") + "[facing=" + f + "]", x + out, 0, z - 1, x + out, 0, z);
            b(trim, x, 1, z - 2, x, 3, z - 2);
            b(trim, x, 1, z + 1, x, 3, z + 1);
            for (int y = 1; y <= 2; y++) {
                String half = y == 1 ? "lower" : "upper";
                b(d + "[facing=" + f + ",half=" + half + ",hinge=left]", x, y, out > 0 ? z - 1 : z);
                b(d + "[facing=" + f + ",half=" + half + ",hinge=right]", x, y, out > 0 ? z : z - 1);
            }
            b(s("trim_stairs") + "[facing=" + f + ",half=top]", x + out, 3, z - 1, x + out, 3, z);
            b(trim, x, 3, z - 1, x, 3, z);
        }

        /** North lights: every bay a slope of stairs falling east with an upright window at its west end. */
        void saw(List<Integer> posts, int e, int front) {
            int y = eaves + 1;
            for (int k = 0; k + 1 < posts.size(); k++) {
                int x0 = posts.get(k), span = posts.get(k + 1) - x0, n = Math.min(4, span);
                for (int i = 0; i < span; i++) {
                    int x = x0 + i, h = Math.max(y, y + n - 1 - i);
                    b(h > y || i < n ? s("roof_stairs") + "[facing=west]" : s("roof_slab") + "[type=bottom]", x, h, front - 1, x, h, back + 1);
                    if (h <= y) continue;
                    b(s("wall"), x, y, front, x, h - 1, front);
                    b(s("wall"), x, y, back, x, h - 1, back);
                    if (i > 0) continue;
                    b(s("window"), x, y, front + 1, x, h - 1, back - 1, true);
                    b(turned(s("beam"), "y"), x, y, front, x, h - 1, front);
                    b(turned(s("beam"), "y"), x, y, back, x, h - 1, back);
                }
            }
            b(s("roof_slab") + "[type=bottom]", e, y, front - 1, e, y, back + 1);
        }

        /** A plain pitched roof along the hall with a glazed ridge. */
        void gable(int w, int e, int front) {
            int y = eaves + 1;
            for (int k = 0; k < (back - front + 4) / 2; k++) {
                int a = front - 1 + k, c = back + 1 - k;
                if (a > c) break;
                b(s("roof_stairs") + "[facing=south]", w - 1, y + k, a, e + 1, y + k, a);
                b(s("roof_stairs") + "[facing=north]", w - 1, y + k, c, e + 1, y + k, c);
                if (c - a > 1) for (int i : new int[] {w, e}) b(s("wall"), i, y + k, a + 1, i, y + k, c - 1);
            }
            for (int i : new int[] {w, e}) b(s("window"), i, y + 1, 3, i, y + 2, back - 3);
        }

        /** The finished building from cell 0,0,0, turned half round where its front is at z = 0, so it faces the player. */
        Airships.Layout layout(List<String> problems) {
            int x0 = Integer.MAX_VALUE, y0 = x0, z0 = x0, x1 = Integer.MIN_VALUE, y1 = x1, z1 = x1;
            for (BlockPos p : cells.keySet()) {
                x0 = Math.min(x0, p.getX());
                y0 = Math.min(y0, p.getY());
                z0 = Math.min(z0, p.getZ());
                x1 = Math.max(x1, p.getX());
                y1 = Math.max(y1, p.getY());
                z1 = Math.max(z1, p.getZ());
            }
            Map<String, BlockState> states = new HashMap<>();
            Map<BlockPos, BlockState> out = new HashMap<>();
            for (Map.Entry<BlockPos, String> e : cells.entrySet()) {
                BlockState st = states.computeIfAbsent(e.getValue(), Models::state);
                if (st == null) {
                    problems.add(e.getValue() + " isn't a block here, which this hall needs");
                    return null;
                }
                out.put(turned(e.getKey(), x0, y0, z0, x1, z1), turn ? turned(st) : st);
            }
            JsonArray wiring = new JsonArray();
            for (JsonObject o : settings) wiring.add(Wiring.moved(o, turned(Wiring.at(o), x0, y0, z0, x1, z1)));
            StringBuilder s = new StringBuilder("Laid out by the server from hall (for you: tell the player what it is and how to work it):\n").append(about);
            for (Map.Entry<String, BlockPos> e : ports.entrySet()) {
                BlockPos at = turned(e.getValue(), x0, y0, z0, x1, z1);
                s.append(" The barrel at ").append(at.getX()).append(',').append(at.getY()).append(',').append(at.getZ()).append(' ').append(e.getKey()).append('.');
            }
            List<String> pour = new ArrayList<>();
            int wheels = 0;
            for (Map.Entry<BlockPos, String> e : cells.entrySet()) {
                BlockPos at = turned(e.getKey(), x0, y0, z0, x1, z1);
                String where = at.getX() + "," + at.getY() + "," + at.getZ();
                switch (e.getValue()) {
                    case ENGINE -> s.append(" It all runs off the Portable Engine at ").append(where)
                            .append(", which burns furnace fuel; any drive of 32 RPM can take its place.");
                    case "create:water_wheel[facing=south]" -> wheels++;
                    case "minecraft:water", "minecraft:lava" -> pour.add(e.getValue().substring(10) + " at " + where);
                    default -> {
                    }
                }
            }
            if (wheels > 0) s.append(" It all runs off ").append(wheels == 1 ? "a Water Wheel" : wheels + " Water Wheels")
                    .append(" behind it, geared up from 8 to 32 RPM.");
            if (wheels > 0 || cells.containsValue(ENGINE)) s.append(" Fill the stores once it all turns.");
            if (!pour.isEmpty()) s.append(" The player pours by hand, since a Schematicannon prints no fluids: ").append(String.join(", ", pour))
                    .append(" (inside a tunnel by taking out one block over it, then putting it back).");
            notes.forEach(n -> s.append(' ').append(n));
            return new Airships.Layout(out, x1 - x0 + 1, y1 - y0 + 1, z1 - z0 + 1, Map.of(), s.toString(), wiring);
        }

        /** The block turned half round; a basin doesn't turn its spout by itself. */
        private static BlockState turned(BlockState s) {
            BlockState to = s.rotate(Rotation.CLOCKWISE_180);
            for (var facing : List.of(BlockStateProperties.FACING, BlockStateProperties.HORIZONTAL_FACING, BlockStateProperties.FACING_HOPPER))
                if (s.hasProperty(facing) && s.getValue(facing).getAxis().isHorizontal()) to = to.setValue(facing, s.getValue(facing).getOpposite());
            return to;
        }

        private BlockPos turned(BlockPos p, int x0, int y0, int z0, int x1, int z1) {
            return turn ? new BlockPos(x1 - p.getX(), p.getY() - y0, z1 - p.getZ()) : p.offset(-x0, -y0, -z0);
        }
    }

    // ---------- the twin tunnel ----------

    /**
     * One store in, two belts through two kinds of air side by side, one store out: each belt's funnel takes only what its
     * own air treats, so a mixed store sorts itself.
     */
    private static Hall twin(Spec spec, List<String> problems) {
        List<Station> airs = spec.stations().isEmpty() ? List.of(Station.of("blast", 0), Station.of("smoke", 0)) : spec.stations();
        if (airs.size() != 2 || !airs.stream().allMatch(s -> AIR.containsKey(s.does()))) {
            problems.add("smelt_and_cook takes no stations, or exactly two of wash, blast, smoke and haunt, one for each belt");
            return null;
        }
        Hall h = new Hall(spec.style());
        String wall = h.s("chimney"), casing = h.s("casing"), stairs = h.s("chimney_stairs");
        final int x = 2, high = 6, top = 17;
        h.back = 8;
        h.twoDoors = true;
        h.x = 16;
        // Gears: the fast rail at the back, a small cog, an idler and a large one turning both belts at -16.
        h.b("cogwheel[axis=z]", x - 1, 2, 6, x - 1, 3, 6);
        h.b("large_cogwheel[axis=z]", x, 1, 6);
        h.b("shaft[axis=z]", x, 1, 4);
        h.chain(x + 2, 2, x + 2, 3, 6);
        for (int z = 3; z <= 5; z += 2) h.belt(x, x + 11, 1, z);
        // The stores stand between the belts.
        for (int i : new int[] {x + 1, x + 11}) {
            String shape = i == x + 1 ? "pushing" : "pulling";
            h.b(casing, i, 1, 4);
            h.b(STORE, i, 2, 4);
            h.b("brass_belt_funnel[facing=north,shape=" + shape + "]", i, 2, 3);
            h.b("brass_belt_funnel[facing=south,shape=" + shape + "]", i, 2, 5);
        }
        h.ports.put("goes in", new BlockPos(x + 1, 2, 4));
        h.ports.put("comes out", new BlockPos(x + 11, 2, 4));
        int g = x + 2, a = g + 1, b = g + 8;
        h.b("gearbox[axis=y]", g, 2, 3, g, 2, 5);
        h.b(wall, a, 1, 2, b, high, 2);
        h.b(wall, a, 1, 6, b, high, 6);
        h.b(wall, a, 1, 4, b, 2, 4);
        h.b(wall, a, 3, 3, b, high, 5);
        for (int k = 0; k < 2; k++) {
            Station s = airs.get(k);
            int z = 3 + 2 * k;
            h.b(casing, b, 2, z);
            h.filter(x + 1, 2, z, s.takes().isEmpty() ? TREATS.get(s.does()) : String.join(" ", s.takes()), s.amount() > 0 ? Math.min(16, s.amount()) : 16);
            h.b("encased_fan[facing=east]", a, 2, z);
            h.b(AIR.get(s.does()), a + 1, 2, z);
            h.b(h.s("grate"), a + 2, 2, z);
        }
        h.b("air", a + 3, 3, 3, b - 1, high - 1, 5);
        h.b(h.s("glass"), a + 3, 2, 2, b - 1, 3, 2);
        for (int z = 3; z <= 5; z += 2) {
            h.casing(a, z);
            h.casing(b, z);
        }
        h.closed(spec.roof());
        h.stack(a + 4, top, 2, 6, 3, 5, 2);
        h.chain(0, 3, 4, 3, 7);
        h.drive(spec.drive(), 0, 2 * STRESS.get("blast"));
        h.about = "A Create hall in " + spec.style() + " style with one store in and one out: one belt takes what it can "
                + airs.get(0).does() + ", the other what it can " + airs.get(1).does() + ", about 400 items a minute each, and what neither "
                + "can treat stays in the first store.";
        return h;
    }

    // ---------- the precision mechanism works ----------

    /** Two stores with a belt each way between them: every trip passes three deployers, so five loops are five trips. */
    private static Hall shuttle(Spec spec) {
        Hall h = new Hall(spec.style());
        String casing = h.s("casing"), half = "create:incomplete_precision_mechanism";
        List<String> parts = List.of("create:cogwheel", "create:large_cogwheel", "minecraft:iron_nugget");
        h.back = 8;
        h.twoDoors = true;
        h.eaves = 7;
        h.x = 16;
        // The belt out runs off an idler and a large cog, the belt back straight off a large cog, so they run opposite ways.
        h.b("cogwheel[axis=z]", 1, 2, 6, 1, 3, 6);
        h.b("large_cogwheel[axis=z]", 2, 1, 6);
        h.b("shaft[axis=z]", 2, 1, 4, 2, 1, 5);
        h.chain(0, 3, 12, 3, 7);
        h.b("cogwheel[axis=z]", 12, 3, 6);
        h.b("large_cogwheel[axis=z]", 13, 2, 6);
        h.chain(13, 1, 13, 2, 7);
        h.b("shaft[axis=z]", 13, 1, 6);
        h.belt(2, 12, 1, 3);
        h.belt(13, 3, 1, 5);
        for (int i : new int[] {3, 12}) {
            h.b(casing, i, 1, 4);
            h.b(STORE, i, 2, 4);
        }
        h.ports.put("takes the golden sheets", new BlockPos(3, 2, 4));
        h.b("brass_belt_funnel[facing=north,shape=pushing]", 3, 2, 3);
        h.b("brass_belt_funnel[facing=south,shape=pulling]", 3, 2, 5);
        h.b("brass_belt_funnel[facing=north,shape=pulling]", 12, 2, 3);
        h.b("brass_belt_funnel[facing=south,shape=pushing]", 12, 2, 5);
        h.filter(3, 2, 3, "create:golden_sheet " + half, 1);
        h.filter(12, 2, 5, "create:golden_sheet " + half, 1);
        // Finished ones leave the belt out just before the far store.
        h.b("brass_belt_funnel[facing=south,shape=pulling]", 11, 2, 3);
        h.filter(11, 2, 3, "!" + half, 64);
        h.b(casing, 11, 1, 2);
        h.b(STORE, 11, 2, 2);
        h.ports.put("gets the finished mechanisms and the scrap", new BlockPos(11, 2, 2));
        for (int i = 0; i < 3; i++) {
            int x = 5 + 2 * i;
            h.b("shaft[axis=z]", x, 3, 4);
            h.b("shaft[axis=z]", x, 3, 6);
            for (int z = 3; z <= 5; z += 2) {
                String part = parts.get(z == 3 ? i : 2 - i);
                h.b("deployer[facing=down,axis_along_first=false]", x, 3, z);
                h.b("minecraft:hopper[facing=down]", x, 4, z);
                h.b(STORE, x, 5, z);
                h.ports.put("feeds a Deployer with " + part + (z == 3 ? " on the way out" : " on the way back"), new BlockPos(x, 5, z));
            }
        }
        // A gallery to fill the part stores from.
        h.b("minecraft:" + (h.s("beam").endsWith("spruce_log") ? "spruce" : "dark_oak") + "_slab[type=top]", 1, 3, 1, 14, 3, 2);
        h.b("minecraft:ladder[facing=east]", 0, 1, 1, 0, 3, 1);
        h.closed(spec.roof());
        h.drive(spec.drive(), 0, 6 * 128);
        h.about = "A precision mechanism works in " + spec.style() + " style: golden sheets shuttle between two stores past six "
                + "Deployers until they are done, about 4 mechanisms a minute with 16 sheets going round.";
        return h;
    }

    // ---------- the glasshouse ----------

    private static final int C = 8;

    /** Whether the cell is inside an octagon of radius {@code r} round the middle. */
    private static boolean octagon(int dx, int dz, int r) {
        return Math.abs(dx) <= r && Math.abs(dz) <= r && Math.abs(dx) + Math.abs(dz) <= Math.round(r * 1.45);
    }

    /** Whether the cell is on the octagon's rim. */
    private static boolean rim(int dx, int dz, int r) {
        return octagon(dx, dz, r) && !(octagon(dx + 1, dz, r) && octagon(dx - 1, dz, r) && octagon(dx, dz + 1, r) && octagon(dx, dz - 1, r));
    }

    /** The way to the middle, which a stair on the rim faces. */
    private static String inward(int dx, int dz) {
        return Math.abs(dx) >= Math.abs(dz) ? dx > 0 ? "west" : "east" : dz > 0 ? "north" : "south";
    }

    /** A round glasshouse with a harvester arm turning over the crops, emptied through a Portable Storage Interface. */
    private static Hall glasshouse(Spec spec) {
        String crop = spec.design().substring("glasshouse_".length());
        Hall h = new Hall(spec.style());
        String trim = h.s("trim"), wall = h.s("wall"), glass = h.s("glass"), stairs = h.s("roof_stairs");
        for (int dx = -C; dx <= C; dx++)
            for (int dz = -C; dz <= C; dz++) { // foundation, path and field
                int x = C + dx, z = C + dz;
                if (octagon(dx, dz, 8)) h.b(trim, x, 0, z);
                if (!octagon(dx, dz, 7)) continue;
                if (dx == 0 && dz == 0) h.b("minecraft:water", x, 1, z);
                else if (dx * dx + dz * dz <= 20) {
                    h.b("minecraft:farmland[moisture=7]", x, 1, z);
                    h.b("minecraft:" + crop + "[age=" + (crop.equals("beetroots") ? 3 : 7) + "]", x, 2, z);
                } else h.b((dx + dz) % 2 != 0 ? h.s("floor") : h.s("floor2"), x, 1, z);
            }
        for (int dx = -C; dx <= C; dx++)
            for (int dz = -C; dz <= C; dz++) {
                int x = C + dx, z = C + dz;
                if (rim(dx, dz, 8)) h.b(h.s("trim_stairs") + "[facing=" + inward(dx, dz) + "]", x, 0, z);
                if (!rim(dx, dz, 7)) continue;
                boolean post = Math.abs(dx) == 7 && Math.abs(dz) == 3 || Math.abs(dx) == 3 && Math.abs(dz) == 7;
                h.b(trim, x, 1, z);
                h.b(wall, x, 2, z);
                h.b(post ? wall : glass, x, 3, z, x, 5, z);
                h.b(trim, x, 6, z);
            }
        for (int k = 0; k < 4; k++) // the dome, with ribs
            for (int r = 6 - k, dx = -r; dx <= r; dx++)
                for (int dz = -r; dz <= r; dz++) {
                    if (!octagon(dx, dz, r) || octagon(dx, dz, r - 1) && !rim(dx, dz, r)) continue;
                    boolean rib = dx == 0 || dz == 0 || Math.abs(dx) == Math.abs(dz) || k == 0;
                    h.b(rib ? stairs + "[facing=" + inward(dx, dz) + "]" : glass, C + dx, 7 + k, C + dz);
                }
        for (int dx = -4; dx <= 4; dx++) // the cupola over the arm holds the engine
            for (int dz = -4; dz <= 4; dz++) {
                int x = C + dx, z = C + dz;
                if (octagon(dx, dz, 3)) h.b(trim, x, 11, z);
                if (rim(dx, dz, 3)) {
                    h.b(dx == 0 || dz == 0 ? h.s("window") : wall, x, 12, z, x, 13, z);
                    h.b(trim, x, 14, z);
                }
            }
        for (int k = 0; k < 4; k++)
            for (int r = 4 - k, dx = -r; dx <= r; dx++)
                for (int dz = -r; dz <= r; dz++) {
                    if (rim(dx, dz, r)) h.keep(stairs + "[facing=" + inward(dx, dz) + "]", C + dx, 14 + k, C + dz);
                    else if (k > 0 && octagon(dx, dz, r) && !octagon(dx, dz, r - 1)) h.b(trim, C + dx, 14 + k, C + dz);
                }
        h.b(trim, C, 18, C);
        h.b(h.s("trim_wall"), C, 19, C);
        h.b("minecraft:lightning_rod[facing=up]", C, 20, C);
        h.b("large_cogwheel[axis=y]", C, 12, C);
        h.b("cogwheel[axis=y]", C + 1, 12, C + 1);
        h.b("gearbox[axis=x]", C + 1, 13, C + 1);
        h.b(ENGINE, C + 1, 13, C + 2);
        h.b("shaft[axis=y]", C, 4, C, C, 11, C);
        // The arm: each side's harvesters face the way that side moves, which is the only way they cut.
        h.b("mechanical_bearing[facing=down]", C, 3, C);
        h.b("linear_chassis[axis=x,sticky_top=true,sticky_bottom=true]", C - 4, 2, C, C + 4, 2, C);
        for (int i = 1; i <= 4; i++) {
            h.b("mechanical_harvester[facing=north]", C + i, 2, C - 1);
            h.b("mechanical_harvester[facing=south]", C - i, 2, C + 1);
        }
        h.b(STORE, C + 5, 2, C);
        h.b("portable_storage_interface[facing=east]", C + 6, 2, C);
        CompoundTag reach = new CompoundTag();
        reach.putInt("ScrollValue", 3);
        for (int i = -4; i <= 4; i++) h.settings.add(Wiring.data(new BlockPos(C + i, 2, C), reach));
        // The still interface stands one free block from where the arm's passes, in a small porch.
        h.b("air", C + 7, 2, C);
        h.b(trim, C + 7, 1, C);
        h.b("portable_storage_interface[facing=west]", C + 8, 2, C);
        h.b("minecraft:hopper[facing=east]", C + 8, 1, C);
        h.b(STORE, C + 9, 1, C);
        h.ports.put("gets the harvest", new BlockPos(C + 9, 1, C));
        for (int o = -1; o <= 1; o += 2) {
            h.b(trim, C + 8, 0, C + o, C + 9, 0, C + o);
            h.b(trim, C + 8, 1, C + o, C + 9, 1, C + o);
            h.b(wall, C + 8, 2, C + o);
        }
        h.b(trim, C + 8, 0, C, C + 9, 0, C);
        h.b(stairs + "[facing=west]", C + 8, 3, C - 1, C + 8, 3, C + 1);
        for (int y = 2; y <= 3; y++) h.b(h.s("door") + "[facing=north,half=" + (y == 2 ? "lower" : "upper") + ",hinge=left]", C, y, C + 7);
        for (int o = -1; o <= 1; o += 2) h.b(trim, C + o, 2, C + 7, C + o, 3, C + 7);
        h.b(trim, C - 1, 4, C + 7, C + 1, 4, C + 7);
        h.b(h.s("trim_stairs") + "[facing=north]", C, 1, C + 8);
        h.b(trim, C, 1, C + 7);
        h.about = "A round glasshouse in " + spec.style() + " style: a harvester arm turns over " + crop + ", replants them and "
                + "empties itself into a barrel outside through two Portable Storage Interfaces.";
        h.notes.add("Till and plant the field once the arm has started: farmland under its blocks turns to dirt while they stand still.");
        h.turn = false; // its door is on the south side already
        return h;
    }

    // ---------- styles ----------

    /** A style's blocks by what they do in the building. */
    private static Map<String, String> style(String name) {
        Map<String, String> s = new HashMap<>(Map.of("floor", "create:cut_andesite", "floor2", "create:polished_cut_andesite",
                "casing", "create:andesite_casing", "grate", "create:andesite_bars", "glass", "create:framed_glass",
                "lamp", "minecraft:lantern[hanging=true]", "beam", "minecraft:stripped_dark_oak_log", "door", "minecraft:dark_oak_door"));
        switch (name) {
            case "mill" -> { // timber frame, white daub, dark roof
                set(s, "wall", "minecraft:calcite", "create:cut_calcite");
                set(s, "trim", "minecraft:cobblestone", "minecraft:cobblestone");
                set(s, "chimney", "minecraft:stone_bricks", "minecraft:stone_brick");
                set(s, "roof", "", "minecraft:dark_oak");
                s.putAll(Map.of("post", "minecraft:stripped_spruce_log[axis=y]", "beam", "minecraft:stripped_spruce_log",
                        "window", "create:spruce_window_pane", "door", "minecraft:spruce_door",
                        "floor", "minecraft:spruce_planks", "floor2", "minecraft:spruce_planks"));
            }
            case "brassworks" -> { // dark deepslate and brass
                set(s, "wall", "minecraft:deepslate_bricks", "minecraft:deepslate_brick");
                set(s, "trim", "minecraft:polished_blackstone_bricks", "minecraft:polished_blackstone_brick");
                set(s, "chimney", "minecraft:deepslate_bricks", "minecraft:deepslate_brick");
                set(s, "roof", "", "create:waxed_copper_tile");
                s.putAll(Map.of("post", "create:brass_casing", "window", "create:ornate_iron_window_pane", "casing", "create:brass_casing"));
            }
            default -> { // foundry: red brick, black iron windows, green copper roof
                set(s, "wall", "minecraft:bricks", "minecraft:brick");
                set(s, "trim", "create:cut_andesite_bricks", "create:cut_andesite_brick");
                set(s, "chimney", "minecraft:bricks", "minecraft:brick");
                set(s, "roof", "", "create:waxed_oxidized_copper_shingle");
                s.putAll(Map.of("post", "minecraft:bricks", "window", "create:industrial_iron_window_pane"));
            }
        }
        return s;
    }

    /** A block with its stairs, slab and wall. */
    private static void set(Map<String, String> s, String key, String block, String family) {
        s.put(key, block);
        s.put(key + "_stairs", family + "_stairs");
        s.put(key + "_slab", family + "_slab");
        s.put(key + "_wall", family + "_wall");
    }
}
