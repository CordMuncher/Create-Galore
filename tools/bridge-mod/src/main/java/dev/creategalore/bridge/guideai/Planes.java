package dev.creategalore.bridge.guideai;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Hand-flown propeller planes put together from parts ({@link PlaneKit}): the book picks a wing, a tail, a fin and colours,
 * the server slides the wing and the tail along the body until the lift sits over the weight and the tail holds the nose,
 * and the result comes with its cockpit fitted, its frequencies set, its skins on and its glue in place. No gyroscope: a
 * pilot flies it, banks it, loops it and rolls it.
 *
 * <p>Balance is worked out from Sable's own numbers for each block, not by the vehicle check, so all the places tried take
 * a few hundredths of a second. Five planes this composer made, none of them touched by hand afterwards, were printed,
 * assembled and flown on a test server from their own cockpits.
 */
final class Planes {
    /** The Wheel Mounts' suspension: its lowest, since a mount drags in proportion to it until the plane lifts off. */
    static final int SUSPENSION = 5;
    /** The propeller's line, two rows over the belly. */
    private static final int AXIS = 2;

    private Planes() {
    }

    // ---------- the parts to pick from ----------

    /** A wing: how many rows of it are ahead of its spar, its rows (see {@link PlaneKit#wing}) and what it is for. */
    private record WingShape(int ahead, List<String> rows, String about) {
    }

    private static final Map<String, WingShape> WINGS = new LinkedHashMap<>();
    /** A tail in one piece (the half-width of each row), or in two halves (rows as a wing's). */
    private record Tail(int[] whole, List<String> halves) {
    }

    private static final Map<String, Tail> TAILS = new LinkedHashMap<>();
    /** An upright fin, as rows of y and z from the tail's gearbox. */
    private static final Map<String, int[][]> FINS = new LinkedHashMap<>();

    static {
        WINGS.put("sport", new WingShape(3, List.of(
                ".WWWW",
                ".WWWWaA",
                ".WWWWaaA",
                "====caaA",
                ".WWWbaaA",
                ".WWW.aaA"), "straight, with large moving tips"));
        WINGS.put("clipped", new WingShape(3, List.of(
                ".WWWW",
                ".WWWWaA",
                ".WWWWaA",
                "====caA",
                ".WWWbaA",
                ".WWW.aA"), "short and square"));
        WINGS.put("round", new WingShape(3, List.of(
                ".WWWWa",
                ".WWWWaaa",
                ".WWWWaaaA",
                "====caaaA",
                ".WWWbaaA",
                ".WWW.aA"), "round-tipped, the widest"));
        WINGS.put("swept", new WingShape(4, List.of(
                ".WW",
                ".WWW",
                ".WWWW",
                ".WWWWa",
                "====caaA",
                ".WWWbaaA",
                "..WW.aaA",
                ".....aA"), "swept back"));
        WINGS.put("thin", new WingShape(2, List.of(
                ".WWWWaa",
                ".WWWWaaa",
                "====caaa",
                ".WWWbaaa",
                ".....aaa",
                "......a"), "slim; wants the second wing over it"));
        TAILS.put("low", new Tail(new int[] {4, 4, 3}, null));
        TAILS.put("wide", new Tail(new int[] {4, 5, 4}, null));
        TAILS.put("small", new Tail(new int[] {3, 3, 2}, null));
        TAILS.put("split", new Tail(null, List.of("a", "aa", "aaaa", ".aaaA", "..aaA")));
        TAILS.put("arrow", new Tail(null, List.of("aa", "aaa", ".aaa", "..aA")));
        FINS.put("round", new int[][] {{4, -1}, {4, 0}, {5, 0}, {4, 1}, {5, 1}, {6, 1}, {5, 2}, {6, 2}});
        FINS.put("tall", new int[][] {{4, -1}, {4, 0}, {5, 0}, {4, 1}, {5, 1}, {6, 1}, {7, 1}, {5, 2}, {6, 2}, {7, 2}});
        FINS.put("swept", new int[][] {{4, -2}, {4, -1}, {5, -1}, {4, 0}, {5, 0}, {6, 0}, {4, 1}, {5, 1}, {6, 1}, {5, 2}, {6, 2}, {7, 2}, {7, 3}});
        FINS.put("square", new int[][] {{4, -1}, {4, 0}, {5, 0}, {4, 1}, {5, 1}, {4, 2}, {5, 2}});
    }

    /** What was asked for; body and trim are the blocks its skin looks like, accent a dye. */
    record Spec(int seats, String wing, boolean biplane, String tail, String fin, boolean boosters, String body, String trim, String accent) {
    }

    // ---------- the spec ----------

    static JsonObject definition() {
        JsonObject o = new JsonObject();
        o.addProperty("type", "object");
        JsonObject p = new JsonObject();
        p.add("seats", WorldTools.prop("integer", "1 or 2."));
        p.add("wing", WorldTools.prop("string", "See design_guide plane."));
        p.add("tail", WorldTools.prop("string", "Same."));
        p.add("fin", WorldTools.prop("string", "Same."));
        p.add("boosters", WorldTools.prop("boolean", "Thrusters."));
        p.add("body", WorldTools.prop("string", "Block."));
        p.add("trim", WorldTools.prop("string", "Block."));
        p.add("accent", WorldTools.prop("string", "Dye."));
        o.add("properties", p);
        JsonArray req = new JsonArray();
        p.keySet().forEach(req::add);
        o.add("required", req);
        o.addProperty("additionalProperties", false);
        JsonObject a = new JsonObject();
        a.addProperty("type", "array");
        a.addProperty("description", "Empty or one.");
        a.add("items", o);
        return a;
    }

    static Spec spec(JsonObject o, List<String> problems) {
        int seats = Diagrams.intOr(o, "seats", 1);
        if (seats < 1 || seats > 2) problems.add("plane seats must be 1 or 2 (design_guide plane names the finished planes with more)");
        String accent = word(o, "accent", "white");
        if (!Airships.COLOURS.contains(accent)) problems.add("plane accent must be one of " + String.join(", ", Airships.COLOURS));
        // "thin biplane", or just "biplane": any wing can have a second one above it.
        String wing = word(o, "wing", "");
        boolean biplane = wing.contains("biplane");
        if (biplane) wing = wing.replace("biplane", "").replace("_", "");
        return new Spec(seats, pick("wing", wing.isEmpty() && biplane ? "thin" : wing, WINGS, problems), biplane,
                pick("tail", word(o, "tail", ""), TAILS, problems), pick("fin", word(o, "fin", ""), FINS, problems),
                flag(o, "boosters"), look(o, "body", "red_concrete", problems), look(o, "trim", "white_concrete", problems), accent);
    }

    private static boolean flag(JsonObject o, String name) {
        return o.has(name) && o.get(name).isJsonPrimitive() && o.get(name).getAsBoolean();
    }

    private static String word(JsonObject o, String name, String otherwise) {
        String s = GuideText.string(o, name).strip().toLowerCase(Locale.ROOT).replace(' ', '_').replace("grey", "gray");
        return s.isEmpty() ? otherwise : s;
    }

    private static String pick(String name, String asked, Map<String, ?> from, List<String> problems) {
        String s = asked.isEmpty() ? from.keySet().iterator().next() : asked;
        if (!from.containsKey(s)) problems.add("plane " + name + " must be one of " + String.join(", ", from.keySet()) + (name.equals("wing") ? " (add 'biplane' for a second one above)" : ""));
        return s;
    }

    /** The block a copycat is dressed in: a plain full block, or a dye's concrete when only a colour is named. */
    private static String look(JsonObject o, String name, String otherwise, List<String> problems) {
        String s = word(o, name, otherwise);
        if (Airships.COLOURS.contains(s)) s += "_concrete";
        String id = s.contains(":") ? s : "minecraft:" + s;
        ResourceLocation rl = ResourceLocation.tryParse(id);
        Block b = rl == null ? null : BuiltInRegistries.BLOCK.getOptional(rl).orElse(null);
        if (b == null || b.defaultBlockState().hasBlockEntity() || !b.defaultBlockState().isCollisionShapeFullBlock(EmptyBlockGetter.INSTANCE, BlockPos.ZERO))
            problems.add("plane " + name + " must be a plain full block (red_concrete, spruce_planks, white_wool), not " + s);
        return id;
    }

    // ---------- the layout ----------

    /** The plane's look, in what each part takes. */
    private record Look(BlockState body, BlockState trim, BlockState dark, BlockState glass, String accent, String colour, String tip) {
        static Look of(Spec s) {
            // Sails, shafts and engines come in the sixteen dyes only: the body's, where it has one.
            String path = s.body().substring(s.body().indexOf(':') + 1), dye = s.accent();
            for (String c : Airships.COLOURS) if (path.startsWith(c + "_")) dye = c;
            return new Look(block(s.body()), block(s.trim()), block("minecraft:black_concrete"), block("minecraft:glass"), s.accent(), dye,
                    s.accent().equals("black") ? "yellow" : s.accent());
        }

        private static BlockState block(String id) {
            return BuiltInRegistries.BLOCK.get(ResourceLocation.parse(id)).defaultBlockState();
        }
    }

    /** Rows the wing's spar is tried at, by seats, and how many rows behind it the tail's gearbox stands. */
    private static final int[] SPAR = {8, 9};
    private static final int PLACES = 5, NEAREST_TAIL = 5;

    /** One plane tried: where its spar and tail stand, how it will fly, and how far that is from right. */
    private record Try(PlaneKit kit, int spar, int tail, PlaneKit.Figures figures, double misfit) {
    }

    /** Lays out the plane, or says why it can't (problems). Server thread: it reads the block registry. */
    static Airships.Layout design(Spec spec, ServerLevel level, List<String> problems) {
        Look look = Look.of(spec);
        Try best = null;
        for (int i = 0; i < PLACES; i++)
            for (int l = 0; l < PLACES; l++) {
                int spar = SPAR[spec.seats() - 1] + i, tail = spar + NEAREST_TAIL + l;
                PlaneKit k = lay(spec, look, spar, tail);
                if (k.missing() != null) {
                    problems.add("the plane needs " + k.missing() + ", which this server doesn't have");
                    return null;
                }
                PlaneKit.Figures f = k.figures();
                Try t = new Try(k, spar, tail, f, misfit(f) + tail * 0.05);
                if (best == null || t.misfit() < best.misfit()) best = t;
            }
        return finish(spec, best);
    }

    /**
     * How far a layout is from one that flies well: its lift within a quarter of a block of its weight, the air holding
     * its tail 2.6 to 4 blocks behind (less and it wanders, more and it won't loop), the full stick tipping it 40 degrees
     * into the wind, and twice its weight in push.
     */
    private static double misfit(PlaneKit.Figures f) {
        return Math.max(0, Math.abs(f.offset() + 0.05) - 0.25) * 10 + Math.max(0, 2.6 - f.steadiness()) * 4
                + Math.max(0, f.steadiness() - 4) * 2 + Math.max(0, 40 - f.pitch()) * 0.1 + Math.max(0, 2 - f.push()) * 10;
    }

    /** Where the pilot's Control Stand is; their seat is a row behind it, a passenger's two rows ahead of that. */
    private static int stand(Spec spec) {
        return spec.seats() == 1 ? 5 : 7;
    }

    /** The row of the engine that works the tail: behind the cockpit with one seat, under the pilot with two. */
    private static int tailEngine(Spec spec, int spar) {
        return spec.seats() == 1 ? Math.max(spar, stand(spec) + 1) : 6;
    }

    /** The plane with its wing's spar in row spar and its tail's gearbox in row tail. */
    private static PlaneKit lay(Spec spec, Look look, int spar, int tail) {
        PlaneKit k = new PlaneKit();
        BlockState body = look.body(), trim = look.trim(), dark = look.dark();
        int stand = stand(spec), engine = tailEngine(spec, spar);
        boolean two = spec.seats() > 1;
        k.propeller(AXIS, 1, "black", look.tip(), Designs.noSail(trim));
        k.drive(AXIS, 1, look.colour());
        k.cockpit(0, 3, stand, spec.boosters());
        k.put(0, 3, stand + 1, "create:" + look.accent() + "_seat");
        if (two) {
            k.put(0, 3, stand - 2, "create:" + look.accent() + "_seat");
            k.block(0, 3, stand - 1, body);
        }
        Tail shape = TAILS.get(spec.tail());
        k.controls(1, spar, AXIS, engine, look.colour(), body, shape.halves() != null);
        k.hatch(1, AXIS, engine, body);
        k.hatch(-1, AXIS, engine, body);
        k.shaft(AXIS, engine + 2, tail, look.colour());
        WingShape wing = WINGS.get(spec.wing());
        PlaneKit.Paint paint = new PlaneKit.Paint(body, look.colour(), look.accent(), look.colour());
        k.wing(1, spar - wing.ahead(), wing.rows(), paint);
        if (shape.halves() != null) k.splitTail(AXIS, tail, shape.halves(), paint);
        else k.tailplane(AXIS, tail, shape.whole(), paint);
        if (spec.biplane()) k.upperWing(spar, trim, dark, body);
        if (spec.boosters()) k.boosters(3, 0, spar, dark);
        // The main wheels stand about three rows ahead of the weight, so it rests on them and on its tail.
        k.wheels(wheels(k), dark, body);
        k.put(0, 1, tail - 1, "copycats:copycat_fence", dark);
        java.util.function.IntFunction<BlockState> band = z -> z <= 3 || z == tail - 2 ? trim : body;
        k.hull(2, 2, 3, trim, "Fq", "#q", "#q");
        k.hull(3, 3, 3, trim, "#/", "##", "##", "##");
        k.hull(4, 4, 3, body, two ? "##" : "#/", "##", "##", "#v");
        k.hull(5, stand + 1, 3, body, "##", "##", "##");
        k.hull(5, 5, 0, body, "fv");
        k.slope(0, 4, stand - 1, net.minecraft.core.Direction.SOUTH, look.glass());
        k.slope(0, 4, stand + 2, net.minecraft.core.Direction.NORTH, body);
        if (two) k.slope(0, 4, stand - 3, net.minecraft.core.Direction.SOUTH, look.glass());
        int back = Math.max(spar + 2, engine + 2);
        k.hull(stand + 2, back, 3, band, "#/", "##", "##");
        k.hull(back + 1, back + 1, 3, band, "#/", "##", "bv");
        k.hull(back + 2, tail, 3, band, "#/", "##");
        if (!k.cells.containsKey(new BlockPos(0, 3, tail + 1))) k.slope(0, 3, tail + 1, net.minecraft.core.Direction.NORTH, body);
        for (int[] c : FINS.get(spec.fin()))
            if (!k.cells.containsKey(new BlockPos(0, c[0], tail + c[1])))
                k.put(0, c[0], tail + c[1], "simulated:" + (c[0] >= 6 ? look.accent() : look.colour()) + "_symmetric_sail[axis=x]");
        k.boarding(boarding(spec), dark);
        return k;
    }

    private static int wheels(PlaneKit k) {
        return Math.max(5, (int) Math.rint(k.centre() - 3));
    }

    /** The row of the ladder and the Physics Assembler, beside the cockpit. */
    private static int boarding(Spec spec) {
        return spec.seats() == 1 ? stand(spec) - 1 : stand(spec);
    }

    // ---------- the result ----------

    private static Airships.Layout finish(Spec spec, Try t) {
        PlaneKit k = t.kit();
        BlockPos shift = k.shift();
        Map<BlockPos, BlockState> cells = new LinkedHashMap<>();
        k.cells.forEach((p, s) -> cells.put(p.offset(shift), s));
        Map<BlockPos, Float> speeds = new HashMap<>();
        k.speeds.forEach((p, rpm) -> speeds.put(p.offset(shift), rpm));
        int sx = 0, sy = 0, sz = 0;
        for (BlockPos p : cells.keySet()) {
            sx = Math.max(sx, p.getX() + 1);
            sy = Math.max(sy, p.getY() + 1);
            sz = Math.max(sz, p.getZ() + 1);
        }
        return new Airships.Layout(cells, sx, sy, sz, speeds, summary(spec, t, shift, sx, sy, sz), k.wiring(shift), k.glue(shift));
    }

    private static String summary(Spec spec, Try t, BlockPos shift, int sx, int sy, int sz) {
        Function<BlockPos, String> at = p -> (p.getX() + shift.getX()) + "," + (p.getY() + shift.getY()) + "," + (p.getZ() + shift.getZ());
        PlaneKit.Figures f = t.figures();
        int stand = stand(spec), engine = tailEngine(spec, t.spar()), spar = t.spar();
        List<String> swivels = new ArrayList<>();
        t.kit().cells.forEach((p, s) -> {
            if (PlaneKit.id(s).equals("simulated:swivel_bearing")) swivels.add(at.apply(p));
        });
        StringBuilder s = new StringBuilder("Put together by the server from plane (for you: tell the player what it is and how to "
                + "build and fly it):\n");
        s.append(String.format(Locale.ROOT, "- A hand-flown %s for %s: %d x %d x %d, %d blocks, nose toward -z. Wing %s (%s), tail %s, "
                        + "fin %s; body %s, trim %s, accent %s. Its parts were flown on a test server in planes put together the same way; this "
                        + "very mix, and any of them with a person at the stick, has not been, so call the numbers worked out.\n",
                spec.biplane() ? "biplane" : "monoplane", spec.seats() == 1 ? "one" : "two (pilot in the back seat, passenger in front)",
                sx, sy, sz, t.kit().cells.size(), spec.wing(), WINGS.get(spec.wing()).about(), spec.tail(), spec.fin(),
                name(spec.body()), name(spec.trim()), spec.accent().replace('_', ' ')));
        s.append(String.format(Locale.ROOT, "- Worked out: weight %.0f, push %.0f (%.1f times its weight%s). It holds its height by itself at "
                        + "about %.0f blocks/s and climbs when faster; level at full power the planes built this way flew 30 to 37 blocks/s. "
                        + "Full stick rolls it about %.0f degrees a second and tips it %.0f degrees into the wind, %s. Its lift sits %.1f "
                        + "blocks from its weight, its tail holds %.1f blocks behind it.%s\n", f.mass(), f.thrust(), f.push(),
                spec.boosters() ? ", with the boosters lit" : "", f.speed(), f.roll(), f.pitch(),
                f.pitch() >= 35 && f.push() >= 1.7 && f.speed() <= 40 ? "enough for loops" : "so a loop may not come round: roll it instead", Math.abs(f.offset()), f.steadiness(),
                t.misfit() - t.tail() * 0.05 > 3 ? " No place for its wing and tail balanced well: tell the player it will be a handful, or pick "
                        + "another wing or tail." : ""));
        s.append(String.format(Locale.ROOT, "- Inside: three Portable Engines in the chin (%s, %s and %s) turn the Rotation Speed Controller (%s, set "
                        + "to -256), the throttle transmission and the propeller, two slim blades the pilot sees past. An engine at %s swings "
                        + "the wing tips and one at %s the tail, through Tilt Adapters on the stick's signals. The tail's engine is fuelled "
                        + "through the hatches in the body's sides, the others from outside, beside and under the body; any furnace fuel "
                        + "does, and a stack of coal blocks lasts hours.%s\n", at.apply(new BlockPos(1, 0, 3)), at.apply(new BlockPos(-1, 0, 2)), at.apply(new BlockPos(-1, 0, 4)),
                at.apply(new BlockPos(0, 0, 3)), at.apply(new BlockPos(0, 1, spar - 2)), at.apply(new BlockPos(0, AXIS, engine)),
                spec.boosters() ? String.format(Locale.ROOT, " The boosters are Solid Fuel Thrusters (%s and %s): about 230 push each with a coal "
                        + "block in them, full on or off, about 13 minutes.", at.apply(new BlockPos(3, 0, spar + 1)),
                        at.apply(new BlockPos(-3, 0, spar + 1))) : ""));
        s.append(String.format(Locale.ROOT, "- Its schematic is complete: the Control Stand (%s) with its stick, throttle and pedals fitted, keys and "
                        + "signals set, the skins on the copycats, the Tires, the controller's speed and the Super Glue. The cannon takes the "
                        + "modules, skins and Tires from its chest like blocks.\n", at.apply(new BlockPos(0, 3, stand))));
        s.append(String.format(Locale.ROOT, "- Building: print it on open flat ground with about 100 clear blocks ahead of the nose. Climb the ladder on "
                        + "its left, use the Physics Assembler on the cockpit's right side (%s), then right-click each Swivel Bearing (%s) and "
                        + "the propeller's bearing (%s) with an empty hand so each takes hold of its part. Fuel the engines last.\n",
                at.apply(new BlockPos(2, 2, boarding(spec))), String.join(" and ", swivels), at.apply(new BlockPos(0, AXIS, 1))));
        s.append(String.format(Locale.ROOT, "- Flying: sit at %s and right-click the Control Stand with an empty hand (Esc lets go). The mouse or WASD is "
                        + "the stick (back is nose up), R opens the throttle and V closes it, Z and C brake the left and right wheel%s. Full "
                        + "throttle, pull back gently at about 20 blocks/s. It flies itself level near %.0f blocks/s and climbs above that, so "
                        + "ease the throttle or push the stick a little. Bank with the stick and hold it back to turn. Loops and rolls above y "
                        + "100 only. To land, bring the throttle back and touch down on the main wheels. Open cockpit: Windproof Lining "
                        + "on the armour above y 128.\n", at.apply(new BlockPos(0, 3, stand + 1)),
                spec.boosters() ? ", B lights the boosters" : "", f.speed()));
        return s.toString();
    }

    private static String name(String block) {
        return block.replace("minecraft:", "").replace('_', ' ');
    }
}
