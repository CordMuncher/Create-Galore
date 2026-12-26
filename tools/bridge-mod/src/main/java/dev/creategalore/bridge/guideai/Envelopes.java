package dev.creategalore.bridge.guideai;

import com.google.gson.JsonObject;
import com.simibubi.create.content.kinetics.base.IRotate;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.createmod.catnip.levelWrappers.SchematicLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.FluidState;

/**
 * A balloon made to measure for whatever hangs under it: the prefab {@code airship/parts/envelope}. The book draws a gondola
 * (or changes one of the finished airships), puts a helm and an engine room in it, and this adds the rest the way the flown
 * designs have it: a hull of rings, the drive and steering lines inside it, one big fan on a Swivel Bearing under the swept-up
 * tail that both pushes and steers, the burners, fins and chains. A hull can't be a fixed part, because it has to hang level
 * over its own gondola: ring lengths and the place along the keel are tried by the same sums the vehicle check uses, and
 * the levelest ship with the least cloth is kept. The burners' highest setting is worked out so the lift lever's top notch
 * stops at the wished height and every notch below it is a useful one.
 */
final class Envelopes {
    /** Weight per mass, balloon lift per m3, Sable's damping, cloth's drag, air one burner fills. */
    private static final double G = 11, LIFT = 16.5, DAMP = 0.09, CLOTH_DRAG = 0.33, FILL = 500;
    /** Candidates worked out in full after the quick sums, a round at a time: each round corrects the quick sums by what it found. */
    private static final int ROUNDS = 4, FINALISTS = 8;

    private Envelopes() {
    }

    /** The ship with its new balloon, how far everything moved to make room for it, and what the book is told. */
    record Fitted(Map<BlockPos, BlockState> cells, Map<BlockPos, JsonObject> wiring, Map<BlockPos, Float> speeds, List<int[]> glue,
                  BlockPos shift, String summary) {
    }

    /** What the book asked for: colours, the height the lift lever's top notch stops at, the layer the belly sits in (0: just above). */
    private record Wish(String body, String ends, String stripe, int ceiling, int belly) {
    }

    // ---------- the hull ----------

    /** One ring of the hull: how wide its hollow is, how many blocks long, how far its middle sits above the hull's. */
    private record Ring(int wide, int length, int up) {
    }

    /** A hull in its own frame (x 0 on the keel, y 0 at its middle, first ring at z 1): its hollow, and the cloth round it. */
    private record Hull(List<Ring> rings, int wide, int length, int w0, int w1, Set<BlockPos> air, Set<BlockPos> skin, double airY, double airZ,
                        double skinY, double skinZ) {
        private static final Map<List<Ring>, Hull> MADE = new ConcurrentHashMap<>();

        static Hull of(List<Ring> rings) {
            return MADE.computeIfAbsent(rings, Hull::make);
        }

        private static Hull make(List<Ring> rings) {
            Set<BlockPos> air = new HashSet<>(), skin = new HashSet<>();
            int z = 1, wide = 0, w0 = 0, w1 = 0;
            for (Ring r : rings) wide = Math.max(wide, r.wide());
            for (Ring r : rings) {
                if (r.wide() == wide) {
                    w0 = z;
                    w1 = z + r.length() - 1;
                }
                double reach = r.wide() / 2.0;
                for (int i = 0; i < r.length(); i++, z++)
                    for (int x = -r.wide() / 2; x <= r.wide() / 2; x++)
                        for (int y = -r.wide() / 2; y <= r.wide() / 2; y++)
                            if (x * x + y * y <= reach * reach) air.add(new BlockPos(x, y + r.up(), z));
            }
            for (BlockPos p : air) for (Direction d : Direction.values()) if (!air.contains(p.relative(d))) skin.add(p.relative(d));
            return new Hull(rings, wide, z - 1, w0, w1, air, skin, mean(air, false), mean(air, true), mean(skin, false), mean(skin, true));
        }

        private static double mean(Collection<BlockPos> cells, boolean z) {
            double s = 0;
            for (BlockPos p : cells) s += (z ? p.getZ() : p.getY()) + 0.5;
            return s / cells.size();
        }

        /** How far above the hull's middle the drive line runs: where the tail sweeps up to. */
        int drive() {
            return rings.get(rings.size() - 1).up();
        }

        int radius() {
            return wide / 2;
        }
    }

    /** The hulls to try for a width: a pointed bow, one long middle, a tail swept up to the drive line. */
    private static List<List<Ring>> shapes(int wide) {
        List<List<Ring>> out = new ArrayList<>();
        for (int a = 1; a <= 2; a++) for (int b = 1; b <= 3; b++) for (int e = 1; e <= (wide == 7 ? 2 : 4); e++) {
            if (wide == 7) for (int c = 4; c <= 13; c++)
                out.add(List.of(r(1, 1, 0), r(3, a, 0), r(5, b, 0), r(7, c, 0), r(5, e, 1), r(3, 1, 2), r(1, 2, 2)));
            else if (wide == 9) for (int c = 2; c <= 4; c++) for (int d = 5; d <= 17; d += 2)
                out.add(List.of(r(1, 1, 0), r(3, a, 0), r(5, b, 0), r(7, c, 0), r(9, d, 0), r(7, e, 1), r(5, 2, 2), r(3, 1, 3), r(1, 2, 3)));
            else for (int d = 7; d <= 19; d += 2)
                out.add(List.of(r(1, 1, 0), r(3, a, 0), r(5, 1, 0), r(7, b, 0), r(9, 2, 0), r(11, d, 0), r(9, e, 1), r(7, 2, 2), r(5, 2, 3),
                        r(3, 1, 4), r(1, 2, 4)));
        }
        return out;
    }

    private static Ring r(int wide, int length, int up) {
        return new Ring(wide, length, up);
    }

    // ---------- the gondola ----------

    /** What hangs under the balloon, and where its two shafts come up: the engines' and, one column beside it, the wheel's. */
    private record Gondola(Map<BlockPos, BlockState> cells, BlockPos wheel, BlockPos power, BlockPos steer, int belly, int reach, double mass, double mx,
                           double my, double mz) {
        int side() {
            return steer.getX() - power.getX();
        }
    }

    /** A hull over a gondola: the cell of the hull's own z 0, the aft burner's z, and by the quick sums where its air's middle is from the weight's. */
    private record Place(Hull hull, int z0, int burner, int burners, double along, double above) {
        /** Degrees off level, and a little for every block of cloth; {@code off} is what the quick sums are wrong by along the keel. */
        double score(double off) {
            return Math.abs(Math.toDegrees(Math.atan2(along + off, above))) + hull.skin().size() / 200.0;
        }
    }

    /** The finished cells, with what the settings go on. */
    private record Built(Place place, Map<BlockPos, BlockState> cells, List<BlockPos> burners, List<BlockPos> burnerLinks, BlockPos bearing,
                         Set<BlockPos> swung, Set<BlockPos> blades, Numbers numbers) {
    }

    /** By the vehicle check's sums: mass, the air's middle from the weight's (along, across, above), air and cloth. */
    private record Numbers(double mass, double along, double across, double above, int air, int cloth) {
        /** Bow down, degrees. */
        double pitch() {
            return Math.toDegrees(Math.atan2(along, above));
        }

        double list() {
            return Math.toDegrees(Math.atan2(across, above));
        }
    }

    /** Whether this entry of build_model's prefabs asks for a balloon made to measure. */
    static boolean is(JsonObject prefab) {
        Designs.Entry e = Designs.find(GuideText.string(prefab, "name"));
        return e != null && e.id().equals("airship/parts/envelope");
    }

    /** Makes the balloon for what {@code cells} holds, in place of any it has; null with why in {@code problems}. */
    static Fitted fit(Map<BlockPos, BlockState> cells, Map<BlockPos, JsonObject> wiring, Map<BlockPos, Float> speeds, JsonObject prefab,
                      boolean open, ServerLevel level, List<String> problems) {
        Map<BlockPos, BlockState> hung = new HashMap<>(cells);
        Wish wish = wish(GuideText.string(prefab, "paint"), Diagrams.intOr(prefab, "y", 0), open, cells, problems);
        if (wish == null) return null;
        int y0 = strip(hung, wish.belly());
        Gondola g = gondola(hung, y0, speeds, level, problems);
        if (g == null) return null;
        Built best = search(g, wish, level, problems);
        if (best == null) return null;
        return finish(g, best, wish, wiring, speeds, level);
    }

    private static Wish wish(String paint, int belly, boolean open, Map<BlockPos, BlockState> cells, List<String> problems) {
        // The colours it has now, front to back, unless others are asked for.
        Map<String, Integer> dyes = new HashMap<>();
        String nose = null;
        int front = Integer.MAX_VALUE;
        for (Map.Entry<BlockPos, BlockState> e : cells.entrySet()) {
            String id = id(e.getValue());
            if (!id.startsWith("aeronautics:") || !id.endsWith("_envelope")) continue;
            String dye = id.substring("aeronautics:".length(), id.length() - "_envelope".length());
            dyes.merge(dye, 1, Integer::sum);
            if (e.getKey().getZ() < front) {
                front = e.getKey().getZ();
                nose = dye;
            }
        }
        List<String> most = dyes.keySet().stream().sorted(Comparator.comparingInt((String d) -> -dyes.get(d))).toList();
        String body = most.isEmpty() ? "white" : most.get(0), ends = nose != null && !nose.equals(body) ? nose : null, stripe = null;
        for (String d : most) if (stripe == null && !d.equals(body) && !d.equals(ends)) stripe = d;
        int ceiling = open ? 190 : 250;
        boolean bodyAsked = false;
        for (String part : paint.toLowerCase(Locale.ROOT).split("[,;]")) {
            if (part.isBlank()) continue;
            String[] kv = part.split("=", 2);
            String k = kv[0].strip(), v = kv.length < 2 ? "" : kv[1].strip().replace(' ', '_').replace("grey", "gray");
            if (k.equals("ceiling") || k.equals("top")) {
                try {
                    ceiling = Integer.parseInt(v);
                } catch (NumberFormatException e) {
                    ceiling = 0;
                }
                if (ceiling < 90 || ceiling > 270) {
                    problems.add("envelope: ceiling must be y 90 to 270");
                    return null;
                }
                continue;
            }
            if (!Airships.COLOURS.contains(v)) {
                problems.add("envelope: paint is body, ends and stripe, each a dye, and ceiling, a height ('" + part.strip() + "' isn't)");
                return null;
            }
            switch (k) {
                case "body", "main" -> {
                    body = v;
                    bodyAsked = true;
                }
                case "ends", "trim" -> ends = v;
                case "stripe", "accent" -> stripe = v;
                default -> {
                    problems.add("envelope: paint is body, ends, stripe and ceiling ('" + k + "' isn't)");
                    return null;
                }
            }
        }
        if (ends == null || bodyAsked && ends.equals(body)) ends = Airships.TRIM.getOrDefault(body, "red");
        if (stripe == null) stripe = ends;
        return new Wish(body, ends, stripe, ceiling, belly);
    }

    /** Takes the balloon it has off (cloth, lines, tail, burners, fins, chains); the layer the new one's belly goes in. */
    private static int strip(Map<BlockPos, BlockState> cells, int asked) {
        int belly = Integer.MAX_VALUE, top = 0;
        for (Map.Entry<BlockPos, BlockState> e : cells.entrySet()) if (cloth(e.getValue())) belly = Math.min(belly, e.getKey().getY());
        boolean had = belly != Integer.MAX_VALUE;
        // The fan and what swings it, wherever they hang.
        Set<BlockPos> gone = new HashSet<>();
        for (Map.Entry<BlockPos, BlockState> e : cells.entrySet()) {
            String id = id(e.getValue());
            BlockPos p = e.getKey();
            // The belly's own layer may hold the gondola's roof and the top of its engine room, which stay.
            if (had && (p.getY() > belly || p.getY() == belly && cloth(e.getValue())) || id.equals("simulated:swivel_bearing") || id.equals("aeronautics:adjustable_burner")) gone.add(p);
            if (id.equals("aeronautics:adjustable_burner"))
                for (Direction d : Direction.values()) if (id(cells.get(p.relative(d))).equals("create:redstone_link")) gone.add(p.relative(d));
            if (id.equals("aeronautics:propeller_bearing")) {
                gone.add(p);
                gone.addAll(blades(cells, p));
            }
        }
        // Chains that held it up.
        if (had) for (BlockPos p : List.copyOf(cells.keySet()))
            if (p.getY() == belly - 1 || p.getY() == belly) for (BlockPos q = p; id(cells.get(q)).equals("minecraft:chain"); q = q.below()) gone.add(q);
        gone.forEach(cells::remove);
        if (asked > 0) return asked;
        if (had) return belly;
        BlockPos wheel = null;
        for (Map.Entry<BlockPos, BlockState> e : cells.entrySet()) {
            top = Math.max(top, e.getKey().getY());
            if (id(e.getValue()).equals("simulated:steering_wheel")) wheel = e.getKey();
        }
        // Room for a head over the helm of an open boat.
        return Math.max(top + 1, wheel == null ? 0 : wheel.getY() + 4);
    }

    /** A propeller's hub and the sails joined to it, all in the plane it turns in. */
    private static Set<BlockPos> blades(Map<BlockPos, BlockState> cells, BlockPos bearing) {
        Direction f = cells.get(bearing).getValue(BlockStateProperties.FACING);
        BlockPos hub = bearing.relative(f);
        Set<BlockPos> out = new HashSet<>();
        ArrayDeque<BlockPos> todo = new ArrayDeque<>(List.of(hub));
        while (!todo.isEmpty()) {
            BlockPos p = todo.poll();
            BlockState s = cells.get(p);
            if (s == null || !p.equals(hub) && !id(s).contains("sail") && !id(s).endsWith("_wool") || !out.add(p)) continue;
            for (Direction d : Direction.values()) if (d.getAxis() != f.getAxis()) todo.add(p.relative(d));
        }
        return out;
    }

    private static Gondola gondola(Map<BlockPos, BlockState> cells, int belly, Map<BlockPos, Float> speeds, ServerLevel level,
                                   List<String> problems) {
        BlockPos wheel = null;
        List<BlockPos> engines = new ArrayList<>();
        for (Map.Entry<BlockPos, BlockState> e : cells.entrySet()) {
            String id = id(e.getValue());
            if (id.equals("simulated:steering_wheel")) wheel = e.getKey();
            if (id.endsWith("_engine") || id.endsWith("_motor")) engines.add(e.getKey());
        }
        if (wheel == null) problems.add("envelope: the gondola needs a helm (prefab airship/parts/helm)");
        if (engines.isEmpty()) problems.add("envelope: the gondola needs an engine room (prefab airship/parts/engine-room-3 or cog-train)");
        if (wheel == null || engines.isEmpty()) return null;
        SchematicLevel world = new SchematicLevel(level);
        cells.forEach((p, s) -> world.setBlock(p, s, 0));
        BlockPos power = null;
        for (BlockPos e : engines) {
            BlockPos up = shaftUp(cells, world, BuildCheck.network(cells, level, e), wheel);
            if (up != null && (power == null || up.getY() > power.getY())) power = up;
        }
        if (power == null) {
            problems.add("envelope: no shaft comes up from the engines (airship/parts/engine-room-3 has one)");
            return null;
        }
        Set<BlockPos> line = BuildCheck.network(cells, level, wheel);
        BlockPos steer = shaftUp(cells, world, line, wheel);
        if (steer == null) steer = steering(cells, world, line, wheel, power, engines, belly);
        if (steer == null || Math.abs(steer.getX() - power.getX()) != 1) {
            problems.add("envelope: the engines' shaft comes up at " + at(power) + (steer == null ? ", and the wheel's line finds no way up: it needs "
                    + "airship/parts/helm in the floor at the engine room's x, a floor without machines from there on, and a free column behind the "
                    + "engine room or ahead of it" : " and the wheel's at " + at(steer) + "; the wheel's must come up one block to the left or right of "
                    + "the engines' (airship/parts/helm and engine-room-3 meet when both have the same x)"));
            return null;
        }
        double m = 0, mx = 0, my = 0, mz = 0;
        for (Map.Entry<BlockPos, BlockState> e : cells.entrySet()) {
            double w = mass(e.getValue());
            m += w;
            mx += w * (e.getKey().getX() + 0.5);
            my += w * (e.getKey().getY() + 0.5);
            mz += w * (e.getKey().getZ() + 0.5);
        }
        return new Gondola(cells, wheel, power, steer, belly, reach(cells, engines, power, speeds, level), m, mx / m, my / m, mz / m);
    }

    /** How long the fan's blades can be, by the power there is: a sail takes 2 SU per RPM, a Portable Engine gives 2048. */
    private static int reach(Map<BlockPos, BlockState> cells, List<BlockPos> engines, BlockPos power, Map<BlockPos, Float> speeds, ServerLevel level) {
        for (BlockPos p : engines) if (!id(cells.get(p)).endsWith("_portable_engine")) return 4;
        double rpm = Math.abs(BuildCheck.rpm(cells, level, new ArrayList<>(), speeds).getOrDefault(power, 0f)), sails = engines.size() * 1024 / Math.max(1, rpm);
        return sails >= 20 ? 4 : sails >= 16 ? 3 : 2;
    }

    /**
     * Leads the wheel's line on from the helm through the floor and up beside the engines' column: behind the engine room if
     * it can, else just ahead of it. The top cell it built, or null when there is no way.
     */
    private static BlockPos steering(Map<BlockPos, BlockState> cells, SchematicLevel world, Set<BlockPos> line, BlockPos wheel, BlockPos power,
                                     List<BlockPos> engines, int belly) {
        BlockPos from = null;
        for (BlockPos p : line) {
            BlockState s = cells.get(p);
            if (Math.abs(p.getX() - power.getX()) == 1 && !p.equals(wheel) && s.getBlock() instanceof IRotate r
                    && r.hasShaftTowards(world, p, s, Direction.SOUTH) && r.hasShaftTowards(world, p, s, Direction.NORTH)) from = p;
        }
        if (from == null) return null;
        List<Integer> tries = new ArrayList<>(List.of(power.getZ() + 1, power.getZ() + 2, power.getZ() + 3));
        int front = engines.stream().mapToInt(BlockPos::getZ).min().orElse(power.getZ());
        for (int z = front - 1; z > from.getZ() + 1; z--) tries.add(z);
        for (int z : tries) {
            if (Math.abs(z - from.getZ()) < 2) continue;
            int step = z > from.getZ() ? 1 : -1;
            boolean free = true;
            for (int q = from.getZ() + step; q != z + step && free; q += step) free = passes(cells.get(from.offset(0, 0, q - from.getZ())));
            for (int y = from.getY() + 1; y < belly && free; y++) {
                BlockState s = cells.get(new BlockPos(from.getX(), y, z));
                // Through a roof, not through what stands in the room.
                free = s == null || y > wheel.getY() + 1 && passes(s);
            }
            if (!free) continue;
            for (int q = from.getZ() + step; q != z; q += step) shaft(cells, from.offset(0, 0, q - from.getZ()), "z");
            cells.put(new BlockPos(from.getX(), from.getY(), z), state("create:gearbox[axis=x]"));
            up(cells, from.getX(), z, from.getY() + 1, wheel.getY() + 1);
            return new BlockPos(from.getX(), wheel.getY() + 1, z);
        }
        return null;
    }

    /** Whether a shaft can take this cell: nothing there, or plain floor or roof. */
    private static boolean passes(BlockState s) {
        if (s == null) return true;
        String id = id(s);
        return !s.hasBlockEntity() && (id.endsWith("_planks") || id.endsWith("_slab") || id.endsWith("_stairs") || id.endsWith("_log") || id.endsWith("_wood")
                || id.endsWith("_wool") || id.endsWith("_concrete") || id.endsWith("_casing"));
    }

    /** The highest cell of a line whose shaft ends open at the top: where the line can go on up. */
    private static BlockPos shaftUp(Map<BlockPos, BlockState> cells, SchematicLevel world, Set<BlockPos> line, BlockPos wheel) {
        BlockPos best = null;
        for (BlockPos p : line) {
            BlockState s = cells.get(p);
            String id = id(s);
            // An Analog Transmission's own shaft is the side the throttle doesn't slow.
            if (p.equals(wheel) || line.contains(p.above()) || id.equals("simulated:analog_transmission") || id.endsWith("_engine")
                    || !(s.getBlock() instanceof IRotate r) || !r.hasShaftTowards(world, p, s, Direction.UP)) continue;
            if (best == null || p.getY() > best.getY()) best = p;
        }
        return best;
    }

    // ---------- the search ----------

    private static Built search(Gondola g, Wish wish, ServerLevel level, List<String> problems) {
        double cloth = mass(state("aeronautics:white_envelope")), metal = mass(state("create:shaft[axis=z]"));
        List<Place> places = new ArrayList<>();
        // Light ships take the small hull; a bigger one drags more than it needs.
        for (int wide : g.mass() < 130 ? new int[] {7, 9} : g.mass() < 480 ? new int[] {9, 11} : new int[] {11, 9}) {
            double fan = wide == 7 ? 34 : 38;
            for (List<Ring> rings : shapes(wide)) {
                Hull h = Hull.of(rings);
                int middle = g.belly() + h.radius() + 1, top = h.drive();
                double skin = h.skin().size() * cloth, lines = metal * (h.length() + 8), m = g.mass() + skin + lines + fan;
                double my = (g.my() * g.mass() + (h.skinY() + middle) * skin + (middle + top) * lines + (middle + top - 3) * fan) / m;
                double above = h.airY() + middle - my, need = need(m, wish.ceiling() + above);
                int burners = (int) Math.ceil(need / (0.97 * FILL));
                if (above < 0.5 || burners > 3 || need * 1.03 > h.air().size()) continue;
                // Where the hull starts: over both shafts, with the burners ahead of the engines' line.
                for (int z0 = g.power().getZ() - h.w1(); z0 <= g.power().getZ() - h.w0(); z0++) {
                    BlockPos power = new BlockPos(0, top, g.power().getZ() - z0), steer = new BlockPos(g.side(), top - 1, g.steer().getZ() - z0);
                    if (!h.air().contains(power) || !h.air().contains(steer)) continue;
                    int burner = burner(g, h, z0, burners);
                    if (burner == Integer.MIN_VALUE) continue;
                    double mz = (g.mz() * g.mass() + (h.skinZ() + z0) * skin + (z0 + h.length() / 2.0 + 4) * lines + (z0 + h.length() + 1.5) * fan) / m;
                    places.add(new Place(h, z0, burner, burners, h.airZ() + z0 - mz, above));
                }
            }
        }
        Built best = null;
        double score = 0, off = 0;
        Set<Place> tried = new HashSet<>();
        for (int round = 0; round < ROUNDS; round++) {
            double by = off, wrong = 0;
            int n = 0;
            for (Place p : places.stream().filter(p -> !tried.contains(p)).sorted(Comparator.comparingDouble(p -> p.score(by))).limit(FINALISTS).toList()) {
                tried.add(p);
                Built b = build(g, p, wish);
                if (b.numbers() == null || b.numbers().above() <= 0) continue;
                wrong += b.numbers().along() - p.along();
                n++;
                double s = Math.abs(b.numbers().pitch()) + b.numbers().cloth() / 200.0;
                if (best == null || s < score) {
                    best = b;
                    score = s;
                }
            }
            if (n > 0) off = wrong / n;
        }
        if (best == null) problems.add(String.format(Locale.ROOT, "envelope: no balloon fits over this gondola (mass %.0f, engines' shaft at %s, "
                + "wheel's at %s): a gondola of 30 to 700 mass works, with the helm toward the bow (z = 0), the engine room behind it, and a "
                + "free stretch of at least 4 blocks between their shafts or ahead of the engines'", g.mass(), at(g.power()), at(g.steer())));
        return best;
    }

    /** Air it takes to hover at y. */
    private static double need(double mass, double y) {
        return G * mass / (LIFT * VehicleCheck.pressure(y));
    }

    /** The aft burner's z: over the middle of the belly's opening, clear of both shafts and ahead of the line above; or none. */
    private static int burner(Gondola g, Hull h, int z0, int burners) {
        for (int z = g.power().getZ() - 2; z - burners >= h.w0() + z0; z--) {
            if (z + 1 > h.w1() + z0) continue;
            int s = g.steer().getZ();
            if (s < z - burners || s > z + 1) return z;
        }
        return Integer.MIN_VALUE;
    }

    // ---------- the ship ----------

    private static Built build(Gondola g, Place place, Wish wish) {
        Map<BlockPos, BlockState> c = new HashMap<>(g.cells());
        Hull h = place.hull();
        int mid = g.power().getX(), side = g.side(), middle = g.belly() + h.radius() + 1, z0 = place.z0(), top = middle + h.drive();
        int zp = g.power().getZ(), zs = g.steer().getZ(), tail = z0 + h.length();
        int bow = 0, stern = h.length();
        for (int i = 0; i < 3; i++) {
            bow += h.rings().get(i).length();
            stern -= h.rings().get(h.rings().size() - 1 - i).length();
        }
        Map<BlockPos, Integer> widest = new HashMap<>();
        for (BlockPos p : h.skin()) widest.merge(new BlockPos(0, p.getY(), p.getZ()), Math.abs(p.getX()), Math::max);
        for (BlockPos p : h.skin()) {
            int k = p.getZ(), r = h.radius(), x = Math.abs(p.getX());
            boolean end = k < bow || k > stern || p.getY() > r || p.getY() == r && x <= r / 2;
            boolean line = k == bow || k == stern || p.getY() == 0 && x == widest.get(new BlockPos(0, 0, k));
            String dye = k < bow || k > stern ? wish.ends() : line ? wish.stripe() : end ? wish.ends() : wish.body();
            // Where the engine room reaches into the belly its machines stay.
            BlockPos at = p.offset(mid, middle, z0);
            if (!c.containsKey(at) || !machine(c.get(at))) c.put(at, state("aeronautics:" + dye + "_envelope"));
        }
        // The belly's opening, and the burners on a beam across it with the links that set them.
        int belly = g.belly(), zb = place.burner();
        for (int x = -1; x <= 1; x++) for (int z = zb - place.burners(); z <= zb + 1; z++) c.remove(new BlockPos(mid + x, belly, z));
        BlockState beam = state("minecraft:" + wood(g.cells()) + "_slab[type=top]");
        List<BlockPos> burners = new ArrayList<>(), links = new ArrayList<>();
        for (int i = 0; i < place.burners(); i++) {
            BlockPos b = new BlockPos(mid, belly, zb - i);
            burners.add(b);
            links.add(b.east());
            c.put(b, state("aeronautics:adjustable_burner"));
            c.put(b.east(), state("create:redstone_link[facing=east,receiver=true]"));
            for (int x : new int[] {-2, -1, 2}) c.put(b.offset(x, 0, 0), beam);
        }
        // Power: up to the drive line, aft inside the hull, and down through the swivel to the fan.
        up(c, mid, zp, g.power().getY() + 1, top - 1);
        c.put(new BlockPos(mid, top, zp), state("create:gearbox[axis=x]"));
        aft(c, mid, top, zp + 1, tail - 1);
        c.put(new BlockPos(mid, top, tail), state("create:gearbox[axis=x]"));
        up(c, mid, tail, top - 1, top - 1);
        BlockPos swivel = new BlockPos(mid, top - 2, tail), box = swivel.below(), bearing = box.south(), hub = bearing.south();
        c.put(swivel, state("simulated:swivel_bearing[facing=down]"));
        c.put(box, state("create:gearbox[axis=x]"));
        c.put(bearing, state("aeronautics:propeller_bearing[facing=south]"));
        // Steering: the same way one cell to the side and one lower, down into the cog beside the swivel (from below it turns the wrong way).
        up(c, mid + side, zs, g.steer().getY() + 1, top - 2);
        c.put(new BlockPos(mid + side, top - 1, zs), state("create:gearbox[axis=x]"));
        aft(c, mid + side, top - 1, zs + 1, tail - 1);
        c.put(new BlockPos(mid + side, top - 1, tail), state("create:gearbox[axis=x]"));
        c.put(new BlockPos(mid + side, top - 2, tail), state("create:cogwheel[axis=y]"));
        // The fan: four blades with a swept tip each, 20 sails, 16 on a small ship, fewer for weak engines.
        Set<BlockPos> blades = new HashSet<>();
        int reach = Math.min(h.wide() == 7 ? 3 : 4, g.reach());
        BlockState sail = state("create:" + wish.ends() + "_sail[facing=south]");
        c.put(hub, state("create:andesite_casing"));
        blades.add(hub);
        for (int[] d : new int[][] {{0, 1}, {1, 0}, {0, -1}, {-1, 0}}) {
            for (int k = 1; k <= reach; k++) blades.add(blade(c, hub, d[0] * k, d[1] * k, sail));
            if (reach > 2) blades.add(blade(c, hub, d[0] * 3 + d[1], d[1] * 3 - d[0], sail));
        }
        fins(c, h, wish, mid, middle, z0, top, h.wide() == 7 ? new int[] {1, 2} : new int[] {1, 2, 3, 3}, h.wide() == 7 ? new int[] {1, 2} : new int[] {1, 2, 2});
        c.putIfAbsent(new BlockPos(mid, middle, z0 - 1), state("minecraft:lightning_rod[facing=north]"));
        chains(c, g, mid, belly);
        hangers(c, g);
        return new Built(place, c, burners, links, bearing, Set.of(box, bearing), blades, numbers(c, burners));
    }

    private static BlockPos blade(Map<BlockPos, BlockState> c, BlockPos hub, int x, int y, BlockState sail) {
        BlockPos p = hub.offset(x, y, 0);
        c.put(p, sail);
        return p;
    }

    /** A shaft standing at x, z from y0 to y1: envelope encased through cloth, andesite encased through a roof or floor. */
    private static void up(Map<BlockPos, BlockState> c, int x, int z, int y0, int y1) {
        for (int y = y0; y <= y1; y++) shaft(c, new BlockPos(x, y, z), "y");
    }

    private static void aft(Map<BlockPos, BlockState> c, int x, int y, int z0, int z1) {
        for (int z = z0; z <= z1; z++) shaft(c, new BlockPos(x, y, z), "z");
    }

    private static void shaft(Map<BlockPos, BlockState> c, BlockPos p, String axis) {
        BlockState was = c.get(p);
        c.put(p, state((was == null ? "create:shaft" : cloth(was) ? id(was).replace("_encased_shaft", "") + "_encased_shaft"
                : "create:andesite_encased_shaft") + "[axis=" + axis + "]"));
    }

    /** A swept fin on the ridge and a level one either side, in Symmetric Sail, which hardly drags head on. */
    private static void fins(Map<BlockPos, BlockState> c, Hull h, Wish wish, int mid, int middle, int z0, int level, int[] tall, int[] wide) {
        int from = h.length() - tall.length - 1;
        for (int i = 0; i < tall.length; i++) {
            int z = from + i, ridge = Integer.MIN_VALUE;
            for (BlockPos p : h.skin()) if (p.getX() == 0 && p.getZ() == z) ridge = Math.max(ridge, p.getY());
            for (int k = 0; k < tall[i] && ridge != Integer.MIN_VALUE; k++) {
                boolean edge = k == tall[i] - 1 && (i == 0 || tall[i - 1] < tall[i]);
                c.putIfAbsent(new BlockPos(mid, middle + ridge + 1 + k, z0 + z), state("simulated:" + (edge ? wish.stripe() : wish.ends()) + "_symmetric_sail[axis=x]"));
            }
        }
        for (int i = 0; i < wide.length; i++) {
            int z = from + 1 + i, out = 0;
            for (BlockPos p : h.skin()) if (p.getY() == level - middle && p.getZ() == z) out = Math.max(out, Math.abs(p.getX()));
            for (int k = 1; k <= wide[i] && out > 0; k++) {
                boolean edge = k == wide[i] && (i == 0 || wide[i - 1] < wide[i]);
                for (int s : new int[] {-1, 1}) c.putIfAbsent(new BlockPos(mid + s * (out + k), level, z0 + z),
                        state("simulated:" + (edge ? wish.stripe() : wish.ends()) + "_symmetric_sail[axis=y]"));
            }
        }
    }

    /** Four chains from the gondola's sides up to the cloth, as far fore and aft as they reach; none on a closed cabin under the belly. */
    private static void chains(Map<BlockPos, BlockState> c, Gondola g, int mid, int belly) {
        for (int out = 3; out >= 2; out--) {
            List<List<BlockPos>> pairs = new ArrayList<>();
            int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
            for (BlockPos p : g.cells().keySet()) {
                lo = Math.min(lo, p.getZ());
                hi = Math.max(hi, p.getZ());
            }
            for (int z = lo; z <= hi; z++) {
                List<BlockPos> left = run(c, mid - out, z, belly), right = run(c, mid + out, z, belly);
                if (left == null || right == null) continue;
                List<BlockPos> both = new ArrayList<>(left);
                both.addAll(right);
                pairs.add(both);
            }
            if (pairs.size() < 2) continue;
            BlockState chain = state("minecraft:chain[axis=y]");
            for (List<BlockPos> pair : List.of(pairs.get(0), pairs.get(pairs.size() - 1))) for (BlockPos p : pair) c.put(p, chain);
            return;
        }
    }

    /** What hung from the balloon it had, a lantern over a deck: on chains from the new cloth, or gone where nothing is over it. */
    private static void hangers(Map<BlockPos, BlockState> c, Gondola g) {
        BlockState chain = state("minecraft:chain[axis=y]");
        for (Map.Entry<BlockPos, BlockState> e : g.cells().entrySet()) {
            BlockState s = e.getValue();
            if (!s.hasProperty(BlockStateProperties.HANGING) || !s.getValue(BlockStateProperties.HANGING) || c.get(e.getKey()) != s) continue;
            List<BlockPos> gap = new ArrayList<>();
            BlockPos up = e.getKey().above();
            for (; gap.size() < 5 && !c.containsKey(up); up = up.above()) gap.add(up);
            if (gap.isEmpty()) continue;
            if (c.containsKey(up)) gap.forEach(p -> c.put(p, chain));
            else c.remove(e.getKey());
        }
    }

    /** The empty cells between the gondola's highest full block at x, z and the cloth over it; null when there is no such run. */
    private static List<BlockPos> run(Map<BlockPos, BlockState> c, int x, int z, int belly) {
        List<BlockPos> out = new ArrayList<>();
        int y = belly + 6;
        while (y >= belly && !(c.containsKey(new BlockPos(x, y, z)) && cloth(c.get(new BlockPos(x, y, z))))) y--;
        if (y < belly) return null;
        while (y > belly && c.containsKey(new BlockPos(x, y - 1, z)) && cloth(c.get(new BlockPos(x, y - 1, z)))) y--;
        for (int q = y - 1; q >= 0; q--) {
            BlockPos p = new BlockPos(x, q, z);
            BlockState s = c.get(p);
            if (s == null) {
                out.add(p);
                continue;
            }
            // A chain stands on a block's full top; half a block under it would leave a gap.
            return !out.isEmpty() && out.size() <= 9 && net.minecraft.world.level.block.Block.isFaceFull(s.getCollisionShape(One.of(s), BlockPos.ZERO),
                    Direction.UP) ? out : null;
        }
        return null;
    }

    /** Settings, glue and words for the balloon that won, moved so no cell is below 0. */
    private static Fitted finish(Gondola g, Built b, Wish wish, Map<BlockPos, JsonObject> wiringIn, Map<BlockPos, Float> speedsIn, ServerLevel level) {
        Numbers n = b.numbers();
        Map<BlockPos, JsonObject> wiring = new LinkedHashMap<>();
        wiringIn.forEach((p, o) -> {
            if (b.cells().get(p) != null && b.cells().get(p).equals(g.cells().get(p))) wiring.put(p, o);
        });
        Map<BlockPos, Float> speeds = new LinkedHashMap<>();
        speedsIn.forEach((p, s) -> {
            if (id(b.cells().get(p)).equals("create:rotation_speed_controller")) speeds.put(p, s);
        });
        // The burners listen to the lift lever's link.
        String[] lift = null;
        for (Map.Entry<BlockPos, BlockState> e : g.cells().entrySet()) {
            if (!id(e.getValue()).equals("create:analog_lever")) continue;
            for (Direction d : Direction.values()) {
                JsonObject o = wiring.get(e.getKey().relative(d));
                if (o != null && o.has("link")) lift = new String[] {o.getAsJsonArray("link").get(0).getAsString(), o.getAsJsonArray("link").get(1).getAsString()};
            }
        }
        boolean lever = lift != null;
        if (!lever) lift = new String[] {"minecraft:orange_dye", "minecraft:feather"};
        int most = (int) Math.max(5, Math.min(FILL, Math.ceil(need(n.mass(), wish.ceiling() + n.above()) / b.burners().size())));
        for (BlockPos p : b.burners()) wiring.put(p, Wiring.data(p, data("aeronautics:adjustable_burner", most)));
        for (BlockPos p : b.burnerLinks()) wiring.put(p, Wiring.link(p, lift[0], lift[1]));
        int limit = b.place().hull().wide() == 7 ? 6 : n.mass() < 230 ? 4 : n.mass() < 290 ? 6 : 8;
        CompoundTag wheel = data("simulated:steering_wheel", limit);
        CompoundTag had = wiring.containsKey(g.wheel()) ? Wiring.nbt(wiring.get(g.wheel()), g.cells().get(g.wheel())) : null;
        if (had != null && had.contains("Material")) wheel.put("Material", had.get("Material"));
        wiring.put(g.wheel(), Wiring.data(g.wheel(), wheel));
        // The fan pushes the ship toward the bow when its line turns forward (over 0 RPM into a bearing facing aft), else it is set to run back.
        float rpm = BuildCheck.rpm(b.cells(), level, new ArrayList<>(), speeds).getOrDefault(b.bearing(), 0f);
        if (rpm < 0) wiring.put(b.bearing(), Wiring.data(b.bearing(), data("aeronautics:propeller_bearing", 1)));
        // Room for the hull ahead of the gondola and to its sides.
        int dx = 0, dy = 0, dz = 0;
        for (BlockPos p : b.cells().keySet()) {
            dx = Math.max(dx, -p.getX());
            dy = Math.max(dy, -p.getY());
            dz = Math.max(dz, -p.getZ());
        }
        BlockPos shift = new BlockPos(dx, dy, dz);
        Map<BlockPos, BlockState> cells = new HashMap<>();
        b.cells().forEach((p, s) -> cells.put(p.offset(shift), s));
        Map<BlockPos, JsonObject> wired = new LinkedHashMap<>();
        wiring.forEach((p, o) -> wired.put(p.offset(shift), Wiring.moved(o, p.offset(shift))));
        Map<BlockPos, Float> set = new LinkedHashMap<>();
        speeds.forEach((p, s) -> set.put(p.offset(shift), s));
        List<int[]> glue = new ArrayList<>();
        for (int[] q : glue(b)) glue.add(new int[] {q[0] + dx, q[1] + dy, q[2] + dz, q[3] + dx, q[4] + dy, q[5] + dz});
        int sails = b.blades().size() - 1;
        double f = 0.2 * Math.pow(sails, 1.5) * Math.abs(rpm) * VehicleCheck.pressure(100), air = 0.05 * Math.sqrt(sails) * Math.abs(rpm);
        double speed = rpm == 0 ? 0 : f / (DAMP * n.mass() + CLOTH_DRAG * VehicleCheck.pressure(100) * n.cloth() + f / air);
        Hull h = b.place().hull();
        StringBuilder s = new StringBuilder(String.format(Locale.ROOT, "Envelope made to measure for the gondola: %d wide, %d long, %d blocks of cloth "
                        + "round %d m3, whole ship mass %.0f. It hangs %.1f° bow %s and %.1f° to %s, does about %.1f blocks/s, and the lift lever's top "
                        + "notch stops at y %d (%d Adjustable Burner%s, highest setting %d). The %d-sail fan hangs on a Swivel Bearing under the tail, "
                        + "pushes and steers; the wheel is limited to %d degrees.", h.wide() + 2, h.length() + 2, n.cloth(), n.air(), n.mass(),
                Math.abs(n.pitch()), n.pitch() > 0 ? "down" : "up", Math.abs(n.list()), n.list() > 0 ? "port (-x)" : "starboard (+x)", speed,
                wish.ceiling(), b.burners().size(), b.burners().size() == 1 ? "" : "s", most, sails, limit));
        if (!shift.equals(BlockPos.ZERO)) s.append(" Everything moved by ").append(at(shift)).append(" to make room for the hull: use the new cells from here on.");
        if (Math.abs(n.list()) > 1.2) s.append(String.format(Locale.ROOT, " It leans: move something of about mass %.0f one block %s.",
                Math.max(1, Math.abs(n.across()) * n.mass()), n.list() > 0 ? "toward +x" : "toward -x"));
        if (rpm == 0) s.append(" PROBLEM: nothing turns the fan; check the engines' line.");
        if (!lever) s.append(" There is no lift lever with a Redstone Link beside it, so the burners' links wait on orange dye and feather.");
        s.append(" After changing the gondola, put this prefab in again: it makes a new balloon for it.");
        return new Fitted(cells, wired, set, glue, shift, s.toString());
    }

    /**
     * Keeps a finished airship's ceiling when the book changes it: its burners' settings follow the weight. {@code before} is
     * the ship they were set for. Returns what the book is told, or null when nothing changed that matters.
     */
    static String keepCeiling(Map<BlockPos, BlockState> before, Map<BlockPos, BlockState> cells, Map<BlockPos, JsonObject> wired) {
        List<BlockPos> burners = new ArrayList<>();
        for (Map.Entry<BlockPos, BlockState> e : cells.entrySet())
            if (id(e.getValue()).equals("aeronautics:adjustable_burner") && wired.containsKey(e.getKey()) && wired.get(e.getKey()).has("nbt")
                    && Wiring.nbt(wired.get(e.getKey()), e.getValue()).contains("ScrollValue")) burners.add(e.getKey());
        if (burners.isEmpty()) return null;
        double was = 0, now = 0;
        for (BlockState s : before.values()) was += mass(s);
        for (BlockState s : cells.values()) now += mass(s);
        if (was <= 0 || Math.abs(now / was - 1) < 0.02) return null;
        burners.sort(Comparator.comparingInt(BlockPos::getZ));
        int from = 0, to = 0, asked = 0;
        for (BlockPos p : burners) {
            CompoundTag t = Wiring.nbt(wired.get(p), cells.get(p));
            int old = t.getInt("ScrollValue"), want = (int) Math.ceil(old * now / was), set = (int) Math.max(5, Math.min(FILL, want));
            t.putString("id", "aeronautics:adjustable_burner");
            t.putInt("ScrollValue", set);
            wired.put(p, Wiring.data(p, t));
            from += old;
            to += set;
            asked += want;
        }
        int air = air(cells, burners.get(0)).size();
        boolean one = burners.size() == 1;
        String s = String.format(Locale.ROOT, "The ship went from mass %.0f to %.0f, so its burner%s set to %d%s instead of %d, for the same ceiling.",
                was, now, one ? " is" : "s are", to, one ? "" : " in all", from);
        return asked > to || air > 0 && to > air ? s + " It needs more than " + (asked > to ? one ? "one burner gives" : "they give" : "the balloon holds (" + air + " m3)")
                + ", so it stops lower: take weight off, or put airship/parts/envelope in for a balloon that fits." : s;
    }

    private static CompoundTag data(String type, int setting) {
        CompoundTag t = new CompoundTag();
        t.putString("id", type);
        t.putInt("ScrollValue", setting);
        return t;
    }

    /**
     * Super Glue: boxes over the ship that leave out the fan and what the swivel swings, and one box for each of those, so the
     * fan still turns and still swings.
     */
    private static List<int[]> glue(Built b) {
        Set<BlockPos> moving = new HashSet<>(b.blades());
        moving.addAll(b.swung());
        Set<BlockPos> still = new HashSet<>(b.cells().keySet());
        still.removeAll(moving);
        List<int[]> out = new ArrayList<>();
        split(still, moving, bounds(still), out);
        out.add(bounds(b.blades()));
        out.add(bounds(b.swung()));
        return out;
    }

    private static int[] bounds(Collection<BlockPos> cells) {
        int[] o = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        for (BlockPos p : cells) for (int i = 0; i < 3; i++) {
            int v = p.get(Direction.Axis.values()[i]);
            o[i] = Math.min(o[i], v);
            o[i + 3] = Math.max(o[i + 3], v);
        }
        return o;
    }

    private static List<BlockPos> inside(Set<BlockPos> cells, int[] box) {
        List<BlockPos> out = new ArrayList<>();
        for (BlockPos p : cells)
            if (p.getX() >= box[0] && p.getY() >= box[1] && p.getZ() >= box[2] && p.getX() <= box[3] && p.getY() <= box[4] && p.getZ() <= box[5]) out.add(p);
        return out;
    }

    /** Super Glue reaches at most 24 blocks a side. */
    private static void split(Set<BlockPos> still, Set<BlockPos> moving, int[] box, List<int[]> out) {
        List<BlockPos> in = inside(still, box);
        if (in.isEmpty()) return;
        int[] q = bounds(in);
        List<BlockPos> bad = inside(moving, q);
        int axis = 0, cut = 0;
        for (int i = 1; i < 3; i++) if (q[i + 3] - q[i] > q[axis + 3] - q[axis]) axis = i;
        if (bad.isEmpty()) {
            if (q[axis + 3] - q[axis] + 1 <= 24) {
                out.add(q);
                return;
            }
            cut = (q[axis] + q[axis + 3] + 1) / 2;
        } else {
            int[] m = bounds(bad);
            int best = -1;
            for (int i = 0; i < 3; i++) for (int c : new int[] {m[i], m[i + 3] + 1}) {
                if (c <= q[i] || c > q[i + 3]) continue;
                int side = Math.max(c - q[i], q[i + 3] - c + 1);
                if (side > best) {
                    best = side;
                    axis = i;
                    cut = c;
                }
            }
        }
        int[] low = q.clone(), high = q.clone();
        low[axis + 3] = cut - 1;
        high[axis] = cut;
        split(still, moving, low, out);
        split(still, moving, high, out);
    }

    // ---------- the sums ----------

    private static Numbers numbers(Map<BlockPos, BlockState> c, List<BlockPos> burners) {
        double m = 0, mx = 0, my = 0, mz = 0;
        int cloth = 0;
        for (Map.Entry<BlockPos, BlockState> e : c.entrySet()) {
            BlockPos p = e.getKey();
            double w = mass(e.getValue());
            m += w;
            mx += w * (p.getX() + 0.5);
            my += w * (p.getY() + 0.5);
            mz += w * (p.getZ() + 0.5);
            if (VehicleCheck.isAirtight(e.getValue())) cloth++;
        }
        Set<BlockPos> air = air(c, burners.get(0));
        if (air.isEmpty()) return null;
        double ax = 0, ay = 0, az = 0;
        for (BlockPos a : air) {
            ax += a.getX() + 0.5;
            ay += a.getY() + 0.5;
            az += a.getZ() + 0.5;
        }
        int v = air.size();
        return new Numbers(m, az / v - mz / m, ax / v - mx / m, ay / v - my / m, v, cloth);
    }

    /** The balloon's air as Aeronautics fills it from the burner: up and out from under the cloth, then down while a layer is closed. */
    private static Set<BlockPos> air(Map<BlockPos, BlockState> c, BlockPos burner) {
        int[] box = bounds(c.keySet());
        BlockPos up = burner.above();
        while (up.getY() <= box[4] + 1 && !solid(c.get(up))) up = up.above();
        if (c.get(up) == null || !VehicleCheck.isAirtight(c.get(up))) return Set.of();
        Set<BlockPos> cells = new HashSet<>(List.of(up.below()));
        ArrayDeque<BlockPos> todo = new ArrayDeque<>(cells);
        while (!todo.isEmpty()) {
            BlockPos p = todo.poll();
            for (Direction d : Direction.values()) {
                BlockPos n = p.relative(d);
                if (d == Direction.DOWN || cells.contains(n) || tight(c, n)) continue;
                if (outside(box, n)) return Set.of();
                cells.add(n);
                todo.add(n);
            }
        }
        for (int y = up.getY() - 1; ; y--) {
            Set<BlockPos> layer = new HashSet<>();
            ArrayDeque<BlockPos> q = new ArrayDeque<>();
            boolean open = false;
            for (BlockPos p : cells) if (p.getY() == y && !tight(c, p.below()) && layer.add(p.below())) q.add(p.below());
            while (!q.isEmpty() && !open) {
                BlockPos p = q.poll();
                for (Direction d : Direction.Plane.HORIZONTAL) {
                    BlockPos n = p.relative(d);
                    if (layer.contains(n) || tight(c, n)) continue;
                    open |= outside(box, n);
                    layer.add(n);
                    q.add(n);
                }
            }
            if (open || layer.isEmpty()) break;
            cells.addAll(layer);
        }
        cells.removeIf(c::containsKey);
        return cells;
    }

    private static boolean tight(Map<BlockPos, BlockState> c, BlockPos p) {
        BlockState s = c.get(p);
        return s != null && VehicleCheck.isAirtight(s);
    }

    private static boolean outside(int[] box, BlockPos p) {
        return p.getX() < box[0] || p.getX() > box[3] || p.getY() < box[1] || p.getY() > box[4] || p.getZ() < box[2] || p.getZ() > box[5];
    }

    private static boolean solid(BlockState s) {
        return s != null && !s.getCollisionShape(One.of(s), BlockPos.ZERO).isEmpty();
    }

    // ---------- blocks ----------

    private static final Map<BlockState, Double> MASS = new ConcurrentHashMap<>();
    private static final Map<String, BlockState> STATES = new ConcurrentHashMap<>();

    private static double mass(BlockState s) {
        return MASS.computeIfAbsent(s, st -> VehicleCheck.mass(One.of(st), BlockPos.ZERO, st));
    }

    private static BlockState state(String raw) {
        return STATES.computeIfAbsent(raw, r -> {
            BlockState s = Models.state(r);
            if (s == null) throw new IllegalStateException("this server has no " + r);
            return s;
        });
    }

    static boolean burner(BlockState s) {
        return id(s).equals("aeronautics:adjustable_burner");
    }

    private static String id(BlockState s) {
        return s == null ? "" : BuiltInRegistries.BLOCK.getKey(s.getBlock()).toString();
    }

    private static boolean cloth(BlockState s) {
        String id = id(s);
        return id.startsWith("aeronautics:") && id.contains("_envelope");
    }

    private static boolean machine(BlockState s) {
        return s.getBlock() instanceof IRotate || s.hasBlockEntity();
    }

    /** The wood the gondola has most of. */
    private static String wood(Map<BlockPos, BlockState> cells) {
        Map<String, Integer> n = new HashMap<>();
        for (BlockState s : cells.values()) {
            String id = id(s);
            for (String w : Airships.WOODS) if (id.equals("minecraft:" + w + "_planks")) n.merge(w, 1, Integer::sum);
        }
        return n.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse("spruce");
    }

    private static String at(BlockPos p) {
        return p.getX() + "," + p.getY() + "," + p.getZ();
    }

    /** A world of one block at the origin, for the per-block sums (Sable's mass reads the block's own shape). */
    private record One(BlockState state) implements BlockGetter {
        static One of(BlockState s) {
            return new One(s);
        }

        @Override
        public BlockEntity getBlockEntity(BlockPos pos) {
            return null;
        }

        @Override
        public BlockState getBlockState(BlockPos pos) {
            return pos.equals(BlockPos.ZERO) ? state : Blocks.AIR.defaultBlockState();
        }

        @Override
        public FluidState getFluidState(BlockPos pos) {
            return getBlockState(pos).getFluidState();
        }

        @Override
        public int getHeight() {
            return 384;
        }

        @Override
        public int getMinBuildHeight() {
            return -64;
        }
    }
}
