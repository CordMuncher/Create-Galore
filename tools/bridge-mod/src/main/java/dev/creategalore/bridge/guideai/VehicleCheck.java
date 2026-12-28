package dev.creategalore.bridge.guideai;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * Whether a vehicle would work and be usable, worked out from its blocks with the ship mods' own force rules: no
 * simulation, just the sums those rules come to. Masses and buoyant volumes come from Sable's own block properties;
 * buoyancy is Sable's 10.5 per submerged block plus High Seas' 16.5 per submerged hold cell (a boat), and 16.5 x the open
 * part of a slab, stair or other partial block beside the hold (the Bridge's HighSeasHoldFloorsMixin); lift is
 * Aeronautics' 16.5 per filled m3 of balloon times air pressure and Levitite's 10 mass per block (hover only); thrust
 * is the Boat Engine's 36 x mass, a Submarine Propeller's 3 x RPM (x16 / x81 in a 2x2 / 3x3 square), a propeller's
 * 1.0 x RPM or a Propeller Bearing's 0.2 x sails^1.5 x RPM (each only up to its airflow speed), a thruster's rated
 * force with 10 clear blocks behind it, an Offroad wheel's 1.75 x RPM; drag is Sable's 0.09 x mass, water's 1.7 per
 * wet block, High Seas' hull drag, 0.33 per envelope block. From those: does it float or lift, does it stay upright,
 * its top speed, turn rate, climb and ceiling, and whether those are fast enough to be of use.
 */
final class VehicleCheck {
    private static final double G = 11, WATER = 10.5, HOLD = 16.5, DAMP = 0.09, WATER_DRAG = 1.7, ENVELOPE_DRAG = 0.33;
    /** Usable thresholds, blocks a second and degrees a second: below the first a vehicle is of no real use. */
    private static final double BOAT_BAD = 2, BOAT_SLOW = 4, SUB_BAD = 1, SUB_SLOW = 2, AIR_BAD = 2.5, AIR_SLOW = 5,
            CAR_BAD = 3, CAR_SLOW = 6, AIRSHIP_GOOD = 8, TURN_BAD = 3, TURN_SLOW = 8, CLIMB_BAD = 0.5, CLIMB_SLOW = 1, CEILING_BAD = 100,
            ROLL_BAD = 10, ROLL_SLOW = 25;
    /** A hull in water turns about half as fast as its turning force alone gives (measured; it slides sideways). */
    private static final double TURN_SLIP = 0.45;
    /** Resting trim or list, degrees: from the first it shows, from the second it is a fault. */
    private static final double TRIM_NOTE = 1.5, TRIM_BAD = 5;
    /** The height an airship is judged at for lifting off (above most ground, below most mountains). */
    private static final double TAKEOFF_Y = 100;

    private static final TagKey<Block> AIRTIGHT = tag("aeronautics:airtight"), LEVITITE = tag("aeronautics:levitite"),
            SAILS = tag("create:windmill_sails"), HIGH_SEAS_SAILS = tag("create_high_seas:sails"),
            STORAGE_BLOCKS = tag("c:storage_blocks");

    /**
     * The last check's figures on this thread, for a layout search that tries designs (Planes): "top" speed, "takeoff"
     * speed, take-off "run" and landing "stop" run in blocks, "ceiling", "turn" in degrees a second.
     */
    static final ThreadLocal<Map<String, Double>> FIGURES = ThreadLocal.withInitial(java.util.HashMap::new);
    /**
     * Set while a layout search tries many designs: a design with a fault already found isn't flown as well, and a flown
     * one that fails isn't flown again with its wings moved (the search tries those places itself).
     */
    static final ThreadLocal<Boolean> SEARCH = ThreadLocal.withInitial(() -> false);

    private VehicleCheck() {
    }

    private record Part(BlockPos pos, BlockState state, String id, double mass, double vol, boolean shell) {
        double cx() {
            return pos.getX() + 0.5;
        }

        double cy() {
            return pos.getY() + 0.5;
        }

        double cz() {
            return pos.getZ() + 0.5;
        }
    }

    /** A force along one horizontal or vertical direction, at a block. */
    private record Thrust(BlockPos at, Direction dir, double force, double airflow, String what, boolean reversible) {
    }

    /**
     * Null when the blocks hold no vehicle part. {@code rpm} gives each kinetic block's speed (a model's from its
     * sources, a real build's as it turns now); {@code model} says whether these are a design rather than a real build.
     */
    static BuildCheck.Report check(Map<BlockPos, BlockState> blocks, BlockGetter getter, Map<BlockPos, Float> rpm, boolean model) {
        return check(blocks, getter, rpm, model, false);
    }

    /** As above; {@code open} says the player asked for an open ship, so an open helm high up is theirs to dress for. */
    static BuildCheck.Report check(Map<BlockPos, BlockState> blocks, BlockGetter getter, Map<BlockPos, Float> rpm, boolean model,
            boolean open) {
        try {
            BlockGetter world = getter == null ? EmptyBlockGetter.INSTANCE : getter;
            Map<BlockPos, Float> speeds = rpm == null ? Map.of() : rpm;
            // The Physics Assembler comes out once the vehicle is assembled, so that is how it is weighed. Until then it
            // rides along, and a small craft it tips by itself must stand that too.
            BuildCheck.Report with = !SEARCH.get() && assemblerTips(blocks, world) ? run(blocks, world, speeds, model, open, true) : null;
            BuildCheck.Report without = run(blocks, world, speeds, model, open, false);
            if (with == null || without == null || !without.faults().isEmpty() || with.faults().isEmpty()) return without;
            List<String> faults = with.faults().stream().map(f -> "while the Physics Assembler is still in it, " + f).toList();
            return new BuildCheck.Report(without.text().replace("- Nothing here stops it working.", faults.stream().map(f -> "- PROBLEM: " + f + ".")
                    .collect(java.util.stream.Collectors.joining("\n"))), faults);
        } catch (RuntimeException | LinkageError e) {
            return new BuildCheck.Report("(The vehicle check couldn't run on these blocks: " + e.getClass().getSimpleName() + ".)", List.of());
        }
    }

    private static boolean isAssembler(BlockState s) {
        return id(s).equals("simulated:physics_assembler");
    }

    /** Whether the Physics Assemblers' own weight moves the centre of weight by more than a twentieth of a block. */
    private static boolean assemblerTips(Map<BlockPos, BlockState> blocks, BlockGetter getter) {
        double m = 0, x = 0, y = 0, z = 0, own = 0, ox = 0, oy = 0, oz = 0;
        for (Map.Entry<BlockPos, BlockState> e : blocks.entrySet()) {
            BlockPos p = e.getKey();
            double w = mass(getter, p, e.getValue());
            if (w <= 0) continue;
            if (isAssembler(e.getValue())) {
                own += w;
                ox += w * p.getX();
                oy += w * p.getY();
                oz += w * p.getZ();
            } else {
                m += w;
                x += w * p.getX();
                y += w * p.getY();
                z += w * p.getZ();
            }
        }
        if (own <= 0 || m <= 0) return false;
        double all = m + own;
        return Math.sqrt(Math.pow((x + ox) / all - x / m, 2) + Math.pow((y + oy) / all - y / m, 2) + Math.pow((z + oz) / all - z / m, 2)) > 0.05;
    }

    /** {@code assembler}: weighed with the Physics Assembler still in it. */
    private static BuildCheck.Report run(Map<BlockPos, BlockState> blocks, BlockGetter getter, Map<BlockPos, Float> rpm, boolean model,
            boolean open, boolean assembler) {
        boolean sub = false, water = false, air = false, land = false;
        FIGURES.get().clear();
        for (BlockState s : blocks.values()) {
            String id = id(s);
            if (id.equals("create_submarine:oxygene_diffuser") || id.endsWith(":hull_controller") || id.equals("create_submarine:ballast_tank")) sub = true;
            if (id.equals("create_high_seas:boat_engine") || id.equals("create_submarine:submarine_propeller") || id.equals("create_submarine:water_thruster")
                    || id.equals("aeronauticswinds:keel") || id.equals("aeronauticswinds:rudder") || id.equals("create_high_seas:rudder")
                    || s.is(HIGH_SEAS_SAILS)) water = true;
            if (id.equals("aeronautics:adjustable_burner") || id.equals("aeronautics:steam_vent") || s.is(LEVITITE)) air = true;
            if (id.equals("offroad:wheel_mount")) land = true;
        }
        boolean props = blocks.values().stream().anyMatch(s -> isPropeller(id(s)) || isThruster(id(s)) || isSmartThruster(id(s)) || liftScalar(s) > 0);
        if (!sub && !water && !air && !land && !props) return null;
        // A plane on wheel mounts is an aircraft that rolls: judged in the air, with its wheels in its ground run.
        boolean winged = blocks.values().stream().anyMatch(s -> isPropeller(id(s)) || isThruster(id(s)) || isSmartThruster(id(s)))
                && blocks.values().stream().filter(s -> liftScalar(s) > 0).count() >= 8;

        List<Part> parts = new ArrayList<>();
        for (Map.Entry<BlockPos, BlockState> e : blocks.entrySet()) {
            BlockState s = e.getValue();
            if (!assembler && isAssembler(s)) continue;
            double mass = mass(getter, e.getKey(), s);
            if (mass <= 0 && s.getCollisionShape(getter, e.getKey()).isEmpty()) continue;
            parts.add(new Part(e.getKey(), s, id(s), mass, volume(s), !interior(blocks, getter, e.getKey())));
        }
        if (parts.isEmpty()) return null;
        double m = 0, cx = 0, cy = 0, cz = 0;
        for (Part p : parts) {
            m += p.mass;
            cx += p.mass * p.cx();
            cy += p.mass * p.cy();
            cz += p.mass * p.cz();
        }
        if (m <= 0) return null;
        cx /= m;
        cy /= m;
        cz /= m;
        Body body = new Body(parts, m, cx, cy, cz, blocks, driveAxis(parts));
        if (getter instanceof net.minecraft.server.level.ServerLevel level) body.level = level;

        List<String> faults = new ArrayList<>(), notes = new ArrayList<>();
        StringBuilder out = new StringBuilder("How this vehicle floats, flies and handles, worked out from its blocks (estimates)"
                + BuildCheck.FOR_YOU + ":\n");
        out.append(String.format(Locale.ROOT, "- Mass %.0f (Sable mass units; weight %.0f), %d blocks, %d x %d x %d.\n", m, G * m,
                parts.size(), body.lenX, body.height, body.lenZ));
        if (blocks.values().stream().anyMatch(VehicleCheck::isAssembler))
            notes.add("it is weighed and balanced " + (assembler ? "with" : "without") + " its Physics Assembler, which has done its job once the "
                    + "vehicle is assembled: tell the player to break it then and keep it. The vehicle stays in one piece, and any Physics "
                    + "Assembler placed on it later takes it apart again, and puts it back together");
        if (air) air(body, rpm, out, faults, notes);
        else if (sub) sub(body, rpm, out, faults, notes);
        else if (water) boat(body, rpm, out, faults, notes, false);
        else if (land && !winged) land(body, rpm, out, faults, notes);
        else if (props) {
            // Propellers or wings alone: a boat if one of them is a water propeller, else judged as an aircraft.
            air(body, rpm, out, faults, notes);
        }
        if (getter instanceof net.minecraft.server.level.ServerLevel level) drive(body, rpm, level, faults);
        links(body, faults);
        if (model) wayRound(body, rpm, faults);
        if (model) held(body, faults);
        pieces(blocks, model, faults, notes);
        // Aircraft must look built: no part hanging loose with a gap round it, no sky showing through the hull.
        if (air || (props && !water && !sub)) Integrity.check(blocks, getter, model, faults, notes);
        // Low weight under the deck keeps a long truck on its wheels; a ship or an aircraft balances by its shape.
        if (model && !(land && !winged && !air && !water && !sub)) ballast(blocks, getter, faults);
        boatEngines(blocks, getter, faults);
        controls(blocks, getter, faults);
        PlayerCheck.vehicle(blocks, body.ceiling, air || land || (props && !water && !sub), open, !air && !water && !sub,
                faults, notes);
        FuelCheck.check(blocks, air || water || sub, faults, notes);
        DoorCheck.powered(blocks, getter, faults, notes);
        // Redstone Links carry a console's keys (a Control Stand's, a Lectern Controller's) to what they stand beside.
        boolean redstone = blocks.values().stream().anyMatch(s -> s.isSignalSource() || id(s).contains("throttle_lever")
                || id(s).equals("create:redstone_link"));
        if (redstone) {
            boolean wire = blocks.values().stream().anyMatch(s -> s.is(net.minecraft.world.level.block.Blocks.REDSTONE_WIRE)
                    || s.is(net.minecraft.world.level.block.Blocks.REPEATER) || id(s).contains("redstone_link"));
            List<String> unpowered = new ArrayList<>();
            for (Map.Entry<BlockPos, BlockState> e : blocks.entrySet()) {
                String id = id(e.getValue());
                if (wire || !(id.equals("aeronautics:adjustable_burner") || isThruster(id))) continue;
                boolean near = false;
                for (BlockPos q : BlockPos.betweenClosed(e.getKey().offset(-2, -2, -2), e.getKey().offset(2, 2, 2))) {
                    BlockState s = blocks.get(q);
                    if (s != null && (s.isSignalSource() || id(s).contains("throttle_lever"))) near = true;
                }
                if (!near) unpowered.add(e.getValue().getBlock().getName().getString() + " at " + xyz(e.getKey()));
            }
            if (!unpowered.isEmpty()) notes.add("no lever, Throttle Lever or wire reaches " + String.join(", ", unpowered)
                    + "; each needs a redstone signal to work, so give it one");
        }
        if (!redstone && blocks.values().stream().anyMatch(s -> id(s).equals("aeronautics:adjustable_burner") || isThruster(id(s))))
            faults.add("nothing gives its burners or thrusters a redstone signal, and they do nothing without one: put a Throttle "
                    + "Lever or lever on board next to them (the signal strength sets how hard they work)");
        if (model && blocks.values().stream().noneMatch(s -> id(s).equals("simulated:physics_assembler")))
            notes.add("it needs a Physics Assembler (with the blocks glued) to become a moving ship");
        for (String n : notes) out.append("- ").append(n).append(".\n");
        if (faults.isEmpty()) out.append("- Nothing here stops it working.\n");
        else for (String f : faults) out.append("- PROBLEM: ").append(f).append(".\n");
        return new BuildCheck.Report(out.toString().trim(), faults);
    }

    /**
     * Super Glue only takes blocks that share a face: its selection grows face to face from the first block, and a
     * selection with blocks that touch the rest only along an edge or at a corner is refused ("Selected blocks must be
     * connected"). So every piece of a ship has to share a face with the rest.
     */
    private static void pieces(Map<BlockPos, BlockState> blocks, boolean model, List<String> faults, List<String> notes) {
        Set<BlockPos> left = new HashSet<>();
        blocks.forEach((p, s) -> {
            // The Physics Assembler comes out later, so nothing may hang on by it alone.
            if (!s.isAir() && !isAssembler(s) && !(s.getBlock() instanceof net.minecraft.world.level.block.LiquidBlock)) left.add(p);
        });
        List<List<BlockPos>> found = new ArrayList<>();
        while (!left.isEmpty()) {
            BlockPos start = left.iterator().next();
            left.remove(start);
            List<BlockPos> piece = new ArrayList<>(List.of(start));
            ArrayDeque<BlockPos> todo = new ArrayDeque<>(piece);
            while (!todo.isEmpty()) {
                BlockPos p = todo.poll();
                for (int dx = -1; dx <= 1; dx++)
                    for (int dy = -1; dy <= 1; dy++)
                        for (int dz = -1; dz <= 1; dz++) {
                            BlockPos q = p.offset(dx, dy, dz);
                            // The Physics Assembler also takes along what touches only by an edge or a corner when one Super
                            // Glue box holds both, or by an edge when both are envelope, which sticks to itself: balloons of rings,
                            // each one in from the last, were printed, assembled and flew.
                            if (Math.abs(dx) + Math.abs(dy) + Math.abs(dz) != 1 && !(left.contains(q) && (Math.abs(dx) + Math.abs(dy) + Math.abs(dz) == 2 && blocks.get(p).is(ENVELOPE) && blocks.get(q).is(ENVELOPE)
                                    || BlockData.glue().stream().anyMatch(g -> g.isInside(p) && g.isInside(q))))) continue;
                            if (left.remove(q)) {
                                piece.add(q);
                                todo.add(q);
                            }
                        }
            }
            found.add(piece);
        }
        if (found.size() < 2) return;
        found.sort((a, b) -> b.size() - a.size());
        List<String> rest = new ArrayList<>();
        for (int i = 1; i < Math.min(found.size(), 4); i++)
            rest.add(found.get(i).size() + " block" + (found.get(i).size() == 1 ? "" : "s") + " at " + xyz(found.get(i).get(0)));
        String text = String.format(Locale.ROOT, "it is in %d pieces that don't share a face (the main one %d blocks; %s%s): Super "
                + "Glue joins only blocks that touch face to face, and refuses a selection where blocks touch the rest only "
                + "diagonally (along an edge or at a corner), so a stepped or diagonal hull can't be glued as it is; fill the "
                + "steps so each block shares a face with the next (stairs and slabs work), and give a balloon posts or a frame "
                + "down to the deck", found.size(),
                found.get(0).size(), String.join("; ", rest), found.size() > 4 ? "; and more" : "");
        if (model) faults.add(text);
        else notes.add(text.replace("it is in", "the marked build is in"));
    }

    private static final net.minecraft.tags.TagKey<net.minecraft.world.level.block.Block> ENVELOPE = net.minecraft.tags.TagKey.create(
            net.minecraft.core.registries.Registries.BLOCK, net.minecraft.resources.ResourceLocation.parse("aeronautics:envelope"));

    /** The horizontal axis most of its propellers, thrusters and Boat Engines push along; null when none push sideways. */
    private static Direction.Axis driveAxis(List<Part> parts) {
        int x = 0, z = 0;
        for (Part p : parts) {
            if (!isPropeller(p.id) && !isThruster(p.id) && !isSmartThruster(p.id) && !p.id.equals("create_high_seas:boat_engine")
                    && !p.id.equals("create_submarine:submarine_propeller")) continue;
            Direction f = facing(p.state);
            if (f == null) continue;
            if (f.getAxis() == Direction.Axis.X) x++;
            else if (f.getAxis() == Direction.Axis.Z) z++;
        }
        return x == z ? null : x > z ? Direction.Axis.X : Direction.Axis.Z;
    }

    /**
     * Each propeller's or driven wheel's drive line against the engines on it: Create stops a whole network when what it turns draws more stress
     * than its sources give (a Portable Engine 2048 at its 32 RPM, whatever the gears do to the speed), so an engine that
     * isn't on the line, or one too few, leaves the propellers standing still. A Wheel Mount draws 16 per RPM, all a Stirling
     * Engine gives (three of the first four trucks the book drew had two engines for four driven wheels, and never moved).
     */
    private static void drive(Body b, Map<BlockPos, Float> rpm, net.minecraft.server.level.ServerLevel level, List<String> faults) {
        Map<BlockPos, Part> at = new java.util.HashMap<>();
        for (Part p : b.parts) at.put(p.pos, p);
        Set<BlockPos> done = new HashSet<>();
        for (Part p : b.parts) {
            boolean wheels = p.id.equals(WHEEL_MOUNT);
            if (!isPropeller(p.id) && !wheels || done.contains(p.pos) || rpm.getOrDefault(p.pos, 0f) == 0) continue;
            Set<BlockPos> line = BuildCheck.network(b.blocks, level, p.pos);
            done.addAll(line);
            double need = 0, give = 0;
            List<String> props = new ArrayList<>(), mounts = new ArrayList<>();
            int engines = 0;
            for (BlockPos q : line) {
                BlockState s = b.blocks.get(q);
                if (s == null) continue;
                float r = Math.abs(rpm.getOrDefault(q, 0f));
                String id = id(s);
                if (isPropeller(id) && at.containsKey(q)) {
                    need += propellerStress(b, at.get(q), rpm);
                    props.add(xyz(q));
                } else if (id.equals(WHEEL_MOUNT)) {
                    need += WHEEL_STRESS * r;
                    mounts.add(xyz(q));
                } else if (!id.equals("simulated:swivel_bearing")) {
                    // A Swivel Bearing draws on its rim's line, not on the shaft through it (measured: a skiff's two engines
                    // turned a fan that takes all 4096 of theirs through one).
                    need += com.simibubi.create.api.stress.BlockStressValues.getImpact(s.getBlock()) * r;
                }
                double cap = com.simibubi.create.api.stress.BlockStressValues.getCapacity(s.getBlock());
                if (cap <= 0 && id.endsWith("portable_engine")) cap = 64;
                if (cap <= 0 && id.endsWith("stirling_engine")) cap = 16;
                if (cap > 0 && r > 0) {
                    give += cap * r;
                    engines++;
                }
            }
            if (need <= give + 1) continue;
            if (props.isEmpty()) {
                if (engines == 0) continue; // turned by something whose strength isn't known
                faults.add(String.format(Locale.ROOT, "the %d wheel mount%s driven at %s draw%s about %.0f stress units with the rest of "
                        + "that line, but the %d engine%s on it give%s %.0f, so Create stalls the line and no wheel turns: a driven "
                        + "Wheel Mount draws 16 per RPM, all that one Stirling Engine gives (a Portable Engine gives 2048), so put "
                        + "one Stirling Engine on the line for each driven wheel, drive fewer wheels, or gear them slower",
                        mounts.size(), mounts.size() == 1 ? "" : "s", String.join(", ", mounts), mounts.size() == 1 ? "s" : "", need,
                        engines, engines == 1 ? "" : "s", engines == 1 ? "s" : "", give));
                continue;
            }
            int more = (int) Math.ceil((need - give) / 2048);
            faults.add(String.format(Locale.ROOT, "the propeller%s at %s draw%s about %.0f stress units, but the %d engine%s on %s "
                    + "drive line give%s %.0f, so Create stalls the whole line and nothing turns: put %d more Portable Engine%s on "
                    + "that same line (each gives 2048 at any gearing; its front must meet a shaft end or a cogwheel's axle), or "
                    + "draw less (fewer sails, or a lower gear)", props.size() == 1 ? "" : "s", String.join(", ", props),
                    props.size() == 1 ? "s" : "", need, engines, engines == 1 ? "" : "s", props.size() == 1 ? "its" : "their",
                    engines == 1 ? "s" : "", give, more, more == 1 ? "" : "s"));
        }
    }

    private static final String WHEEL_MOUNT = "offroad:wheel_mount", LINK = "create:redstone_link";
    /** Stress a driven Wheel Mount draws per RPM. */
    private static final double WHEEL_STRESS = 16;

    /** Whether {@code s} is a Redstone Link set to receive. */
    private static boolean receives(BlockState s) {
        return s.getBlock() instanceof com.simibubi.create.content.redstone.link.RedstoneLinkBlock
                && s.getValue(com.simibubi.create.content.redstone.link.RedstoneLinkBlock.RECEIVER);
    }

    /** The two items a link is tuned to, "" for a slot left empty. */
    private static List<String> tuned(CompoundTag t) {
        return List.of(t.getCompound("FrequencyFirst").getString("id"), t.getCompound("FrequencyLast").getString("id"));
    }

    /**
     * Redstone Links with nobody at the other end: all senders and no receiver (a truck was drawn with 14 of them, and
     * nothing on it steered or stopped), or a frequency only one end is tuned to.
     */
    private static void links(Body b, List<String> faults) {
        List<BlockPos> send = new ArrayList<>(), receive = new ArrayList<>();
        StringBuilder others = new StringBuilder();
        for (Map.Entry<BlockPos, BlockState> e : b.blocks.entrySet()) {
            if (id(e.getValue()).equals(LINK)) (receives(e.getValue()) ? receive : send).add(e.getKey());
            else if (sends(id(e.getValue()))) others.append(id(e.getValue())).append(BlockData.at(e.getKey()));
        }
        if (send.size() > 1 && receive.isEmpty() && others.isEmpty()) {
            faults.add(String.format(Locale.ROOT, "all %d Redstone Links send and none receives, so no signal arrives anywhere: the link "
                    + "beside a wheel, lever or button sends, and the one at the part it works must be a receiver "
                    + "([receiver=true])", send.size()));
            return;
        }
        if (!BlockData.known()) return;
        // A console drawn without its modules gets them, and their frequencies, from the player.
        boolean fitted = others.isEmpty() || java.util.stream.Stream.concat(send.stream(), receive.stream())
                .flatMap(p -> tuned(BlockData.at(p)).stream()).anyMatch(i -> !i.isEmpty() && others.indexOf(i) >= 0);
        if (!fitted) return;
        for (boolean from : new boolean[] {true, false}) {
            Set<List<String>> there = new HashSet<>();
            for (BlockPos p : from ? receive : send) there.add(tuned(BlockData.at(p)));
            Map<List<String>, List<String>> lone = new java.util.LinkedHashMap<>();
            for (BlockPos p : from ? send : receive) {
                List<String> f = tuned(BlockData.at(p));
                // Slots left empty are the player's to fill; a console or linked lever names its frequencies in its own data.
                if (f.get(0).isEmpty() && f.get(1).isEmpty() || there.contains(f)) continue;
                if (!others.isEmpty() && f.stream().allMatch(i -> others.indexOf(i) >= 0)) continue;
                lone.computeIfAbsent(f, k -> new ArrayList<>()).add(xyz(p));
            }
            lone.forEach((f, at) -> faults.add("the Redstone Link" + (at.size() == 1 ? "" : "s") + " at " + String.join(", ", at)
                    + (from ? " send" : " listen") + (at.size() == 1 ? "s" : "") + " on " + String.join(" + ", f.stream().filter(i -> !i.isEmpty()).toList())
                    + ", but no " + (from ? "receiver" : "sender") + " is tuned to that: give both ends the same two items"));
        }
    }

    /** The way a Physics Assembler holds on: the direction of the block that carries it. */
    private static Direction holds(BlockState s) {
        if (!s.hasProperty(BlockStateProperties.ATTACH_FACE) || !s.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) return null;
        return switch (s.getValue(BlockStateProperties.ATTACH_FACE)) {
            case FLOOR -> Direction.DOWN;
            case CEILING -> Direction.UP;
            case WALL -> s.getValue(BlockStateProperties.HORIZONTAL_FACING).getOpposite();
        };
    }

    /**
     * A Physics Assembler held by nothing of the vehicle's own takes the ground, or nothing at all: neither the laid-out
     * airships nor the planes could be assembled as they were drawn. ({@link Standing} judges every other block.)
     */
    private static void held(Body b, List<String> faults) {
        for (Map.Entry<BlockPos, BlockState> e : b.blocks.entrySet()) {
            BlockPos at = e.getKey();
            Direction d = isAssembler(e.getValue()) ? holds(e.getValue()) : null;
            if (d == null || b.blocks.containsKey(at.relative(d))) continue;
            faults.add("the Physics Assembler at " + xyz(at) + " is held by "
                    + (d == Direction.DOWN && at.getY() <= b.minY ? "the ground under it" : "nothing (no block at " + xyz(at.relative(d)) + ")")
                    + ", not by the vehicle, so using it doesn't take the vehicle along: put it on top of a floor block, on a wall "
                    + "(face=wall, facing away from that wall) or under a ceiling (face=ceiling) of the vehicle");
        }
    }

    /** The way the pilot looks ahead: out from a control stand, or over a Steering Wheel, which faces them; null when nothing says. */
    private static Direction view(Body b) {
        Direction look = looks(b);
        if (look != null) return look;
        for (Part p : b.parts) {
            Direction f = facing(p.state);
            if (!p.id.equals("simulated:steering_wheel") || f == null || !f.getAxis().isHorizontal()) continue;
            if (look != null && look != f.getOpposite()) return null;
            look = f.getOpposite();
        }
        return look;
    }

    /** Whether a wrench has set the propeller, or its bearing's value panel ("Push air when clockwise"), to push the other way. */
    private static boolean reversed(Part p) {
        if (p.id.endsWith("propeller_bearing")) return BlockData.known() && BlockData.at(p.pos).getInt("ScrollValue") == 1;
        BlockState s = p.state;
        return s.getProperties().stream().anyMatch(q -> q.getName().equals("reversed")
                && q instanceof net.minecraft.world.level.block.state.properties.BooleanProperty bp && s.getValue(bp));
    }

    /**
     * Whether its drive and its wheel work the right way round. A propeller turned at a positive speed pushes toward the
     * negative end of its axis (north, west, down) whichever way it faces, and a driven wheel at a positive speed rolls
     * south or west; a Steering Wheel turned right swings what hangs astern the right way when the Swivel Bearing's cogwheel
     * turns against the wheel (an odd number of cogwheels between them). Every craft that ran on the test server agrees; the
     * airships laid out before them flew backwards and turned left for right.
     */
    private static void wayRound(Body b, Map<BlockPos, Float> rpm, List<String> faults) {
        Direction bow = view(b);
        double ahead = 0, all = 0, up = 0, rotors = 0;
        List<String> props = new ArrayList<>(), lifters = new ArrayList<>();
        for (Part p : b.parts) {
            float r = rpm.getOrDefault(p.pos, 0f);
            Direction f = facing(p.state);
            boolean wheel = p.id.equals(WHEEL_MOUNT);
            if (r == 0 || f == null || !wheel && !isPropeller(p.id)) continue;
            Direction.Axis axis = f.getAxis();
            boolean minus = r > 0 != reversed(p);
            if (wheel) minus = r > 0 == (axis == Direction.Axis.Z);
            // What a wheel's axle lies along is not the way it rolls.
            if (wheel) axis = axis == Direction.Axis.X ? Direction.Axis.Z : Direction.Axis.X;
            Direction push = Direction.fromAxisAndDirection(axis, minus ? Direction.AxisDirection.NEGATIVE : Direction.AxisDirection.POSITIVE);
            double force = Math.abs(r) * (p.id.endsWith("propeller_bearing") ? 0.2 * Math.pow(sails(b, p.pos, f), 1.5) : 1);
            if (axis.isVertical()) {
                rotors += force;
                up += push == Direction.UP ? force : -force;
                if (push == Direction.DOWN) lifters.add(xyz(p.pos));
            } else if (bow != null && axis == bow.getAxis()) {
                all += force;
                ahead += push == bow ? force : -force;
                if (push != bow) props.add(xyz(p.pos));
            }
        }
        if (ahead < -0.2 * all) faults.add("it drives backwards: what turns at " + String.join(", ", props.subList(0, Math.min(6, props.size())))
                + " pushes away from the way the pilot looks (" + bow.getName() + "). Turn that line the other way round: the opposite sign on "
                + "its Rotation Speed Controller's speed, one cogwheel more or less, or the engine turned round");
        if (up < -0.2 * rotors) faults.add("its lifting propellers push down: turn the line at " + String.join(", ", lifters.subList(0, Math.min(6, lifters.size())))
                + " the other way round (the opposite sign on its Rotation Speed Controller's speed, or one cogwheel more or less)");
        if (bow == null || b.level == null) return;
        for (Part w : b.parts) {
            // Measured on wheels standing on a floor.
            if (!w.id.equals("simulated:steering_wheel") || !w.state.getProperties().stream().anyMatch(q -> q.getName().equals("on_floor")
                    && Boolean.TRUE.equals(w.state.getValue(q)))) continue;
            for (Part p : b.parts) {
                Direction f = facing(p.state);
                if (!p.id.equals("simulated:swivel_bearing") || f == null || !f.getAxis().isVertical()
                        || !b.blocks.containsKey(p.pos.relative(f))) continue;
                double turn = BuildCheck.gearing(b.blocks, b.level, w.pos, p.pos), fore = forward(b, bow, p.cx(), p.cz());
                if (turn != 0 && Math.abs(fore) > 2 && turn > 0 == fore < 0) faults.add("its Steering Wheel works the wrong way round: "
                        + "turned right it swings what is on the Swivel Bearing at " + xyz(p.pos) + " so that the craft turns left. Put "
                        + "one cogwheel more or one less between the wheel and the bearing's cogwheel");
            }
        }
    }

    /** Blocks besides links that send or take link signals. */
    private static boolean sends(String id) {
        return id.startsWith("aeroworks:") || id.contains("link") || id.contains("controller") || id.contains("computer")
                || id.contains("flight");
    }

    /** " (+z)" and so on: a way named by the model's axis. */
    private static String axis(Direction d) {
        return " (" + (d.getAxisDirection() == Direction.AxisDirection.POSITIVE ? "+" : "-") + d.getAxis().getName() + ")";
    }

    /** Whether the vehicle check looks at these blocks at all: they hold something that floats, flies, drives or pushes. */
    static boolean vehicle(Map<BlockPos, BlockState> blocks) {
        for (BlockState s : blocks.values()) {
            String id = id(s);
            if (id.equals("create_submarine:oxygene_diffuser") || id.endsWith(":hull_controller") || id.equals("create_submarine:ballast_tank")
                    || id.equals("create_high_seas:boat_engine") || id.equals("create_submarine:submarine_propeller")
                    || id.equals("create_submarine:water_thruster") || id.equals("aeronauticswinds:keel") || id.equals("aeronauticswinds:rudder")
                    || id.equals("create_high_seas:rudder") || s.is(HIGH_SEAS_SAILS) || id.equals("aeronautics:adjustable_burner")
                    || id.equals("aeronautics:steam_vent") || s.is(LEVITITE) || id.equals("offroad:wheel_mount")
                    || isPropeller(id) || isThruster(id) || isSmartThruster(id) || liftScalar(s) > 0) return true;
        }
        return false;
    }

    /**
     * Fills the corner steps of a vehicle model so every block shares a face with the rest, as Super Glue needs: where two
     * pieces touch only along an edge, the empty cell between them on the inner side of the curve (the one with more blocks
     * around it, so a rounded envelope keeps its outline) takes the block around it; a touch at a single corner first gets
     * one cell to turn it into an edge. Gaps wider than that are left for the check to name. Returns the cells filled.
     */
    static List<BlockPos> closeSteps(Map<BlockPos, BlockState> cells, int sx, int sy, int sz) {
        List<BlockPos> added = new ArrayList<>();
        if (!vehicle(cells)) return added;
        java.util.function.Predicate<BlockPos> inBox = q -> q.getX() >= 0 && q.getY() >= 0 && q.getZ() >= 0 && q.getX() < sx
                && q.getY() < sy && q.getZ() < sz;
        java.util.function.Predicate<BlockPos> open = q -> inBox.test(q) && !cells.containsKey(q);
        for (int pass = 0; pass < 96; pass++) {
            Map<BlockPos, Integer> label = labels(cells);
            if (new HashSet<>(label.values()).size() < 2) break;
            Set<Long> edges = edgePairs(label);
            java.util.TreeSet<BlockPos> candidates = new java.util.TreeSet<>(java.util.Comparator.<BlockPos>comparingInt(q -> q.getY())
                    .thenComparingInt(q -> q.getZ()).thenComparingInt(q -> q.getX()));
            for (BlockPos p : label.keySet()) for (Direction d : Direction.values()) if (open.test(p.relative(d))) candidates.add(p.relative(d));
            List<BlockPos> ranked = new ArrayList<>();
            Map<BlockPos, Integer> score = new java.util.HashMap<>();
            for (BlockPos c : candidates) {
                if (overBurner(cells, c)) continue;
                Set<Integer> faces = new HashSet<>();
                for (Direction d : Direction.values()) {
                    Integer l = label.get(c.relative(d));
                    if (l != null) faces.add(l);
                }
                boolean joins = faces.size() >= 2;
                // Or it turns a corner touch into an edge one: a block of another piece meets it along an edge.
                boolean steps = false;
                if (!joins && faces.size() == 1) {
                    int own = faces.iterator().next();
                    for (int dx = -1; dx <= 1 && !steps; dx++)
                        for (int dy = -1; dy <= 1 && !steps; dy++)
                            for (int dz = -1; dz <= 1 && !steps; dz++) {
                                if (Math.abs(dx) + Math.abs(dy) + Math.abs(dz) != 2) continue;
                                Integer l = label.get(c.offset(dx, dy, dz));
                                if (l != null && l != own && !edges.contains(pair(own, l))) steps = true;
                            }
                }
                if (!joins && !steps) continue;
                int around = 0;
                for (BlockPos q : BlockPos.betweenClosed(c.offset(-1, -1, -1), c.offset(1, 1, 1))) if (label.containsKey(q)) around++;
                score.put(c, around + (joins ? 1000 : 0));
                ranked.add(c);
            }
            // Highest score first; the candidates came in a fixed order, and the sort keeps it among equals.
            ranked.sort((a, b) -> score.get(b) - score.get(a));
            BlockPos best = null;
            BlockState fill = null;
            for (BlockPos c : ranked) {
                fill = fillFor(cells, c);
                if (fill != null) {
                    best = c;
                    break;
                }
            }
            if (best == null || added.size() >= 48) break;
            cells.put(best, fill);
            added.add(best);
        }
        return added;
    }

    /** A cell in a burner's or steam vent's open column: a block there would become the balloon's roof over it. */
    private static boolean overBurner(Map<BlockPos, BlockState> cells, BlockPos c) {
        for (BlockPos q = c.below(); q.getY() >= 0; q = q.below()) {
            BlockState s = cells.get(q);
            if (s == null || s.isAir()) continue;
            String id = id(s);
            return id.equals("aeronautics:adjustable_burner") || id.equals("aeronautics:steam_vent");
        }
        return false;
    }

    /** Face-connected pieces of the solid blocks, by number. */
    private static Map<BlockPos, Integer> labels(Map<BlockPos, BlockState> cells) {
        Map<BlockPos, Integer> label = new java.util.HashMap<>();
        int n = 0;
        for (Map.Entry<BlockPos, BlockState> e : cells.entrySet()) {
            BlockState s = e.getValue();
            if (s.isAir() || s.getBlock() instanceof net.minecraft.world.level.block.LiquidBlock || label.containsKey(e.getKey())) continue;
            ArrayDeque<BlockPos> todo = new ArrayDeque<>(List.of(e.getKey()));
            label.put(e.getKey(), n);
            while (!todo.isEmpty()) {
                BlockPos p = todo.poll();
                for (Direction d : Direction.values()) {
                    BlockPos q = p.relative(d);
                    BlockState qs = cells.get(q);
                    if (qs == null || qs.isAir() || qs.getBlock() instanceof net.minecraft.world.level.block.LiquidBlock || label.containsKey(q)) continue;
                    label.put(q, n);
                    todo.add(q);
                }
            }
            n++;
        }
        return label;
    }

    /** The pairs of pieces that already meet along an edge somewhere (one cell there joins them, no corner step needed). */
    private static Set<Long> edgePairs(Map<BlockPos, Integer> label) {
        Set<Long> out = new HashSet<>();
        for (Map.Entry<BlockPos, Integer> e : label.entrySet()) {
            BlockPos p = e.getKey();
            for (int dx = -1; dx <= 1; dx++)
                for (int dy = -1; dy <= 1; dy++)
                    for (int dz = -1; dz <= 1; dz++) {
                        if (Math.abs(dx) + Math.abs(dy) + Math.abs(dz) != 2) continue;
                        Integer l = label.get(p.offset(dx, dy, dz));
                        if (l != null && !l.equals(e.getValue())) out.add(pair(e.getValue(), l));
                    }
        }
        return out;
    }

    private static long pair(int a, int b) {
        return ((long) Math.min(a, b) << 32) | Math.max(a, b);
    }

    /**
     * The block a filled step takes: the commonest plain full block beside it, else the commonest of the nearest ones (a
     * step between two cogs takes the casing or hull around them); never a machine or container.
     */
    private static BlockState fillFor(Map<BlockPos, BlockState> cells, BlockPos at) {
        for (int r = 1; r <= 64; r++) {
            Map<BlockState, Integer> full = new java.util.TreeMap<>(java.util.Comparator.comparing(BlockState::toString));
            for (Map.Entry<BlockPos, BlockState> e : cells.entrySet()) {
                BlockPos p = e.getKey();
                int d = Math.abs(p.getX() - at.getX()) + Math.abs(p.getY() - at.getY()) + Math.abs(p.getZ() - at.getZ());
                if (d != r) continue;
                BlockState s = e.getValue();
                if (s.isAir() || s.getBlock() instanceof net.minecraft.world.level.block.EntityBlock
                        || !s.isCollisionShapeFullBlock(EmptyBlockGetter.INSTANCE, p)) continue;
                full.merge(s, 1, Integer::sum);
            }
            if (!full.isEmpty()) return java.util.Collections.max(full.entrySet(), Map.Entry.comparingByValue()).getKey();
        }
        return null;
    }

    // ---------- the body: mass, inertia, shape ----------

    private static final class Body {
        final List<Part> parts;
        final double m, cx, cy, cz;
        final int minX, minY, minZ, maxX, maxY, maxZ, lenX, lenZ, height;
        final Map<BlockPos, BlockState> blocks;
        /** The long horizontal axis: a hull's keel line. */
        final Direction.Axis keel;
        /** The highest it climbs, once the flight sums have worked it out (NaN for what doesn't fly). */
        double ceiling = Double.NaN;
        /** The world the blocks stand in (or a model's), for following drive lines; null when there is none. */
        net.minecraft.server.level.ServerLevel level;

        Body(List<Part> parts, double m, double cx, double cy, double cz, Map<BlockPos, BlockState> blocks, Direction.Axis drive) {
            this.parts = parts;
            this.m = m;
            this.cx = cx;
            this.cy = cy;
            this.cz = cz;
            this.blocks = blocks;
            int x0 = Integer.MAX_VALUE, y0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, y1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
            for (Part p : parts) {
                x0 = Math.min(x0, p.pos.getX());
                y0 = Math.min(y0, p.pos.getY());
                z0 = Math.min(z0, p.pos.getZ());
                x1 = Math.max(x1, p.pos.getX());
                y1 = Math.max(y1, p.pos.getY());
                z1 = Math.max(z1, p.pos.getZ());
            }
            minX = x0;
            minY = y0;
            minZ = z0;
            maxX = x1;
            maxY = y1;
            maxZ = z1;
            lenX = x1 - x0 + 1;
            lenZ = z1 - z0 + 1;
            height = y1 - y0 + 1;
            // What drives it along sets its keel line, even where pods or outriggers make it wider than it is long.
            keel = drive != null ? drive : lenX >= lenZ ? Direction.Axis.X : Direction.Axis.Z;
        }

        /** Moment of inertia about the vertical axis through the centre of mass (each block a unit cube). */
        double iYaw() {
            double i = 0;
            for (Part p : parts) i += p.mass * (1 / 6.0 + sq(p.cx() - cx) + sq(p.cz() - cz));
            return i;
        }

        /** About the keel line through the centre of mass: the axis a hull heels around. */
        double iRoll() {
            double i = 0;
            for (Part p : parts) i += p.mass * (1 / 6.0 + sq(lateral(p.cx(), p.cz())) + sq(p.cy() - cy));
            return i;
        }

        /** About the line across the keel through the centre of mass: the axis a hull trims (pitches) around. */
        double iPitch() {
            double i = 0;
            for (Part p : parts) i += p.mass * (1 / 6.0 + sq(along(p.cx(), p.cz())) + sq(p.cy() - cy));
            return i;
        }

        /** Offset across the keel from the centre of mass. */
        double lateral(double x, double z) {
            return keel == Direction.Axis.X ? z - cz : x - cx;
        }

        /** Offset along the keel from the centre of mass. */
        double along(double x, double z) {
            return keel == Direction.Axis.X ? x - cx : z - cz;
        }

        boolean solid(BlockPos p) {
            BlockState s = blocks.get(p);
            return s != null && !s.getCollisionShape(EmptyBlockGetter.INSTANCE, p).isEmpty();
        }

        long count(String id) {
            return parts.stream().filter(p -> p.id.equals(id)).count();
        }
    }

    // ---------- floating: draft, heel ----------

    /** Something that floats: a hull block (Sable) or a hold cell (High Seas), with the lift it gives fully under. */
    private record Floater(double x, double y, double z, double lift, double wetVolume) {
    }

    private static List<Floater> floaters(Body b, boolean holds) {
        List<Floater> list = new ArrayList<>();
        for (Part p : b.parts) if (p.shell && p.vol > 0) list.add(new Floater(p.cx(), p.cy(), p.cz(), WATER * p.vol, 1));
        if (!holds) return list;
        List<BlockPos> cells = holdCells(b);
        for (BlockPos c : cells) list.add(new Floater(c.getX() + 0.5, c.getY() + 0.5, c.getZ() + 0.5, HOLD, 0));
        for (double[] f : holdFloors(b, cells)) list.add(new Floater(f[0], f[1], f[2], HOLD * f[3], 0));
        return list;
    }

    /**
     * The open part of each partial block (a slab floor, a stair) that opens onto a hold cell and nowhere else outside
     * the hold, as {x, y, z, volume}: the same air HighSeasHoldFloorsMixin lifts.
     */
    private static List<double[]> holdFloors(Body b, List<BlockPos> cells) {
        Set<BlockPos> hold = new HashSet<>(cells), seen = new HashSet<>();
        List<double[]> out = new ArrayList<>();
        for (BlockPos c : cells)
            for (Direction d : Direction.values()) {
                BlockPos p = c.relative(d);
                BlockState s = b.blocks.get(p);
                if (s == null || hold.contains(p) || !seen.add(p) || !b.solid(p)) continue;
                VoxelShape shape = s.getCollisionShape(EmptyBlockGetter.INSTANCE, p);
                if (Block.isShapeFullBlock(shape)) continue;
                double[] open = openPart(shape);
                boolean leaks = false;
                for (Direction e : Direction.values()) {
                    BlockPos n = p.relative(e);
                    if (!hold.contains(n) && !b.solid(n) && opens(shape, e)) leaks = true;
                }
                if (open[3] > 0 && opens(shape, d.getOpposite()) && !leaks)
                    out.add(new double[] {p.getX() + open[0], p.getY() + open[1], p.getZ() + open[2], open[3]});
                else seen.remove(p);
            }
        return out;
    }

    /** {centre x, y, z within the cell, volume} of the part of a cell a collision shape leaves open (8^3 samples). */
    private static double[] openPart(VoxelShape shape) {
        List<AABB> boxes = shape.toAabbs();
        double sx = 0, sy = 0, sz = 0;
        int open = 0;
        for (int i = 0; i < 512; i++) {
            double x = ((i >> 6) + 0.5) / 8, y = ((i >> 3 & 7) + 0.5) / 8, z = ((i & 7) + 0.5) / 8;
            if (boxes.stream().anyMatch(a -> a.contains(x, y, z))) continue;
            open++;
            sx += x;
            sy += y;
            sz += z;
        }
        return open == 0 ? new double[] {0.5, 0.5, 0.5, 0} : new double[] {sx / open, sy / open, sz / open, open / 512.0};
    }

    /** Whether any of a shape's face on side d is open. */
    private static boolean opens(VoxelShape shape, Direction d) {
        double w = d.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 1 - 1e-3 : 1e-3;
        for (int u = 0; u < 8; u++)
            for (int v = 0; v < 8; v++) {
                double a = (u + 0.5) / 8, c = (v + 0.5) / 8;
                Vec3 q = switch (d.getAxis()) {
                    case X -> new Vec3(w, a, c);
                    case Y -> new Vec3(a, w, c);
                    case Z -> new Vec3(a, c, w);
                };
                if (shape.toAabbs().stream().noneMatch(box -> box.contains(q))) return true;
            }
        return false;
    }

    /** High Seas' hold: an open cell with the hull somewhere west, east, north and south of it and a floor below. */
    private static List<BlockPos> holdCells(Body b) {
        List<BlockPos> cells = new ArrayList<>();
        for (int x = b.minX + 1; x < b.maxX; x++)
            for (int z = b.minZ + 1; z < b.maxZ; z++)
                for (int y = b.minY + 1; y <= b.maxY; y++) {
                    BlockPos p = new BlockPos(x, y, z);
                    if (b.solid(p) || b.blocks.containsKey(p) && !b.blocks.get(p).getFluidState().isEmpty()) continue;
                    if (ray(b, p, Direction.WEST) && ray(b, p, Direction.EAST) && ray(b, p, Direction.NORTH) && ray(b, p, Direction.SOUTH)
                            && ray(b, p, Direction.DOWN)) cells.add(p);
                }
        return cells;
    }

    private static boolean ray(Body b, BlockPos from, Direction d) {
        BlockPos p = from.relative(d);
        while (p.getX() >= b.minX && p.getX() <= b.maxX && p.getY() >= b.minY && p.getY() <= b.maxY && p.getZ() >= b.minZ && p.getZ() <= b.maxZ) {
            if (b.solid(p)) return true;
            p = p.relative(d);
        }
        return false;
    }

    /** How much of a unit cube centred at height y sits below water at h. */
    private static double under(double y, double h) {
        return Math.max(0, Math.min(1, h - (y - 0.5)));
    }

    /**
     * Height of a floater's centre with the hull heeled by a (radians, about the keel line) and trimmed by p (about the
     * line across it, both through the centre of mass); positive p raises the end ahead along the keel (+x or +z).
     */
    private static double tilted(Body b, Floater f, double a, double p) {
        return b.cy + b.lateral(f.x, f.z) * Math.sin(a) + b.along(f.x, f.z) * Math.sin(p) + (f.y - b.cy) * Math.cos(a) * Math.cos(p);
    }

    /** Lift at waterline h, the floaters heeled by angle a (radians) about the keel line through the centre of mass. */
    private static double lift(Body b, List<Floater> fl, double h, double a) {
        return lift(b, fl, h, a, 0);
    }

    private static double lift(Body b, List<Floater> fl, double h, double a, double p) {
        double sum = 0;
        for (Floater f : fl) sum += f.lift * under(tilted(b, f, a, p), h);
        return sum;
    }

    /** The waterline the weight settles at, or NaN when everything under still can't hold it up. */
    private static double waterline(Body b, List<Floater> fl, double a) {
        return waterline(b, fl, a, 0);
    }

    private static double waterline(Body b, List<Floater> fl, double a, double p) {
        double reach = b.height + Math.max(b.lenX, b.lenZ) + 2;
        double lo = b.minY - reach, hi = b.maxY + reach, need = G * b.m;
        if (lift(b, fl, hi, a, p) < need) return Double.NaN;
        for (int i = 0; i < 50; i++) {
            double mid = (lo + hi) / 2;
            if (lift(b, fl, mid, a, p) < need) lo = mid;
            else hi = mid;
        }
        return hi;
    }

    /** Righting arm at heel a: positive pushes it back upright, negative tips it further. */
    private static double rightingArm(Body b, List<Floater> fl, double a) {
        double h = waterline(b, fl, a);
        if (Double.isNaN(h)) return Double.NaN;
        double torque = 0, cos = Math.cos(a), sin = Math.sin(a);
        for (Floater f : fl) {
            double l = b.lateral(f.x, f.z), v = f.y - b.cy;
            double lift = f.lift * under(b.cy + l * sin + v * cos, h);
            torque += lift * (l * cos - v * sin);
        }
        return -torque / (G * b.m);
    }

    private static double wetVolume(Body b, List<Floater> fl, double h) {
        double v = 0;
        for (Floater f : fl) v += f.wetVolume * under(f.y, h);
        return v;
    }

    /** Σ 1.7·V·r² about the vertical axis: water resisting a turn. */
    private static double wetTurnDrag(Body b, List<Floater> fl, double h) {
        double c = 0;
        for (Floater f : fl) c += WATER_DRAG * f.wetVolume * under(f.y, h) * (sq(f.x - b.cx) + sq(f.z - b.cz));
        return c;
    }

    // ---------- boats ----------

    private static void boat(Body b, Map<BlockPos, Float> rpm, StringBuilder out, List<String> faults, List<String> notes, boolean quiet) {
        List<Floater> fl = floaters(b, true);
        long holds = fl.stream().filter(f -> f.wetVolume == 0 && f.lift == HOLD).count();
        double h = waterline(b, fl, 0);
        if (Double.isNaN(h)) {
            faults.add(String.format(Locale.ROOT, "it sinks: fully under water its hull and hold lift at most %.0f against a "
                    + "weight of %.0f (each outer hull block lifts 10.5 x its volume, each open hold cell 16.5; air sealed "
                    + "inside solid walls lifts nothing, and buried blocks only weigh)", lift(b, fl, b.maxY + 50, 0), G * b.m));
            return;
        }
        // Freeboard to the top of the hold walls (masts and cabins above don't keep water out).
        double hullTop = b.maxY + 1;
        if (holds > 0) {
            hullTop = b.minY;
            for (BlockPos c : holdCells(b)) hullTop = Math.max(hullTop, c.getY() + 1);
        }
        double draft = h - b.minY, freeboard = hullTop - h;
        double immersedHold = 0;
        for (Floater f : fl) if (f.wetVolume == 0 && f.lift == HOLD) immersedHold += under(f.y, h);
        double wet = Math.min(1, immersedHold / 8);
        out.append(String.format(Locale.ROOT, "- Floats with %.1f blocks under water and %.1f of hull above (%d hold cells give "
                + "High Seas lift).\n", draft, freeboard, holds));
        if (freeboard < 0.6) faults.add(String.format(Locale.ROOT, "it rides with only %.1f blocks above the water: the deck "
                + "is awash and any wave or turn floods it; make the hull lighter or the hold bigger", freeboard));
        stability(b, fl, wet, holds > 0, out, faults);
        trim(b, fl, wet, holds > 0, hullTop, out, faults, notes);

        double vWet = wetVolume(b, fl, h);
        Thrusts t = waterThrust(b, rpm, h, faults, notes);
        if (t.list.isEmpty() && t.sailTarget <= 0 && t.windPanels == 0) {
            faults.add("nothing drives it: add a Boat Engine (with its tiller), Submarine Propellers under the waterline, "
                    + "or sails");
            return;
        }
        double force = t.forward();
        double v = 0;
        if (force > 0) {
            // Thrust = High Seas hull drag along the keel + Sable's damping + water on the wet blocks.
            double a = force / b.m, k = DAMP + WATER_DRAG * vWet / b.m;
            v = solveBoat(a, wet, k);
            // A Submarine Propeller pushes less the faster it goes, nothing at its own stream's speed (driven: 4.3 and 8.2
            // blocks/s at 32 and 64 RPM, where the full push gives 7.2 and 12.2).
            double cap = 0;
            for (Thrust th : t.list) if (th.what.contains("Submarine Propeller"))
                cap = Math.max(cap, SCREW_STREAM * Math.abs(rpm.getOrDefault(th.at, 0f)));
            if (cap > 0) for (int i = 0; i < 40; i++) {
                double push = 0;
                for (Thrust th : t.list) push += th.what.contains("Submarine Propeller") ? th.force * Math.max(0, 1 - v / cap) : th.force;
                v += 0.4 * (solveBoat(Math.min(force, push) / b.m, wet, k) - v);
            }
        }
        double sailV = t.sailTarget;
        if (t.windPanels > 0) {
            // Winds & Weather cloth pushes it along at up to about the wind's speed: 3 to 7 blocks/s at sea level, 5 typical.
            // Full push needs canvas on about 3.5% of its blocks.
            double capture = Math.min(1, t.windPanels / (0.035 * b.parts.size()));
            sailV = Math.max(sailV, 5 * (0.3 + 0.7 * Math.sqrt(capture)));
            if (capture < 1) notes.add(String.format(Locale.ROOT, "it carries %d sail cloth blocks; about %.0f would catch the "
                    + "full wind", t.windPanels, Math.ceil(0.035 * b.parts.size())));
        }
        double top = Math.max(v, sailV);
        if (force > 0) out.append(String.format(Locale.ROOT, "- Top speed under power about %.1f blocks/s (%s).\n", v, t.describe()));
        if (t.sailTarget > 0) out.append(String.format(Locale.ROOT, "- Under High Seas sails about %.1f blocks/s with the wind "
                + "behind (less across it, none into it).\n", t.sailTarget));
        if (t.windPanels > 0) out.append("- Winds & Weather sails push it at up to about the wind's speed (3 to 7 blocks/s at "
                + "sea level, about 5 typical)" + (b.count("aeronauticswinds:keel") > 0 ? "; its keel lets it sail across the wind"
                : "; with no keel it only runs downwind") + ".\n");
        judgeSpeed(top, BOAT_BAD, BOAT_SLOW, "boat", faults, notes);
        // Sails set along the hull (jib, mainsail) need the rudder block to know which way is ahead: without one it sailed backwards.
        long along = 0, across = 0;
        for (Part p : b.parts) {
            if (!p.state.is(HIGH_SEAS_SAILS) || !p.state.hasProperty(BlockStateProperties.AXIS)) continue;
            if (p.state.getValue(BlockStateProperties.AXIS) == b.keel) across++;
            else along++;
        }
        if (along > across && b.count("create_high_seas:rudder") == 0) faults.add("its sails stand along the hull (a jib or mainsail) "
                + "and it has no High Seas Rudder, so it sails backwards: put a High Seas Rudder block at the stern");

        // Turning: the engine's side push at its propeller, or rudders, against the water and High Seas' yaw damping.
        double iy = b.iYaw(), damp = (0.6 * wet + DAMP) * iy + wetTurnDrag(b, fl, h);
        double q = 0;
        String how = null;
        for (Thrust th : t.list) {
            if (!th.what.equals("Boat Engine")) continue;
            double arm = Math.abs(b.along(th.at.getX() + 0.5, th.at.getZ() + 0.5)) + 0.4;
            q = Math.max(q, 0.45 * v * b.m * arm);
            how = "the Boat Engine's tiller";
        }
        double rudderQ = rudderTorque(b, rpm, Math.max(top, 1), faults);
        if (rudderQ > q) {
            q = rudderQ;
            how = "its rudder";
        }
        double blades = bladeTorque(b, Math.max(top, 1));
        if (blades > q) {
            q = blades;
            how = "its rudder, which the Steering Wheel swings on its Swivel Bearing";
        }
        double diff = differential(b, t.list);
        if (diff > q) {
            q = diff;
            how = "running its propellers unevenly";
        }
        // Measured on a 15-long plank boat at full speed: 31°/s where the sums give 69, the hull sliding sideways through
        // the turn; so half.
        turn(q * TURN_SLIP, damp, how, faults, notes, out, "boat");
    }

    /** How fast the water behind a Submarine Propeller runs, blocks/s per RPM. */
    private static final double SCREW_STREAM = 0.3;

    /** Solve a = (0.25 + 0.055 v) v wet + k v for v (High Seas keel drag plus linear drag). */
    private static double solveBoat(double a, double wet, double k) {
        double qa = 0.055 * wet, qb = 0.25 * wet + k;
        if (qa < 1e-9) return a / qb;
        return (-qb + Math.sqrt(qb * qb + 4 * qa * a)) / (2 * qa);
    }

    /** The heel test: tip it 10° and 25° and see which way the water turns it. */
    private static void stability(Body b, List<Floater> fl, double wet, boolean highSeas, StringBuilder out, List<String> faults) {
        double iRoll = b.iRoll();
        StringBuilder line = new StringBuilder("- Heeled over, the water turns it ");
        String bad = null;
        for (int deg : new int[] {10, 25}) {
            double a = Math.toRadians(deg), gz = rightingArm(b, fl, a);
            if (Double.isNaN(gz)) {
                bad = "heeled " + deg + "° it no longer floats";
                break;
            }
            // High Seas pushes a boat with a wet hold back upright (4 rad/s² at full tilt, taken here as growing with sin).
            double tip = -gz * G * b.m / iRoll, help = highSeas ? 4 * wet * Math.sin(a) : 0;
            line.append(deg == 10 ? "" : ", ").append(String.format(Locale.ROOT, "%s at %d° (righting arm %.2f blocks%s)",
                    gz >= 0 ? "back upright" : "further over", deg, gz, highSeas && gz < 0 ? ", High Seas' self-righting "
                            + (help >= tip ? "holds it" : "can't hold it") : ""));
            if (gz < 0 && help < tip && bad == null)
                bad = String.format(Locale.ROOT, "it capsizes: heeled %d° the water pushes it further over (centre of mass %.1f "
                        + "blocks above the keel is too high for a hull %d wide); widen the hull, or move heavy blocks down",
                        deg, b.cy - b.minY, b.keel == Direction.Axis.X ? b.lenZ : b.lenX);
        }
        out.append(line).append(".\n");
        if (bad != null) faults.add(bad);
    }

    /**
     * How it sits at rest: the trim (fore and aft) and list (side to side) where the lift of the wet blocks and hold cells
     * lines up with the centre of mass, with High Seas' self-righting (4 x wet rad/s² at full tilt) pulling toward level.
     */
    private static void trim(Body b, List<Floater> fl, double wet, boolean highSeas, double hullTop, StringBuilder out,
            List<String> faults, List<String> notes) {
        double help = highSeas ? 4 * wet : 0;
        double pitch = rest(b, fl, true, help * b.iPitch()), list = rest(b, fl, false, help * b.iRoll());
        Direction bow = bow(b);
        // The ends of the keel and the sides, named from the bow when it has one.
        Direction plus = b.keel == Direction.Axis.X ? Direction.EAST : Direction.SOUTH;
        Direction side = b.keel == Direction.Axis.X ? Direction.SOUTH : Direction.EAST;
        String ahead = bow == null ? plus.getName() + " end" : "bow", behind = bow == null ? plus.getOpposite().getName() + " end" : "stern";
        double up = bow == null || bow == plus ? 1 : -1; // + when a positive pitch raises the end named first
        String plusSide = bow == null ? side.getName() + " side" : (bow.getClockWise() == side ? "starboard" : "port");
        String minusSide = bow == null ? side.getOpposite().getName() + " side" : plusSide.equals("starboard") ? "port" : "starboard";
        // With the model's own axis, so a fix in blocks ("slide it toward the stern") says which way that is.
        ahead += axis(bow == null ? plus : bow);
        behind += axis(bow == null ? plus.getOpposite() : bow.getOpposite());
        plusSide += axis(side);
        minusSide += axis(side.getOpposite());
        if (Double.isNaN(pitch) || Math.abs(pitch) > Math.toRadians(40)) {
            faults.add(String.format(Locale.ROOT, "it doesn't float level fore and aft: its weight sits so far toward one end "
                    + "that it tips onto its %s and stands on end; move heavy blocks toward the middle, or give that end more hull",
                    centreOfLift(b, fl)[0] * up > 0 ? behind : ahead));
            return;
        }
        if (Double.isNaN(list) || Math.abs(list) > Math.toRadians(40)) {
            faults.add("it doesn't float level side to side: its weight is so far off the middle that it rolls onto its side; "
                    + "balance heavy blocks across it");
            return;
        }
        double pd = Math.toDegrees(pitch) * up, ld = Math.toDegrees(list);
        String trimText = Math.abs(pd) < 0.25 ? "level fore and aft" : String.format(Locale.ROOT, "%s %.1f° down", pd > 0 ? behind : ahead, Math.abs(pd));
        String listText = Math.abs(ld) < 0.25 ? "level side to side" : String.format(Locale.ROOT, "%.1f° down to %s", Math.abs(ld), ld > 0 ? minusSide : plusSide);
        out.append("- At rest with nobody aboard it sits ").append(trimText).append(" and ").append(listText);
        // Weight to move to level it: lift centre minus centre of mass along each axis, times mass.
        double[] off = centreOfLift(b, fl);
        List<String> fix = new ArrayList<>();
        if (Math.abs(pd) >= 0.25) fix.add(String.format(Locale.ROOT, "%.0f mass x blocks toward the %s", Math.abs(off[0]) * b.m, pd > 0 ? ahead : behind));
        if (Math.abs(ld) >= 0.25) fix.add(String.format(Locale.ROOT, "%.0f mass x blocks toward %s", Math.abs(off[1]) * b.m, ld > 0 ? plusSide : minusSide));
        if (!fix.isEmpty()) out.append(" (its weight and lift are off by ").append(String.join(", ", fix)).append("; level it "
                + "with the hull's own shape and layout: a fuller, wider hull under the heavy end, or the engine room, cargo and "
                + "cabin moved toward the high end; a plank weighs 0.5)");
        out.append(".\n");
        // The low end's freeboard at that trim.
        double h = waterline(b, fl, list, pitch);
        if (!Double.isNaN(h) && Math.abs(pd) >= 0.25) {
            double lo = Double.MAX_VALUE;
            for (Part p : b.parts) {
                double a = b.along(p.cx(), p.cz());
                lo = Math.min(lo, b.cy + a * Math.sin(pitch) + (hullTop - b.cy) * Math.cos(pitch) - h);
            }
            if (lo < 0.6) faults.add(String.format(Locale.ROOT, "trimmed %.1f° %s down at rest, its %s sits only %.1f blocks above "
                    + "the water: it ships water there; move weight toward the %s", Math.abs(pd), pd > 0 ? behind : ahead,
                    pd > 0 ? behind : ahead, Math.max(0, lo), pd > 0 ? ahead : behind));
        }
        if (Math.abs(pd) >= TRIM_BAD) faults.add(String.format(Locale.ROOT, "it sits %.1f° %s down at rest: move weight toward "
                + "the %s until it sits level", Math.abs(pd), pd > 0 ? behind : ahead, pd > 0 ? ahead : behind));
        else if (Math.abs(pd) >= TRIM_NOTE) notes.add(String.format(Locale.ROOT, "it sits %.1f° %s down at rest, which shows; a "
                + "level hull looks and rides better", Math.abs(pd), pd > 0 ? behind : ahead));
        if (Math.abs(ld) >= TRIM_BAD) faults.add(String.format(Locale.ROOT, "it lists %.1f° to %s at rest: balance its weight "
                + "across it", Math.abs(ld), ld > 0 ? minusSide : plusSide));
        else if (Math.abs(ld) >= TRIM_NOTE) notes.add(String.format(Locale.ROOT, "it lists %.1f° to %s at rest, which shows",
                Math.abs(ld), ld > 0 ? minusSide : plusSide));
    }

    /** Where the hull's lift centres at level against the centre of mass: {along the keel, across it}, in blocks. */
    private static double[] centreOfLift(Body b, List<Floater> fl) {
        double h = waterline(b, fl, 0), sum = 0, a = 0, l = 0;
        for (Floater f : fl) {
            double w = f.lift * under(f.y, h);
            sum += w;
            a += w * b.along(f.x, f.z);
            l += w * b.lateral(f.x, f.z);
        }
        return sum <= 0 ? new double[2] : new double[] {a / sum, l / sum};
    }

    /**
     * The trim (pitch true) or heel angle, radians, at which the water's turning push on the hull balances High Seas'
     * pull toward level ({@code righting} x sin of the angle); positive raises the + end of the keel or the + side. NaN
     * when nothing within 45° balances it.
     */
    private static double rest(Body b, List<Floater> fl, boolean pitch, double righting) {
        double step = Math.toRadians(0.25), max = Math.toRadians(45);
        double m0 = moment(b, fl, 0, pitch, righting);
        if (Double.isNaN(m0)) return Double.NaN;
        if (Math.abs(m0) < 1e-9) return 0;
        double dir = Math.signum(m0), prev = 0;
        for (double x = step; x <= max + 1e-9; x += step) {
            double m = moment(b, fl, dir * x, pitch, righting);
            if (Double.isNaN(m)) return Double.NaN;
            if (Math.signum(m) != dir) {
                double lo = prev, hi = x;
                for (int i = 0; i < 30; i++) {
                    double mid = (lo + hi) / 2, mm = moment(b, fl, dir * mid, pitch, righting);
                    if (Double.isNaN(mm) || Math.signum(mm) != dir) hi = mid;
                    else lo = mid;
                }
                return dir * (lo + hi) / 2;
            }
            prev = x;
        }
        return Double.NaN;
    }

    /** The turning push raising the + end (pitch) or + side at angle x, less High Seas' self-righting. */
    private static double moment(Body b, List<Floater> fl, double x, boolean pitch, double righting) {
        double a = pitch ? 0 : x, p = pitch ? x : 0, h = waterline(b, fl, a, p);
        if (Double.isNaN(h)) return Double.NaN;
        double torque = 0, cos = Math.cos(x), sin = Math.sin(x);
        for (Floater f : fl) {
            double r = pitch ? b.along(f.x, f.z) : b.lateral(f.x, f.z), v = f.y - b.cy;
            torque += f.lift * under(tilted(b, f, a, p), h) * (r * cos - v * sin);
        }
        return torque - righting * sin;
    }

    /** The end of the keel its Steering Wheel stands toward, at least 1.5 blocks from the middle; null without one. */
    private static Direction helmEnd(Body b) {
        for (Part p : b.parts) {
            if (!p.id.equals("simulated:steering_wheel")) continue;
            double along = b.keel == Direction.Axis.X ? p.cx() - b.cx : p.cz() - b.cz;
            if (Math.abs(along) < 1.5) continue;
            return b.keel == Direction.Axis.X ? along > 0 ? Direction.EAST : Direction.WEST : along > 0 ? Direction.SOUTH : Direction.NORTH;
        }
        return null;
    }

    /** The way it goes ahead: its Boat Engine's facing, else its propellers' or thrusters'; null when nothing says. */
    private static Direction bow(Body b) {
        for (String id : new String[] {"create_high_seas:boat_engine", "create_submarine:submarine_propeller", "create_submarine:water_thruster"})
            for (Part p : b.parts) {
                Direction f = facing(p.state);
                if (p.id.equals(id) && f != null && f.getAxis() == b.keel) return f;
            }
        return null;
    }

    // ---------- submarines ----------

    private static void sub(Body b, Map<BlockPos, Float> rpm, StringBuilder out, List<String> faults, List<String> notes) {
        List<Floater> fl = floaters(b, false);
        double buoyancy = lift(b, fl, b.maxY + 50, 0), wNet = G * b.m - buoyancy;
        long tanks = b.count("create_submarine:ballast_tank");
        out.append(String.format(Locale.ROOT, "- Fully under water it weighs %.0f and its hull lifts %.0f (net %s %.0f); %d "
                + "Ballast Tank%s.\n", G * b.m, buoyancy, wNet > 0 ? "down" : "up", Math.abs(wNet), tanks, tanks == 1 ? "" : "s"));
        if (tanks == 0) faults.add("no Ballast Tanks: a submarine dives and surfaces only with them");
        else {
            // A tank pushes the sub toward a target climb or sink rate with 240 force per (b/s) of error, at most 2 of it.
            if (480 * tanks <= wNet)
                faults.add(String.format(Locale.ROOT, "it can't surface: %d tank%s push up at most %d against a net weight of %.0f; "
                        + "add tanks (each about 480) or lighten the hull", tanks, tanks == 1 ? "" : "s", 480 * tanks, wNet));
            if (wNet < 0 && 48 * tanks <= -wNet)
                faults.add(String.format(Locale.ROOT, "it can't dive from rest: it floats with %.0f to spare and full tanks pull "
                        + "down only %d from a standstill; add tanks or weight", -wNet, 48 * tanks));
            if (wNet > 480 * tanks * 0.5) notes.add("it is heavy for its tanks, so it drops fast with full tanks (the tanks can't "
                    + "slow a fall beyond 2 blocks/s)");
        }
        // Deep Seas: each tank drives about 75 mass up or down (its ballastLiftPerTank).
        long need = (long) Math.ceil(b.m / 75);
        if (tanks > 0 && tanks < need)
            faults.add(String.format(Locale.ROOT, "too few Ballast Tanks for its weight: each one dives and lifts about 75 mass, so "
                    + "%.0f mass needs %d and it has %d; add tanks (in the roof) or lighten it", b.m, need, tanks));
        Set<BlockPos> wet = sea(b);
        ballast(b, rpm, tanks, need, out, faults, notes);
        oxygen(b, rpm, faults, notes);
        crew(b, wet, faults, notes);
        depth(b, wet, out, notes);

        double vWet = 0;
        for (Floater f : fl) vWet += f.wetVolume;
        Thrusts t = waterThrust(b, rpm, Double.POSITIVE_INFINITY, faults, notes);
        Direction ahead = t.ahead();
        submergedTrim(b, fl, ahead, out, faults, notes);
        if (t.list.isEmpty()) {
            if (faults.stream().noneMatch(x -> x.contains("isn't turning")))
                faults.add("nothing drives it under water: add Submarine Propellers (best as a 2x2 or 3x3 square), a Water "
                        + "Thruster, or a Boat Engine");
            return;
        }
        // On the surface the tanks ride at the waterline (they push it up until their middles reach it).
        double hSurf = surfaceLine(b);
        if (!Double.isNaN(hSurf)) {
            Thrusts top = waterThrust(b, rpm, hSurf, new ArrayList<>(), new ArrayList<>());
            if (top.forward() < 0.5 * t.forward())
                faults.add(String.format(Locale.ROOT, "on the surface its tanks float it with the waterline at height %.1f, so its "
                        + "propellers sit above the water and it can barely move until it dives: put the Ballast Tanks in the roof "
                        + "so the hull and propellers stay under", hSurf - b.minY));
        }
        Direction helm = helmEnd(b);
        if (ahead != null && helm != null && ahead != helm)
            faults.add("it goes " + (ahead == helm.getOpposite() ? "stern first" : "sideways") + ": its propellers push toward the "
                    + ahead.getName() + " but the helm faces the " + helm.getName() + "; wrench the propellers to reversed (or turn "
                    + "their shafts the other way) so they push the bow ahead");
        // Measured in a pool: a 450-mass sub made 2.25 blocks/s on 3072 of push and 4.8 on 15552, so the water's drag
        // grows with the square of speed, about 1.45 x mass x v^2.
        double v = Math.sqrt(t.forward() / (1.45 * b.m));
        FIGURES.get().put("subSpeed", v);
        // Push below or above the centre of mass tips the bow up or down while it drives (measured: a 3x3 square each
        // side 0.8 blocks under it pitched a sub 26 degrees bow up and drove it to the surface).
        double push = 0, py = 0;
        for (Thrust th : t.list)
            if (th.dir == ahead) {
                push += th.force;
                py += th.force * t.pushY.getOrDefault(th, th.at.getY() + 0.5);
            }
        if (push > 0) {
            double dy = py / push - b.cy, k = 0;
            for (Floater fv : fl) k += fv.lift * Math.max(0, fv.y - b.cy);
            // Half the bare lever's lean: the pool's sub leaned 5.6° with its 3x3 squares 0.2 blocks high (this gives 7°)
            // and 26° and rising with them 0.8 low (this gives 25°).
            double tilt = Math.toDegrees(Math.atan2(0.5 * push * Math.abs(dy), Math.max(1, k + 0.8 * b.iPitch())));
            FIGURES.get().put("subDrivePitch", tilt);
            // The tanks still hold its depth through a few degrees; past ten it drives itself up or down.
            if (tilt >= 2 * TRIM_BAD)
                faults.add(String.format(Locale.ROOT, "its propellers push %.1f blocks %s its centre of mass, so at speed it tips "
                        + "about %.0f° bow %s and %s: set them level with the middle of the hull's weight", Math.abs(dy),
                        dy < 0 ? "under" : "over", tilt, dy < 0 ? "up" : "down", dy < 0 ? "climbs" : "dives"));
            else if (tilt >= 2 * TRIM_NOTE) notes.add(String.format(Locale.ROOT, "at full speed it tips about %.0f° bow %s, which "
                    + "the tanks hold against", tilt, dy < 0 ? "up" : "down"));
        }
        out.append(String.format(Locale.ROOT, "- Top speed under water about %.1f blocks/s (%s).\n", v, t.describe()));
        judgeSpeed(v, SUB_BAD, SUB_SLOW, "submarine", faults, notes);
        double iy = b.iYaw(), damp = DAMP * iy + 0.7 * iy + wetTurnDrag(b, fl, Double.POSITIVE_INFINITY);
        double rq = rudderTorque(b, rpm, Math.max(v, 1), faults), dq = differential(b, t.list);
        double q = Math.max(rq, dq);
        String how = q == 0 ? null : rq >= dq ? "its rudder" : "running its propellers unevenly";
        // A wheel that swings a rudder steers with it, however hard one side's propellers could turn the ship.
        double blades = bladeTorque(b, Math.max(v, 1));
        if (blades > 0 && (blades > q || !sideControls(b))) {
            q = blades;
            how = "its rudder, which the Steering Wheel swings on its Swivel Bearing";
        }
        for (Thrust th : t.list) {
            if (!th.what.equals("Boat Engine")) continue;
            double eq = 0.45 * v * b.m * (Math.abs(b.along(th.at.getX() + 0.5, th.at.getZ() + 0.5)) + 0.4);
            if (eq > q) {
                q = eq;
                how = "the Boat Engine's tiller";
            }
        }
        // Measured in a pool: one side's 3x3 square alone turned a 460-mass sub 24°/s under water, a 2x2 square about 6°/s;
        // about 2.3 times what Sable's damping alone gives.
        turn(q * TURN_SLIP * 2.3, damp, how, faults, notes, out, "submarine");
        if ("running its propellers unevenly".equals(how)) steering(b, null, faults, notes, out);
        if (b.count("aeronauticswinds:rudder") > 0)
            faults.add("a Winds & Weather Rudder on a submarine spins and tilts it at the surface (measured: about 3 blocks/s round "
                    + "and 20° over); steer it with a 2x2 propeller square each side, slowed one side at a time from the wheel");
        List<Thrust> side = new ArrayList<>();
        for (Thrust th : t.list) if (th.dir.getAxis().isHorizontal()) side.add(th);
        throttle(b, side, faults, notes, out);
    }

    /** Height of the waterline when surfaced: the middle of its Ballast Tanks (they lift it until their middles reach it). */
    private static double surfaceLine(Body b) {
        double y = 0;
        int n = 0;
        for (Part p : b.parts)
            if (p.id.equals("create_submarine:ballast_tank")) {
                y += p.pos.getY() + 0.5;
                n++;
            }
        return n == 0 ? Double.NaN : y / n;
    }

    /**
     * Filling and emptying the tanks: a Pump Controller (run by an Onboard Computer at the helm, which holds a depth) piped to
     * the tanks and to a Ballast Vent. It moves about 9.7 mB/s per RPM at the computer's fast setting (two thirds on normal,
     * a third on slow); a tank holds 8000 mB, and a surfaced sub starts down only once they are over half full (they float
     * at about a third).
     */
    private static void ballast(Body b, Map<BlockPos, Float> rpm, long tanks, long need, StringBuilder out, List<String> faults,
            List<String> notes) {
        if (tanks == 0) return;
        List<Part> ctrls = new ArrayList<>(), pumps = new ArrayList<>();
        for (Part p : b.parts) {
            if (p.id.equals("create_submarine:pump_controller")) ctrls.add(p);
            if (p.id.equals("create:mechanical_pump")) pumps.add(p);
        }
        boolean computer = b.count("create_submarine:command_sub") > 0;
        double flow = 0;
        boolean piped = false;
        for (Part c : ctrls) {
            Set<String> net = pipeNet(b, c.pos);
            if (!net.contains("create_submarine:ballast_tank")) {
                faults.add("the Pump Controller at " + xyz(c.pos) + " isn't piped to the Ballast Tanks: a Fluid Pipe from one side of it "
                        + "to a tank, and from the other to a Ballast Vent in the hull's floor");
                continue;
            }
            if (!net.contains("create_submarine:ballast_vent"))
                faults.add("the Pump Controller at " + xyz(c.pos) + " has no Ballast Vent on its pipes, so it has no sea water to fill "
                        + "the tanks from or empty them into: pipe it to a Ballast Vent set in the hull's floor");
            piped = true;
            float r = Math.abs(rpm.getOrDefault(c.pos, 0f));
            if (r == 0) faults.add("the Pump Controller at " + xyz(c.pos) + " isn't turning: give it an engine of its own");
            flow += 9.7 * r;
        }
        if (ctrls.isEmpty()) {
            if (pumps.stream().noneMatch(p -> pipeNet(b, p.pos).contains("create_submarine:ballast_tank")))
                faults.add("nothing fills or empties the tanks: a Pump Controller piped to the tanks and to a Ballast Vent, run by an "
                        + "Onboard Computer at the helm, dives and surfaces it");
            else faults.add("a plain Mechanical Pump fills the tanks only one way and nothing at the helm says how deep: use a Pump "
                    + "Controller with an Onboard Computer at the helm, which pumps either way to hold the depth the pilot sets");
            return;
        }
        if (!computer)
            faults.add("no Onboard Computer: without one the Pump Controller is a plain one-way pump and nothing holds a depth; put "
                    + "an Onboard Computer at the helm (it links to the sub's Pump Controllers itself)");
        if (!piped || flow == 0) return;
        double start = 0.17 * 8000 * tanks / flow, full = 0.5 * 8000 * tanks / flow;
        FIGURES.get().put("subDiveStart", start);
        out.append(String.format(Locale.ROOT, "- Ballast: %d tank%s (it needs %d for its weight); the Pump Controller%s about "
                + "%.0f mB/s on the computer's fast setting, so from the surface it starts down after about %.0f s and empties them in "
                + "about %.0f s.\n", tanks, tanks == 1 ? "" : "s", need, ctrls.size() == 1 ? " moves" : "s move", flow, start, full));
        if (start > 120)
            faults.add(String.format(Locale.ROOT, "it takes about %.0f s to start diving: the pumps move %.0f mB/s into %d tanks of "
                    + "8000 mB; use fewer tanks (it needs %d) or run the Pump Controller faster (gear it up)", start, flow, tanks, need));
        else if (start > 60) notes.add(String.format(Locale.ROOT, "it takes about %.0f s to start diving from the surface", start));
    }

    /**
     * Air: Deep Seas treats a build as a submarine only while an Oxygen Diffuser runs (a redstone signal and oxygen in it);
     * otherwise it is a boat, which floods inside and tilts under water. Oxygen comes from an Electrolyzer (a Shaft in its
     * module slot, turning, water piped in, switched on), pumped through pipes to the Diffuser. Both break themselves when a
     * block sits on top of them.
     */
    private static void oxygen(Body b, Map<BlockPos, Float> rpm, List<String> faults, List<String> notes) {
        List<Part> diff = new ArrayList<>(), elec = new ArrayList<>();
        for (Part p : b.parts) {
            if (p.id.equals("create_submarine:oxygene_diffuser")) diff.add(p);
            if (p.id.equals("create_submarine:electrolyzer")) elec.add(p);
        }
        if (b.count("create_submarine:hull_controller") > 0) return;
        if (diff.isEmpty()) {
            faults.add("no Oxygen Diffuser: Deep Seas counts it as a submarine only while a running Diffuser fills it with air, so "
                    + "without one it is a boat that floods inside and tilts under water. Give it an Electrolyzer (a Shaft in its "
                    + "module slot, turned by an engine) making oxygen from sea water, pumped through pipes to a Diffuser with a "
                    + "lever beside it");
            return;
        }
        for (Part p : diff) {
            BlockState up = b.blocks.get(p.pos.above());
            if (up != null && !up.canBeReplaced()) faults.add("the Oxygen Diffuser at " + xyz(p.pos) + " has " + up.getBlock().getName().getString()
                    + " on top, and it breaks itself when its top isn't clear: keep the block above it empty (a lever goes beside it)");
            if (!powered(b, p.pos)) faults.add("the Oxygen Diffuser at " + xyz(p.pos) + " has no redstone signal, and it only runs "
                    + "with one: put a lever beside it");
            Set<String> net = pipeNet(b, p.pos);
            if (!net.contains("create_submarine:electrolyzer"))
                faults.add("nothing pipes oxygen to the Oxygen Diffuser at " + xyz(p.pos) + ": pipe it from an Electrolyzer through a "
                        + "Mechanical Pump");
        }
        for (Part p : elec) {
            BlockState up = b.blocks.get(p.pos.above());
            if (up != null && !up.canBeReplaced()) faults.add("the Electrolyzer at " + xyz(p.pos) + " has " + up.getBlock().getName().getString()
                    + " on top, and it breaks itself when its top isn't clear: keep the block above it empty");
            if (rpm.getOrDefault(p.pos, 0f) == 0) faults.add("the Electrolyzer at " + xyz(p.pos) + " isn't turning: it makes power "
                    + "from rotation (a Shaft in its module slot), so give it an engine");
            Set<String> net = pipeNet(b, p.pos);
            if (!net.contains("create_submarine:ballast_vent"))
                faults.add("the Electrolyzer at " + xyz(p.pos) + " gets no water: pipe it through a Mechanical Pump from a Ballast Vent "
                        + "in the hull's floor");
            if (!net.contains("create:mechanical_pump"))
                faults.add("no Mechanical Pump moves water into the Electrolyzer at " + xyz(p.pos) + " or oxygen out to the Diffuser");
        }
        mixedPipes(b, faults);
        if (!diff.isEmpty() && elec.isEmpty() && faults.stream().noneMatch(x -> x.contains("pipes oxygen")))
            faults.add("nothing makes oxygen: add an Electrolyzer");
        notes.add("tell the player to put a Shaft in each Electrolyzer's module slot and switch it on in its screen, and to flip the "
                + "Diffuser's lever before diving (the sub counts as a submarine only once the Diffuser has air to give)");
    }

    /** Whether the pipe, pump or valve at pos opens to d. A plain Fluid Pipe joins whatever it touches at the next block update. */
    private static boolean pipeOpens(Body b, BlockPos pos, Direction d) {
        BlockState s = b.blocks.get(pos);
        if (s == null) return false;
        if (id(s).equals("create:fluid_pipe")) return true;
        var side = net.minecraft.world.level.block.PipeBlock.PROPERTY_BY_DIRECTION.get(d);
        if (s.hasProperty(side)) return s.getValue(side);
        if (s.hasProperty(BlockStateProperties.FACING) && !id(s).endsWith("fluid_valve")) return s.getValue(BlockStateProperties.FACING).getAxis() == d.getAxis();
        return !s.hasProperty(BlockStateProperties.AXIS) || s.getValue(BlockStateProperties.AXIS) == d.getAxis();
    }

    /**
     * A pipe that carries sea water and also opens onto an Oxygen Diffuser: the pump draws the oxygen back out of the
     * Diffuser, the two fluids meet in that pipe and Create destroys it, about 20 seconds after the Electrolyzer starts.
     */
    private static void mixedPipes(Body b, List<String> faults) {
        java.util.function.Predicate<BlockPos> pipe = p -> {
            BlockState s = b.blocks.get(p);
            return s != null && id(s).startsWith("create:") && (id(s).endsWith("pipe") || id(s).equals("create:fluid_valve"));
        };
        Set<BlockPos> water = new HashSet<>();
        ArrayDeque<BlockPos> todo = new ArrayDeque<>();
        for (Part p : b.parts) {
            if (p.id.equals("create_submarine:ballast_vent") || p.id.equals("create_submarine:ballast_tank")) todo.add(p.pos);
        }
        while (!todo.isEmpty()) {
            BlockPos p = todo.poll();
            boolean from = pipe.test(p);
            BlockState at = b.blocks.get(p);
            boolean pump = at != null && id(at).equals("create:mechanical_pump");
            for (Direction d : Direction.values()) {
                if (from && !pipeOpens(b, p, d) || pump && at.getValue(BlockStateProperties.FACING) != d) continue;
                BlockPos n = p.relative(d);
                BlockState s = b.blocks.get(n);
                if (s == null) continue;
                // A Mechanical Pump takes water in at its back only and pushes it out ahead.
                boolean on = pipe.test(n) ? pipeOpens(b, n, d.getOpposite())
                        : id(s).equals("create:mechanical_pump") && s.getValue(BlockStateProperties.FACING) == d;
                if (on && water.add(n)) todo.add(n);
            }
        }
        for (BlockPos p : water) {
            if (!pipe.test(p)) continue;
            for (Direction d : Direction.values()) {
                BlockState s = b.blocks.get(p.relative(d));
                if (s == null || !id(s).equals("create_submarine:oxygene_diffuser") || !pipeOpens(b, p, d)) continue;
                faults.add("the sea water pipe at " + xyz(p) + " also touches the Oxygen Diffuser at " + xyz(p.relative(d))
                        + ": water and oxygen meet in it and the pipe bursts soon after the Electrolyzer is switched on. Route it "
                        + "a block away, or make that one an Encased Fluid Pipe open only along its own run");
            }
        }
    }

    /** Whether a lever, button, redstone block or torch, or a Redstone Link powers the block at pos. */
    private static boolean powered(Body b, BlockPos pos) {
        for (Direction d : Direction.values()) {
            BlockState s = b.blocks.get(pos.relative(d));
            if (s == null) continue;
            String id = id(s);
            if (id.equals("minecraft:lever") || id.endsWith("_button") || id.equals("minecraft:redstone_block")
                    || id.contains("redstone_torch") || id.equals("create:redstone_link") || id.equals("minecraft:redstone_wire")
                    || id.equals("minecraft:comparator") || id.equals("minecraft:repeater")) return true;
        }
        return false;
    }

    /** The ids of everything joined to pos by fluid pipes and pumps (pos's own neighbours included). */
    private static Set<String> pipeNet(Body b, BlockPos start) {
        Set<String> ids = new HashSet<>();
        Set<BlockPos> seen = new HashSet<>(List.of(start));
        ArrayDeque<BlockPos> todo = new ArrayDeque<>(List.of(start));
        while (!todo.isEmpty()) {
            BlockPos p = todo.poll();
            for (Direction d : Direction.values()) {
                BlockPos n = p.relative(d);
                BlockState s = b.blocks.get(n);
                if (s == null || !seen.add(n)) continue;
                String id = id(s);
                ids.add(id);
                // Pipes, pumps and valves carry it on; the Electrolyzer passes water in and oxygen out; tanks share water.
                if (id.contains("pipe") || id.contains("pump") || id.contains("valve") || id.equals("create_submarine:electrolyzer")
                        || id.equals("create_submarine:ballast_tank")) todo.add(n);
            }
        }
        return ids;
    }

    /**
     * Whether water passes from p into its neighbour across d, by Deep Seas' own seal test (air and any part-block gap let
     * it through; full blocks, machines and closed doors and trapdoors hold it). Null when Deep Seas isn't loaded.
     */
    private static java.util.function.BiPredicate<BlockPos, Direction> seaPasses(Body b) {
        try {
            Class<?> hs = Class.forName("com.maxenonyme.createsubmarine.submarine.compartment.HullSeal");
            Class<?> shape = Class.forName("com.maxenonyme.createsubmarine.submarine.compartment.HullSeal$Shape");
            var of = hs.getMethod("of", BlockState.class);
            var connects = hs.getMethod("connects", shape, Direction.class, shape);
            Object open = hs.getField("OPEN").get(null);
            Map<BlockPos, Object> cache = new java.util.HashMap<>();
            java.util.function.Function<BlockPos, Object> sh = q -> cache.computeIfAbsent(q, k -> {
                BlockState s = b.blocks.get(k);
                try {
                    return s == null ? open : of.invoke(null, s);
                } catch (ReflectiveOperationException e) {
                    return open;
                }
            });
            return (p, d) -> {
                try {
                    return (boolean) connects.invoke(null, sh.apply(p), d, sh.apply(p.relative(d)));
                } catch (ReflectiveOperationException e) {
                    return !b.solid(p.relative(d));
                }
            };
        } catch (ReflectiveOperationException | LinkageError e) {
            return null;
        }
    }

    /** The cells the sea reaches from outside the hull (its bounds and one block around them). */
    private static Set<BlockPos> sea(Body b) {
        var passes = seaPasses(b);
        Set<BlockPos> wet = new HashSet<>();
        BlockPos start = new BlockPos(b.minX - 1, b.minY - 1, b.minZ - 1);
        ArrayDeque<BlockPos> todo = new ArrayDeque<>(List.of(start));
        wet.add(start);
        while (!todo.isEmpty()) {
            BlockPos p = todo.poll();
            for (Direction d : Direction.values()) {
                BlockPos n = p.relative(d);
                if (n.getX() < b.minX - 1 || n.getX() > b.maxX + 1 || n.getY() < b.minY - 1 || n.getY() > b.maxY + 1
                        || n.getZ() < b.minZ - 1 || n.getZ() > b.maxZ + 1 || wet.contains(n)) continue;
                if (passes != null ? !passes.test(p, d) : b.solid(n)) continue;
                wet.add(n);
                todo.add(n);
            }
        }
        return wet;
    }

    /**
     * The crew's room: the open cells beside the helm must stay dry, and a door or trapdoor must lead in from the sea (above
     * the waterline when surfaced, or opening it floods the cabin).
     */
    private static void crew(Body b, Set<BlockPos> wet, List<String> faults, List<String> notes) {
        for (Part p : b.parts) {
            if (!p.id.equals("simulated:steering_wheel") && !p.id.equals("create_submarine:command_sub")) continue;
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos n = p.pos.relative(d);
                if (b.blocks.containsKey(n) || !wet.contains(n)) continue;
                faults.add("the cabin floods: the sea reaches the helm at " + xyz(n) + ". Close every gap in the hull (a part block "
                        + "such as a slab, stair, pane or fence leaves one; machines, full blocks and shut doors and trapdoors seal)");
                return;
            }
        }
        double h = surfaceLine(b);
        boolean hatch = false;
        List<BlockPos> high = new ArrayList<>();
        for (Part p : b.parts) {
            if (!(p.state.getBlock() instanceof net.minecraft.world.level.block.TrapDoorBlock)
                    && !(p.state.getBlock() instanceof net.minecraft.world.level.block.DoorBlock)) continue;
            boolean out = false, in = false;
            for (Direction d : Direction.values()) {
                BlockPos n = p.pos.relative(d);
                BlockState ns = b.blocks.get(n);
                if (ns != null && Block.isShapeFullBlock(ns.getCollisionShape(EmptyBlockGetter.INSTANCE, n))) continue;
                if (wet.contains(n)) out = true;
                else in = true;
            }
            if (out && in) {
                hatch = true;
                if (Double.isNaN(h) || p.pos.getY() >= h) high.add(p.pos);
            }
        }
        if (!hatch) faults.add("no way in: give it a hatch, a copper trapdoor (or a door) in the hull, on top for boarding from the "
                + "surface, with a ladder down inside");
        else if (high.isEmpty()) faults.add(String.format(Locale.ROOT, "its hatch is under the waterline when it is surfaced (the tanks hold "
                + "the waterline at height %.1f), so opening it floods the cabin: put the hatch on top, on a short tower if need be",
                h - b.minY));
        else {
            List<BlockPos> open = high.stream().filter(p -> DoorCheck.works(b.blocks, EmptyBlockGetter.INSTANCE, p)).toList();
            BlockPos first = (open.isEmpty() ? high : open).getFirst();
            String it = DoorCheck.name(b.blocks.get(first)) + " at " + xyz(first);
            if (open.isEmpty()) faults.add("no one gets in or out: no one can open its hatch, the " + it + ": " + DoorCheck.UNLOCK);
            else if (open.stream().allMatch(p -> DoorCheck.stuck(b.blocks, EmptyBlockGetter.INSTANCE, p)))
                faults.add("no one climbs out of its hatch, the " + it + ": the ladder ends under it and the rim is a block higher. "
                        + "Give the trapdoor the same facing as the ladder: open, it then carries the ladder on");
        }
    }

    /**
     * How it hangs fully under water. The hull's lift acts at the middle of its blocks' volume and the weight at the
     * centre of mass; the Ballast Tanks push straight through the centre of mass, so they don't level it. Deep Seas pulls a
     * tilted sub back toward upright each tick (0.05 x (0.8 x tilt - spin) rad/s), about 0.8 x I x sin(tilt) of
     * restoring torque. So it settles where lift x offset x cos = (lift x height of lift over weight + 0.8 I) x sin.
     */
    private static void submergedTrim(Body b, List<Floater> fl, Direction ahead, StringBuilder out, List<String> faults, List<String> notes) {
        double sum = 0, a = 0, l = 0, y = 0;
        for (Floater f : fl) {
            sum += f.lift;
            a += f.lift * b.along(f.x, f.z);
            l += f.lift * b.lateral(f.x, f.z);
            y += f.lift * f.y;
        }
        if (sum <= 0) return;
        double along = a / sum, side = l / sum, above = y / sum - b.cy;
        // Measured: 7 iron blocks 4 blocks ahead tipped a 450-mass sub 5.0 degrees more, as this says (5.1).
        double pitch = Math.toDegrees(Math.atan2(sum * Math.abs(along), sum * Math.max(0, above) + 0.8 * b.iPitch()));
        double roll = Math.toDegrees(Math.atan2(sum * Math.abs(side), sum * Math.max(0, above) + 0.8 * b.iRoll()));
        FIGURES.get().put("subPitch", pitch * Math.signum(along));
        FIGURES.get().put("subRoll", roll * Math.signum(side));
        FIGURES.get().put("subAbove", above);
        Direction bow = ahead != null ? ahead : bow(b);
        Direction plus = b.keel == Direction.Axis.X ? Direction.EAST : Direction.SOUTH;
        // The lift centre ahead of the weight raises that end: the other end goes down.
        boolean liftAhead = along > 0 == (bow == null || bow == plus);
        String low = bow == null ? (along > 0 ? plus.getOpposite() : plus).getName() + " end" : liftAhead ? "stern" : "bow";
        String high = bow == null ? (along > 0 ? plus : plus.getOpposite()).getName() + " end" : liftAhead ? "bow" : "stern";
        out.append(String.format(Locale.ROOT, "- Under water it hangs %s and %s (its hull's lift centres %.1f blocks above its "
                        + "weight, %.2f along the keel and %.2f across from it).\n",
                pitch < 0.25 ? "level fore and aft" : String.format(Locale.ROOT, "%.1f° %s down", pitch, low),
                roll < 0.25 ? "level side to side" : String.format(Locale.ROOT, "listing %.1f°", roll), above, along, side));
        // No fault for weight above the lift: Deep Seas pulls a submerged sub upright itself (measured upright at -0.0).
        String fix = " (the lift sits %.2f blocks %s of the weight: move about %.0f mass of machines, tanks or rooms toward the %s, "
                + "or give the %s end more hull)";
        if (pitch >= TRIM_BAD)
            faults.add(String.format(Locale.ROOT, "under water it hangs %.0f° %s down%s; the Ballast Tanks push through the "
                    + "centre of mass and can't level it", pitch, low, String.format(Locale.ROOT, fix, Math.abs(along), "toward the " + high,
                    Math.abs(along) * b.m, high, low)));
        else if (pitch >= TRIM_NOTE) notes.add(String.format(Locale.ROOT, "under water it hangs %.1f° %s down, which shows", pitch, low));
        if (roll >= TRIM_BAD)
            faults.add(String.format(Locale.ROOT, "under water it lists %.0f°: balance its weight across it (the lift sits %.2f "
                    + "blocks to one side of the weight)", roll, Math.abs(side)));
        else if (roll >= TRIM_NOTE) notes.add(String.format(Locale.ROOT, "under water it lists %.1f°, which shows", roll));
    }

    /** Deep Seas' hull rating: the weakest outer block's own depth, before the hull's shape scales it (0.5x to 2x). */
    private static void depth(Body b, Set<BlockPos> wet, StringBuilder out, List<String> notes) {
        String weakest = null;
        int worst = Integer.MAX_VALUE;
        try {
            Class<?> cfg = Class.forName("com.maxenonyme.createsubmarine.submarine.config.HullStrengthConfig");
            var getFor = cfg.getMethod("getFor", BlockState.class);
            // The blocks the sea touches (a ladder or pipe inside a sealed hull never meets it).
            Set<BlockPos> outer = new HashSet<>();
            for (BlockPos w : wet) {
                // A part block the sea gets into (a hatch trapdoor) meets it itself; what lies past it doesn't.
                if (b.blocks.containsKey(w)) {
                    outer.add(w);
                    continue;
                }
                for (Direction d : Direction.values())
                    if (b.blocks.containsKey(w.relative(d))) outer.add(w.relative(d));
            }
            for (Part p : b.parts) {
                if (!outer.contains(p.pos)) continue;
                Object opt = getFor.invoke(null, p.state);
                if (!(opt instanceof java.util.Optional<?> o) || o.isEmpty()) continue;
                Object prop = o.get();
                int d = (int) prop.getClass().getMethod("maxWaterDepth").invoke(prop);
                if (d < worst) {
                    worst = d;
                    weakest = p.state.getBlock().getName().getString();
                }
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            return;
        }
        if (weakest != null) out.append(String.format(Locale.ROOT, "- Weakest hull block: %s, rated %d m (a thick wall or "
                + "short panel doubles it, a wide thin one halves it).\n", weakest, worst));
    }


    // ---------- water thrust ----------

    private static final class Thrusts {
        final List<Thrust> list = new ArrayList<>();
        /** The height a propeller square pushes at (its middle), where it isn't its own block's. */
        final Map<Thrust, Double> pushY = new java.util.IdentityHashMap<>();
        double sailTarget;
        int windPanels;

        /** The most it can push along one horizontal direction. */
        double forward() {
            double best = 0;
            for (Direction d : Direction.Plane.HORIZONTAL) {
                double sum = 0;
                for (Thrust t : list) if (t.dir == d || t.reversible && t.dir == d.getOpposite()) sum += t.force;
                best = Math.max(best, sum);
            }
            return best;
        }

        /** The way it pushes hardest; null when nothing pushes sideways. */
        Direction ahead() {
            Direction best = null;
            double most = 0;
            for (Direction d : Direction.Plane.HORIZONTAL) {
                double sum = 0;
                for (Thrust t : list) if (t.dir == d || t.reversible && t.dir == d.getOpposite()) sum += t.force;
                if (sum > most) {
                    most = sum;
                    best = d;
                }
            }
            return best;
        }

        String describe() {
            java.util.Map<String, double[]> by = new java.util.LinkedHashMap<>();
            for (Thrust t : list) {
                double[] a = by.computeIfAbsent(t.what, k -> new double[2]);
                a[0]++;
                a[1] += t.force;
            }
            List<String> s = new ArrayList<>();
            by.forEach((k, a) -> s.add(String.format(Locale.ROOT, "%d %s, %.0f force", (int) a[0], k, a[1])));
            return String.join("; ", s);
        }
    }

    /** Forces under water at waterline h (infinite for a submerged sub). */
    private static Thrusts waterThrust(Body b, Map<BlockPos, Float> rpm, double h, List<String> faults, List<String> notes) {
        Thrusts t = new Thrusts();
        Set<BlockPos> grouped = new HashSet<>();
        int sails = 0;
        for (Part p : b.parts) {
            switch (p.id) {
                case "create_high_seas:boat_engine" -> {
                    Direction f = facing(p.state);
                    double propY = p.cy() - 1.156, immersion = Math.max(0, Math.min(1, (h - propY + 1) / 1.5));
                    if (immersion <= 0) faults.add("the Boat Engine at " + xyz(p.pos) + " sits too high: its propeller (a block "
                            + "below it) must be under water to push");
                    if (immersion > 0 && f != null && f.getAxis().isHorizontal())
                        t.list.add(new Thrust(p.pos, f, 36 * b.m * immersion, Double.MAX_VALUE, "Boat Engine", true));
                }
                case "create_submarine:submarine_propeller" -> {
                    if (grouped.contains(p.pos)) continue;
                    Direction f = facing(p.state);
                    if (f == null) continue;
                    List<BlockPos> members = new ArrayList<>();
                    int size = square(b, p, grouped, members);
                    // A square turns as one from whichever member is driven, at the fastest member's speed.
                    float r = 0;
                    double cy = 0;
                    BlockPos driven = p.pos;
                    for (BlockPos m : members) {
                        float rm = rpm.getOrDefault(m, 0f);
                        if (Math.abs(rm) > Math.abs(r)) {
                            r = rm;
                            driven = m;
                        }
                        cy += m.getY() + 0.5;
                    }
                    cy /= members.size();
                    String at = size == 1 ? "the Submarine Propeller at " + xyz(p.pos)
                            : "the " + size + "x" + size + " Submarine Propeller square at " + xyz(p.pos);
                    if (cy > h) {
                        notes.add(at + " is above the water line and gives nothing there");
                        continue;
                    }
                    if (r == 0) {
                        faults.add(at + " isn't turning: no shaft reaches it" + (size == 1 ? "" : " (one driven block turns the whole square)"));
                        continue;
                    }
                    // It pushes along its facing axis by its spin: speed x the facing's sign (x -1 when wrenched to
                    // reversed); a negative product pushes the way it faces.
                    boolean rev = p.state.getProperties().stream().anyMatch(q -> q.getName().equals("reversed")
                            && q instanceof net.minecraft.world.level.block.state.properties.BooleanProperty bp && p.state.getValue(bp));
                    double sign = r * f.getAxisDirection().getStep() * (rev ? -1 : 1);
                    Direction push = sign < 0 ? f : f.getOpposite();
                    double force = 3 * Math.abs(r) * (size == 1 ? 1 : size * size * size * size);
                    // Its airflow never limits it under water; a finite one marks it a shaft-driven propeller for the throttle.
                    Thrust th = new Thrust(driven, push, force, 1e12,
                            size == 1 ? "Submarine Propeller" : size + "x" + size + " Submarine Propeller square", false);
                    t.list.add(th);
                    t.pushY.put(th, cy);
                }
                case "create_submarine:water_thruster" -> {
                    Direction f = facing(p.state);
                    if (f != null) t.list.add(new Thrust(p.pos, f, 2400, Double.MAX_VALUE, "Water Thruster (at a full bucket a second)", false));
                }
                default -> {
                    if (p.state.is(HIGH_SEAS_SAILS)) sails++;
                    if (p.id.equals("aeronauticswinds:windcatcher_canvas") || p.id.contains("_sail_cloth")) t.windPanels++;
                }
            }
        }
        if (sails > 0) {
            // High Seas sails steer the speed toward a target: 4·√(hold length + 3)·rig, at most 14 (wind behind, sea breeze).
            double len = (b.keel == Direction.Axis.X ? b.lenX : b.lenZ) - 2 + 3;
            double rig = Math.min(1, Math.sqrt(sails / (0.2 * Math.pow(b.m, 2 / 3.0))));
            // Three ships sailed made 3.6 to 6.8 before the wind where that target was 14: the water holds the hull back.
            t.sailTarget = 0.4 * Math.min(14, 4 * Math.sqrt(Math.max(1, len)) * rig * 0.8);
        }
        return t;
    }

    /** The side of an isolated 2x2 or 3x3 square of Submarine Propellers this one belongs to (1 when alone). */
    private static int square(Body b, Part p, Set<BlockPos> grouped, List<BlockPos> members) {
        Direction f = facing(p.state);
        members.add(p.pos);
        if (f == null) return 1;
        Direction[] plane = f.getAxis() == Direction.Axis.X ? new Direction[] {Direction.UP, Direction.SOUTH}
                : f.getAxis() == Direction.Axis.Z ? new Direction[] {Direction.UP, Direction.EAST} : new Direction[] {Direction.EAST, Direction.SOUTH};
        for (int size = 3; size >= 2; size--) {
            for (int a = 0; a < size; a++)
                for (int c = 0; c < size; c++) {
                    BlockPos corner = p.pos.relative(plane[0], -a).relative(plane[1], -c);
                    if (!isolated(b, corner, plane, p.state, size)) continue;
                    members.clear();
                    for (int i = 0; i < size; i++)
                        for (int j = 0; j < size; j++) {
                            BlockPos m = corner.relative(plane[0], i).relative(plane[1], j);
                            grouped.add(m);
                            members.add(m);
                        }
                    return size;
                }
        }
        return 1;
    }

    private static boolean isolated(Body b, BlockPos corner, Direction[] plane, BlockState ref, int size) {
        for (int i = -1; i <= size; i++)
            for (int j = -1; j <= size; j++) {
                BlockState s = b.blocks.get(corner.relative(plane[0], i).relative(plane[1], j));
                boolean inside = i >= 0 && i < size && j >= 0 && j < size;
                boolean prop = s != null && s.getBlock() == ref.getBlock() && s.equals(ref);
                if (inside != prop) return false;
            }
        return true;
    }

    /** Winds & Weather rudders: side force |v|·sin(30°)·M·(0.18c + 0.5·max(0.5,|v|)) at a lever of at least 3. */
    private static double rudderTorque(Body b, Map<BlockPos, Float> rpm, double v, List<String> faults) {
        double best = 0;
        for (Part p : b.parts) {
            if (!p.id.equals("aeronauticswinds:rudder")) continue;
            // Its blade angle follows a Steering Wheel that turns it: one straight above it through a column of shafts or
            // other turning blocks (or set on it), or a shaft turning it; any other wheel on board doesn't move it.
            if (!wheelAbove(b, p.pos) && rpm.getOrDefault(p.pos, 0f) == 0) {
                faults.add("the Rudder at " + xyz(p.pos) + " has nothing setting its angle, so it stays straight: it follows only a "
                        + "Steering Wheel straight above it, joined to it by a column of shafts (or a shaft turning it), not a "
                        + "wheel elsewhere on board");
                continue;
            }
            double c = Math.max(0.85, Math.min(6, Math.sqrt(b.m / 3)));
            double force = v * Math.sin(Math.toRadians(30)) * b.m * (0.18 * c + 0.5 * Math.max(0.5, v));
            double lever = Math.max(3, Math.abs(b.along(p.cx(), p.cz())) - 0.62);
            best = Math.max(best, Math.min(25 * b.m, force) * lever);
        }
        return Math.min(best, 80 * b.m);
    }

    /**
     * A ship's rudder: High Seas Rudder blocks glued to the face of an upright Swivel Bearing, which the Steering Wheel
     * swings through a row of cogwheels. The water pushes the turned blade sideways with the square of the speed.
     */
    private static double bladeTorque(Body b, double v) {
        double best = 0;
        for (Part p : b.parts) {
            Direction f = p.id.equals("simulated:swivel_bearing") ? facing(p.state) : null;
            if (f == null || f.getAxis() != Direction.Axis.Y || !blade(b, p.pos.relative(f))) continue;
            double lock = lock(b, p.pos);
            Set<BlockPos> cells = new HashSet<>(List.of(p.pos.relative(f)));
            ArrayDeque<BlockPos> todo = new ArrayDeque<>(cells);
            while (!todo.isEmpty()) {
                BlockPos q = todo.poll();
                for (Direction d : Direction.values()) if (blade(b, q.relative(d)) && cells.add(q.relative(d))) todo.add(q.relative(d));
            }
            double along = 0;
            for (BlockPos q : cells) along += Math.abs(b.along(q.getX() + 0.5, q.getZ() + 0.5)) / cells.size();
            // Past a point a faster hull resists the turn as much as the blade gains, and blades behind blades add less.
            double u = Math.min(v, 8), wash = b.count("create_submarine:submarine_propeller") > 0 ? WASH : 1;
            best = Math.max(best, BLADE * wash * Math.sqrt(cells.size()) * u * u * Math.sin(lock) * along);
        }
        return best;
    }

    private static boolean blade(Body b, BlockPos q) {
        BlockState s = b.blocks.get(q);
        return s != null && id(s).equals("create_high_seas:rudder");
    }

    /**
     * Side push of a High Seas Rudder per (block/s)^2, and how much more it gives in a screw's wash. Fitted to four ships
     * timed turning on a test server (5 to 14°/s; this comes within half of each).
     */
    private static final double BLADE = 10, WASH = 2.2;

    /** Whether a Steering Wheel sits straight above pos, joined by an unbroken column of turning blocks. */
    private static boolean wheelAbove(Body b, BlockPos pos) {
        for (BlockPos p = pos.above(); p.getY() <= b.maxY; p = p.above()) {
            BlockState s = b.blocks.get(p);
            if (s == null) return false;
            if (id(s).equals("simulated:steering_wheel")) return true;
            if (!(s.getBlock() instanceof com.simibubi.create.content.kinetics.base.IRotate)) return false;
        }
        return false;
    }

    /** Turning by pushing harder on one side: the larger side's thrust times its distance off the centre line. */
    private static double differential(Body b, List<Thrust> list) {
        double left = 0, right = 0;
        for (Thrust t : list) {
            double lat = b.lateral(t.at.getX() + 0.5, t.at.getZ() + 0.5);
            if (Math.abs(lat) < 0.75 || t.dir.getAxis() != b.keel) continue;
            if (lat > 0) right += t.force * lat;
            else left -= t.force * lat;
        }
        return left > 0 && right > 0 ? Math.max(left, right) : 0;
    }

    // ---------- aircraft ----------

    private static void air(Body b, Map<BlockPos, Float> rpm, StringBuilder out, List<String> faults, List<String> notes) {
        rotorDisc(b, faults);
        // Balloons: each burner fills the envelope above it.
        Map<BlockPos, int[]> balloons = new java.util.LinkedHashMap<>(); // seed -> volume, burners
        Map<BlockPos, double[]> centres = new java.util.HashMap<>(); // seed -> centre of its air
        Map<BlockPos, String> leaks = new java.util.HashMap<>(); // seed -> where its air gets out before it fills the envelope
        double balloonY = 0;
        for (Part p : b.parts) {
            boolean burner = p.id.equals("aeronautics:adjustable_burner"), vent = p.id.equals("aeronautics:steam_vent");
            if (!burner && !vent) continue;
            BlockPos up = p.pos.above();
            while (up.getY() <= b.maxY + 1 && !b.solid(up)) up = up.above();
            BlockState roof = b.blocks.get(up);
            if (roof == null || !airtight(roof)) {
                faults.add((burner ? "the Hot Air Burner" : "the Steam Vent") + " at " + xyz(p.pos) + " has "
                        + (roof == null ? "open sky" : roof.getBlock().getName().getString()) + " straight above it, not "
                        + "envelope or wool: the first solid block above a burner must be the balloon's roof, or it lifts nothing");
                continue;
            }
            BlockPos seed = up.below();
            BlockPos key = null;
            for (BlockPos k : balloons.keySet()) if (balloon(b, k).contains(seed)) key = k;
            if (key == null) {
                Set<BlockPos> cells = balloon(b, seed);
                if (cells.isEmpty()) {
                    List<BlockPos> way = escape(b, seed);
                    faults.add("the balloon over " + xyz(p.pos) + " leaks: its air escapes sideways or upward"
                            + (way.isEmpty() ? " through a gap in the envelope" : ": " + gap(b, way))
                            + " (a balloon is an upside-down bucket: closed top and sides, open bottom)");
                    continue;
                }
                key = seed;
                balloons.put(key, new int[] {cells.size(), 0, 0});
                String leak = leak(b, seed, cells);
                if (leak != null) leaks.put(key, leak);
                double xs = 0, ys = 0, zs = 0;
                for (BlockPos c : cells) {
                    xs += c.getX() + 0.5;
                    ys += c.getY() + 0.5;
                    zs += c.getZ() + 0.5;
                }
                centres.put(key, new double[] {xs / cells.size(), ys / cells.size(), zs / cells.size()});
                balloonY = Math.max(balloonY, ys / cells.size() - b.cy);
            }
            balloons.get(key)[1] += burner ? 500 : 5000;
        }
        double filled = 0;
        for (int[] v : balloons.values()) filled += Math.min(v[0], v[1]);
        long lev = b.parts.stream().filter(p -> p.state.is(LEVITITE)).count();
        long endStone = b.count("minecraft:end_stone");
        long airtight = b.parts.stream().filter(p -> airtight(p.state)).count();
        double levLift = Math.min(110 * lev + 22 * endStone, G * b.m);

        // Thrust from propellers and thrusters, split into up and sideways.
        List<Thrust> all = new ArrayList<>();
        double stress = 0;
        for (Part p : b.parts) {
            Thrust t = airThrust(b, p, rpm, faults);
            if (t == null) continue;
            all.add(t);
            if (isPropeller(p.id)) stress += propellerStress(b, p, rpm);
        }
        all = againstEachOther(b, all, rpm, faults);
        double up = 0, upOverAir = 0;
        for (Thrust t : all) {
            // A propeller's push falls off as the craft climbs toward its airflow speed, as it does going forward.
            if ((t.dir == Direction.UP || t.reversible && t.dir == Direction.DOWN) && t.airflow < Double.MAX_VALUE)
                upOverAir += t.force * pressure(TAKEOFF_Y) / t.airflow;
            if (t.dir == Direction.UP || t.reversible && t.dir == Direction.DOWN) up += t.force;
            else if (t.dir == Direction.DOWN && !t.reversible && t.airflow < Double.MAX_VALUE) up -= t.force;
        }
        List<Thrust> side = new ArrayList<>(all.stream().filter(t -> t.dir.getAxis().isHorizontal()).toList());
        List<Thrust> heads = heads(b, all);
        side.addAll(heads);

        double p0 = pressure(TAKEOFF_Y);
        // Top speed first, since wings lift in proportion to it. Propellers lose push as the ship nears their airflow
        // speed; thrusters don't.
        Wings wings = wings(b);
        double drag = DAMP * b.m + ENVELOPE_DRAG * p0 * airtight + 0.55 * lev;
        Direction best = null, look = looks(b);
        double v = 0;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            double props = 0, propsOverAir = 0, thrusters = 0;
            for (Thrust t : side) {
                // A propeller turning the wrong way pushes back at full strength (its air meets the ship head on).
                if (t.dir == d.getOpposite() && !t.reversible && t.airflow < Double.MAX_VALUE) props -= t.force * p0;
                if (!(t.dir == d || t.reversible && t.dir == d.getOpposite())) continue;
                if (t.airflow < Double.MAX_VALUE) {
                    props += t.force * p0;
                    propsOverAir += t.force * p0 / t.airflow;
                } else thrusters += t.force;
            }
            double u = terminal(props + thrusters, drag + wings.drag(d.getAxis(), p0), 16.5 * lev, propsOverAir);
            // Reversible propellers push as hard either way; it flies the way its pilot looks, or without a Control Stand
            // the way they face, not tail first (a pusher's propeller faces aft and still drives it ahead).
            if (u > v + 1e-9 || best != null && u > v - 1e-9 && (look != null && look.getAxis() == d.getAxis() ? d == look
                    : facingPush(side, d) > facingPush(side, best))) {
                v = u;
                best = d;
            }
        }
        // A flight computer pushes only as hard as its controllers ask; forward, that is its Velocity Coupler's set speed.
        boolean fc = flightComputer(b);
        if (fc && best != null && v > 0) {
            double cap = couplerSpeed(b);
            if (cap <= 0) {
                faults.add("nothing asks its Flight Control Computer for forward speed, so its Smart Vector Thrusters only hold "
                        + "it level: link a Velocity Coupler to the computer, set its forward max speed and give it a forward "
                        + "input (a Redstone Proxy face mapped to Forward Velocity)");
                v = 0;
            } else if (cap < v) {
                out.append(String.format(Locale.ROOT, "- Its Velocity Coupler holds it at %.0f blocks/s while its forward input "
                        + "is on (the max forward speed set in its screen); its thrusters could push it to %.0f.\n", cap, v));
                // The computer eases its thrusters off as the speed nears the set one, the way a propeller's push fades as
                // the ship nears its airflow speed: judged from here on that way, for the climb, the runs and the ceiling.
                side = side.stream().map(t -> isSmartThruster(id(b.blocks.get(t.at))) ? new Thrust(t.at, t.dir, t.force, cap,
                        t.what, t.reversible) : t).toList();
                double props = 0, over = 0;
                for (Thrust t : side) {
                    if (t.dir != best) continue;
                    double f = t.force * (t.airflow < Double.MAX_VALUE ? p0 : 1);
                    props += f;
                    if (t.airflow < Double.MAX_VALUE) over += f / t.airflow;
                }
                v = terminal(props, drag + wings.drag(best.getAxis(), p0), 16.5 * lev, over);
            }
        }
        double wingLift = wings.up * p0 * v;
        double other = 16.5 * filled * pressure(TAKEOFF_Y + balloonY) + levLift + up * p0;
        double lift0 = other + Math.max(0, wingLift);
        // A plane with an elevator carries its last bit of weight with its nose held a little up. One the server lays out
        // itself is held to more: level wings carry it.
        if (!SEARCH.get() && lift0 < G * b.m && wings.up > 0 && best != null && !elevator(surfaces(b, wings, best)).isEmpty()
                && other + pitched(wings, CRUISE_UP) * p0 * v >= G * b.m) {
            wingLift = G * b.m - other;
            lift0 = G * b.m;
            notes.add("near its top speed its wings carry it only with the nose held a few degrees up on the stick, so it has "
                    + "little to spare: a deeper wing or more thrust gives it a margin");
        }
        out.append(String.format(Locale.ROOT, "- Lift at y %d: %.0f against a weight of %.0f (", (int) TAKEOFF_Y, lift0, G * b.m));
        List<String> src = new ArrayList<>();
        if (filled > 0) src.add(String.format(Locale.ROOT, "%d balloon%s, %.0f m3 filled", balloons.size(), balloons.size() == 1 ? "" : "s", filled));
        if (lev + endStone > 0) src.add(lev + endStone + " Levitite/End Stone, hover only");
        if (up > 0) src.add(String.format(Locale.ROOT, "%.0f upward thrust", up));
        if (wingLift > 0) src.add(String.format(Locale.ROOT, "%s, %.0f at its top speed of %.1f blocks/s", wings.describe(), wingLift, v));
        out.append(src.isEmpty() ? "nothing lifts it" : String.join("; ", src)).append(").\n");
        if (wings.count > 0) wingLift(b, wings, v, p0, other, best, side, rpm, out, faults, notes);
        for (Map.Entry<BlockPos, int[]> e : balloons.entrySet()) {
            int[] bv = e.getValue();
            String leak = leaks.get(e.getKey());
            if (leak != null) notes.add(String.format(Locale.ROOT, "a balloon fills only %d m3 of its envelope: %s", bv[0], leak));
            else if (bv[0] > bv[1]) notes.add(String.format(Locale.ROOT, "a balloon holds %d m3 but its burners fill only %d (500 each at "
                    + "full); another burner would add lift", bv[0], bv[1]));
            else if (bv[1] > bv[0] * 1.6) notes.add(String.format(Locale.ROOT, "a balloon holds only %d m3 for %d m3 of burner: a "
                    + "bigger envelope would lift more (each m3 holds up 1.5 mass)", bv[0], bv[1]));
        }
        if (lift0 < G * b.m && wings.up > 0) {
            // Wings: say what it takes in wings or speed, the two things the builder can change.
            double each = 0.475 * p0 * v, needSpeed = (G * b.m - other) / (wings.up * p0);
            faults.add(String.format(Locale.ROOT, "it can't take off: at its top speed of %.1f blocks/s its wings lift %.0f%s, "
                    + "short of its weight %.0f by %.0f. Wings lift only while it moves (0.475 x speed x air pressure each, the "
                    + "way they face), so it needs %s about %.1f blocks/s (more forward thrust: more or faster propellers, "
                    + "less drag)%s, or %.0f mass less", v, wingLift, other > 0 ? String.format(Locale.ROOT, " and the rest %.0f", other)
                    : "", G * b.m, G * b.m - lift0, v > 0 ? String.format(Locale.ROOT, "about %.0f more wings facing up (each lifts "
                    + "%.1f at that speed, though each also adds its own mass and drag), or", Math.ceil((G * b.m - lift0) / each), each)
                    : "forward thrust first; then", needSpeed, wings.down > 0 ? "; and turn its downward-facing wings up" : "",
                    (G * b.m - lift0) / G));
            propPlaneAdvice(b, wings, side, best, rpm, needSpeed, faults);
        } else if (lift0 < G * b.m) {
            faults.add(String.format(Locale.ROOT, "it can't take off: lift at y %d is %.0f, short of its weight %.0f by %.0f "
                    + "(about %.0f m3 more balloon, or %.0f mass less)", (int) TAKEOFF_Y, lift0, G * b.m, G * b.m - lift0,
                    (G * b.m - lift0) / (16.5 * p0), (G * b.m - lift0) / G));
        } else if (filled > 0 && lev == 0 && up == 0) {
            // Ceiling: where the balloon's lift falls to the weight (air thins as exp(-0.004·(y-63))).
            double need = (G * b.m - levLift) / (16.5 * filled);
            double ceiling = Math.min(280, 63 - Math.log(need) / 0.004 - balloonY);
            b.ceiling = ceiling;
            out.append(String.format(Locale.ROOT, "- Ceiling about y %.0f (the air thins as it climbs).\n", ceiling));
            if (ceiling < CEILING_BAD) faults.add(String.format(Locale.ROOT, "its ceiling is only about y %.0f: it barely clears "
                    + "the ground and hits hills; it needs more balloon for its weight", ceiling));
        } else if (filled == 0 && wingLift > 0 && lev == 0) {
            // Wings and upward thrust both weaken as the air thins; the speed holds (the drag thins too).
            double need = G * b.m / (((best != null && !elevator(surfaces(b, wings, best)).isEmpty() ? pitched(wings, CRUISE_UP)
                    : wings.up) * v + up) * pressure(63));
            double ceiling = Math.min(280, 63 - Math.log(need) / 0.004);
            b.ceiling = ceiling;
            FIGURES.get().put("ceiling", ceiling);
            out.append(String.format(Locale.ROOT, "- Ceiling about y %.0f at full speed (the air thins as it climbs).\n", ceiling));
            if (ceiling < CEILING_BAD) faults.add(String.format(Locale.ROOT, "its ceiling is only about y %.0f: it barely clears "
                    + "the ground and hits hills; it needs more wings or more speed for its weight", ceiling));
        }
        else if (filled == 0 && wingLift <= 0 && lev + endStone == 0 && up > 0) {
            // A rotor's thrust thins with the air like a wing's: it rises until thrust x pressure meets the weight.
            double ceiling = Math.min(280, 63 + Math.log(up / (G * b.m)) / 0.004);
            b.ceiling = ceiling;
            FIGURES.get().put("ceiling", ceiling);
            out.append(String.format(Locale.ROOT, "- Ceiling about y %.0f with its rotors at full (their push thins with the air; "
                    + "below that it hovers wherever the throttle balances its weight).\n", ceiling));
            if (ceiling < CEILING_BAD) faults.add(String.format(Locale.ROOT, "its ceiling is only about y %.0f: it barely clears "
                    + "the ground and hits hills; it needs more rotor (sails or RPM) for its weight", ceiling));
        }
        double climbDrag = DAMP * b.m + ENVELOPE_DRAG * p0 * airtight + 1.1 * lev + wings.drag(Direction.Axis.Y, p0);
        // A winged craft's climb comes from flying it (below); this is the straight-up climb of balloons and rotors.
        if (lift0 >= G * b.m && (filled > 0 || up > 0 || lev + endStone > 0)) {
            double climb = terminal(lift0 - G * b.m, climbDrag, 22 * lev, upOverAir);
            FIGURES.get().put("climb", climb);
            if (filled > 0 || up > 0) out.append(String.format(Locale.ROOT, "- Climbs at about %.1f blocks/s at y %d with everything at full; turning the "
                    + "burners down lets it sink.\n", climb, (int) TAKEOFF_Y));
            if (lev + endStone > 0 && filled == 0 && up == 0)
                faults.add("Levitite only cancels weight, it never climbs: it needs a balloon or upward propellers to rise");
            else if (climb < CLIMB_BAD) faults.add(String.format(Locale.ROOT, "it climbs at only %.1f blocks/s: too weak to get "
                    + "over terrain; more lift or less weight", climb));
            else if (climb < CLIMB_SLOW) notes.add(String.format(Locale.ROOT, "it climbs slowly (%.1f blocks/s)", climb));
        }

        if (side.isEmpty() && filled > 0 && wings.count == 0 && lev == 0) {
            // A hot air balloon that only climbs, sinks and drifts is a real aircraft, and the first one a player can make.
            notes.add("nothing pushes it along: it is a drifting balloon that climbs and sinks on its burners and goes where the "
                    + "wind takes it. That is right only for a hot air balloon the player wants to drift in; tell them so, and that "
                    + "a propeller turned from the basket (a Portable Engine, or a hand crank at first) would push and steer it. An "
                    + "airship meant to travel needs propellers driven by an on-board engine, or thrusters");
        } else if (side.isEmpty()) {
            faults.add("nothing pushes it along: it can only drift with the wind. Add propellers driven by an on-board engine, "
                    + "or thrusters");
        } else {
            if (lev > 0 && v < AIR_SLOW) {
                double push = 0;
                for (Thrust t : side) if (best != null && (t.dir == best || t.reversible && t.dir == best.getOpposite()))
                    push += t.airflow < Double.MAX_VALUE ? t.force * p0 : t.force;
                notes.add(String.format(Locale.ROOT, "its %d Levitite brake slow movement hard (16.5 per block at a crawl, fading "
                        + "above 2 blocks/s): it takes more than about %.0f of push to break free, and it has %.0f", lev,
                        17.3 * lev + drag * Math.sqrt(3), push));
            }
            out.append(String.format(Locale.ROOT, "- Top speed about %.1f blocks/s at y %d (%s; drag from %s).\n", v,
                    (int) TAKEOFF_Y, describe(side), wings.list.isEmpty() ? airtight + " envelope blocks and its mass"
                    : wings.count + " wings and its mass"));
            FIGURES.get().put("top", v);
            judgeSpeed(v, AIR_BAD, AIR_SLOW, "aircraft", faults, notes);
            if (filled > 0 && wings.count == 0 && lev == 0 && v < AIRSHIP_GOOD)
                airshipAdvice(b, v, drag, filled, balloonY, p0, faults, notes);
            double fastest = 0;
            for (Thrust t : side) if (t.airflow < Double.MAX_VALUE) fastest = Math.max(fastest, t.airflow);
            if (fastest > 0 && fastest < AIR_SLOW * 1.5 && v < AIR_SLOW)
                notes.add(String.format(Locale.ROOT, "at these speeds its propellers push air at only %.1f blocks/s, so they can "
                        + "never move it faster than that: speed them up toward 256 RPM (from a Portable Engine's 32 RPM: "
                        + Drives.change(32, 256) + ") or use bigger propellers", fastest));
            // Turning: uneven thrust, vectoring thrusters or tilting propellers, against Sable's damping and the envelope.
            double q = 0;
            String how = null;
            // A propeller or fin on an upright Swivel Bearing swings round as a Steering Wheel turns the bearing's cog.
            Swivel swivel = swivel(b, all, v, p0);
            double diff = differentialAir(b, side, best);
            // Running one side's propellers harder steers only through something at the helm that does it; beside a
            // wheel-turned swivel with nothing reading the wheel for each side, the swivel is what steers.
            if (diff > 0 && (swivel == null || !swivel.wheel() || sideControls(b))) {
                q = diff;
                how = "running its propellers or thrusters unevenly";
            }
            // A propeller pushing sideways near the bow or stern swings the nose round (reversible ones either way).
            for (Thrust t : side) {
                if (best == null || t.dir.getAxis() == best.getAxis()) continue;
                double arm = best.getAxis() == Direction.Axis.X ? t.at.getX() + 0.5 - b.cx : t.at.getZ() + 0.5 - b.cz;
                double tq = t.force * p0 * Math.abs(arm);
                if (Math.abs(arm) >= 1.5 && tq > q) {
                    q = tq;
                    how = "its sideways " + t.what + (t.reversible ? "" : " (one way only)");
                }
            }
            for (Thrust t : all) {
                if (!(t.what.contains("Vector") || t.what.equals("Smart Propeller"))) continue;
                double vq = t.force * Math.sin(Math.toRadians(45)) * Math.max(1, Math.abs(b.along(t.at.getX() + 0.5, t.at.getZ() + 0.5)));
                if (vq > q) {
                    q = vq;
                    how = "tilting its " + t.what;
                }
            }
            if (swivel != null && !swivel.wheel())
                faults.add("nothing turns the Swivel Bearing at " + xyz(swivel.bearing()) + ", so what it carries only points straight: "
                        + "put a Steering Wheel at the helm with a line of cogwheels from its shaft to the bearing's cog");
            if (swivel != null && swivel.torque() > q) {
                q = swivel.torque();
                how = swivel.how();
            }
            double iy = b.iYaw(), damp = DAMP * iy;
            for (Part p : b.parts) {
                double r2 = sq(p.cx() - b.cx) + sq(p.cz() - b.cz);
                if (airtight(p.state)) damp += ENVELOPE_DRAG * p0 * r2;
                if (p.state.is(LEVITITE)) damp += 0.55 * r2;
            }
            for (Wings.Wing wing : wings.all) damp += wing.free() * p0 * (sq(wing.part().cx() - b.cx) + sq(wing.part().cz() - b.cz));
            // A rotor craft yaws on the spot, so an upright fin far aft swings broadside through the air and brakes the
            // turn; fitted to a test helicopter's turns on a Swivel Bearing (2 x 1 fin: spun up and coasted; 2 x 3 and
            // more: steady within two seconds, stopped within two of letting go).
            if (filled == 0 && wingLift <= 0 && up > 0)
                for (Wings.Wing wing : wings.all) {
                    Direction.Axis n = wing.push().getAxis();
                    if (n == Direction.Axis.Y) continue;
                    double arm = n == Direction.Axis.X ? wing.part().cz() - b.cz : wing.part().cx() - b.cx;
                    damp += ROTOR_FIN * wing.par() * p0 * arm * arm;
                }
            FIGURES.get().put("yawDamp", damp);
            FIGURES.get().put("yawTorque", q);
            // A winged plane with ailerons and nothing else to steer it turns as a real one does: it banks.
            boolean bank = how == null && wingLift > 0 && ailerons(surfaces(b, wings, best));
            long gyros = b.count("aeroworks:gyroscope");
            if (gyros > 0) damp += iy;
            if (lev > 0 && q > 0) damp = levititeBrake(b, q, damp);
            long still = b.parts.stream().filter(p -> isPropeller(p.id) && Math.abs(rpm.getOrDefault(p.pos, 0f)) < 1e-3).count();
            // A flight computer turns it only when a controller asks: an Angular Velocity Coupler (yaw rate from its
            // inputs, braked to none without) or a Flight Control Terminal (the bound seat's mouse).
            boolean fcTurn = fc && b.count("create_flight_control:angular_velocity_coupler") > 0;
            boolean fcMouse = fc && b.count("create_flight_control:mouse_flight_controller") > 0;
            // Measured: the book's jet, asked for 17°/s, turned about 8°/s at 28 blocks/s, flat (under 1° of bank).
            if (fcTurn) out.append(String.format(Locale.ROOT, "- Turns flat and level while its Angular Velocity Coupler's left or "
                    + "right input is on: it asks the flight computer for up to %.0f°/s (the max rate set in its screen, %.1f rad/s), "
                    + "and at speed the thrusters manage about half that; with neither on it holds the heading.\n",
                    Math.toDegrees(couplerTurn(b)), couplerTurn(b)));
            else if (fcMouse) out.append("- Steered with the mouse from the seat bound to its Flight Control Terminal (pitch, yaw and "
                    + "automatic bank).\n");
            else if (fc) faults.add("nothing asks its Flight Control Computer to turn, so it holds its heading: link an Angular "
                    + "Velocity Coupler to the computer and give it left and right inputs (Redstone Proxy faces mapped to its yaw), "
                    + "or bind a seat to a Flight Control Terminal");
            else if (how == null && still > 0)
                faults.add(still + " of its propellers don't turn (no engine reaches them), so they neither push nor steer: get "
                        + "every propeller turning before judging the steering");
            else if (bank) bankTurn(b, wings, best, v, faults, out);
            else turn(q, damp, how, faults, notes, out, "aircraft");
            if (fc) jetControls(b, faults, notes, out);
            else {
                if (bank) stick(b, faults, out);
                else if (how != null) steering(b, swivel != null && how.equals(swivel.how()) ? swivel : null, faults, notes, out);
                throttle(b, side, faults, notes, out);
            }
            if (gyros > 0) notes.add("its Gyroscope keeps it level but also brakes turning");
        }
        if (stress > 0) notes.add(String.format(Locale.ROOT, "its propellers draw about %.0f stress units at these speeds; the "
                + "engines turning them must supply that (a Portable Engine gives 2048, a Stirling Engine 4096)", stress));
        double liftAbove = hang(b, balloons, centres, all, out, faults, notes);
        if (liftAbove > 0.25 && wings.count == 0 && best != null && v > 0.5 && heads.isEmpty()) cruisePitch(b, side, best, v, p0, liftAbove, faults, notes);
        // Pitch: a thrust line far above or below the centre of mass noses it up or down.
        double pitch = 0;
        for (Thrust t : side) pitch = Math.max(pitch, Math.abs(t.at.getY() + 0.5 - b.cy));
        // Under a balloon the cruise pitch above weighs the thrust line against the balloon's pull; this is for the rest.
        if (pitch >= 4 && b.count("aeroworks:gyroscope") == 0 && !fc && wingLift <= 0 && filled == 0)
            notes.add(String.format(Locale.ROOT, "its propellers push %.0f blocks off the height of its centre of mass, so it "
                    + "pitches when they run; propellers in line with it fix that (or a Gyroscope)", pitch));
    }

    /**
     * Sable's lift blocks on board (Create Propulsion wings, Create sails; Simulated's Symmetric Sail only drags). Each
     * pushes the way it faces with 0.475 x speed x air pressure, whichever way it moves, drags 0.069 x speed x pressure
     * and, against motion along its face's normal, 0.75 more (BlockSubLevelLiftProvider's defaults).
     */
    private static final class Wings {
        record Wing(Part part, Direction push, double lift, double par, double free) {
        }

        /** The ones that lift; all holds the drag-only ones too. */
        final List<Wing> list = new ArrayList<>(), all = new ArrayList<>();
        int count, down;
        /** Lift scalars facing up, less those facing down. */
        double up;
        /** Lift scalars by the horizontal way they push (3D data value). */
        final double[] side = new double[6];
        double dirless;
        /** Parallel drag scalars by the axis of the face's normal. */
        final double[] parallel = new double[3];

        double mass() {
            return list.stream().mapToDouble(wing -> wing.part.mass).sum();
        }

        /** Drag per unit of speed moving along an axis. */
        double drag(Direction.Axis axis, double pressure) {
            return pressure * (dirless + parallel[axis.ordinal()]);
        }

        String describe() {
            long sails = list.stream().filter(w -> w.part.state.is(SAILS)).count();
            return list.stream().filter(w -> w.push == Direction.UP).count() + " "
                    + (sails == 0 ? "wings" : sails == count ? "sails" : "wings and sails") + " facing up";
        }
    }

    private static Wings wings(Body b) {
        Wings w = new Wings();
        // A propeller bearing's sails spin with it as its own contraption: they push as its propeller, not as wings.
        Set<BlockPos> spinning = new HashSet<>();
        for (Part p : b.parts) {
            Direction f = facing(p.state);
            if (p.id.endsWith("propeller_bearing") && f != null) sails(b, p.pos, f, spinning);
        }
        for (Part p : b.parts) {
            if (spinning.contains(p.pos)) continue;
            if (!(p.state.getBlock() instanceof dev.ryanhcode.sable.api.block.BlockSubLevelLiftProvider lp)) continue;
            Direction push;
            double lift, par, free;
            try {
                push = lp.sable$getNormal(p.state).getOpposite();
                lift = lp.sable$getLiftScalar();
                par = lp.sable$getParallelDragScalar();
                free = lp.sable$getDirectionlessDragScalar();
            } catch (RuntimeException | LinkageError e) {
                continue;
            }
            w.dirless += free;
            w.parallel[push.getAxis().ordinal()] += par;
            Wings.Wing wing = new Wings.Wing(p, push, Math.max(lift, 0), par, free);
            w.all.add(wing);
            if (lift <= 0) continue;
            w.count++;
            w.list.add(wing);
            if (push == Direction.UP) w.up += lift;
            else if (push == Direction.DOWN) {
                w.up -= lift;
                w.down++;
            } else w.side[push.get3DDataValue()] += lift;
        }
        return w;
    }

    /** The lift scalar of a Sable lift block, 0 for anything else. */
    private static double liftScalar(BlockState s) {
        try {
            return s.getBlock() instanceof dev.ryanhcode.sable.api.block.BlockSubLevelLiftProvider lp ? lp.sable$getLiftScalar() : 0;
        } catch (RuntimeException | LinkageError e) {
            return 0;
        }
    }

    /**
     * Wings in flight: take-off speed, sideways push from upright fins, and balance. Sable puts each wing's lift at the
     * wing, turning with the ship, so lift ahead of the centre of mass noses it up for as long as it flies (nothing
     * swings it back level as under a balloon) and only Sable's damping (0.09 x inertia) slows that; the thrust line
     * and the wings' drag add their own pitch.
     */
    private static void wingLift(Body b, Wings w, double v, double p0, double other, Direction best, List<Thrust> side,
            Map<BlockPos, Float> rpm, StringBuilder out, List<String> faults, List<String> notes) {
        double weight = G * b.m;
        if (w.up <= 0) {
            faults.add(w.down > 0 ? "its wings face down, so they push it down as it flies: a wing lifts the way it faces; lay "
                    + "them flat facing up" : "none of its wings lie flat facing up, so they lift nothing: a wing lifts the way "
                    + "it faces");
        } else if (other < weight && v > 0) {
            double takeoff = (weight - other) / (w.up * p0);
            if (takeoff > v && best != null && !elevator(surfaces(b, w, best)).isEmpty())
                takeoff = (weight - other) / (pitched(w, CRUISE_UP) * p0);
            if (takeoff <= v) {
                FIGURES.get().put("takeoff", takeoff);
                out.append(String.format(Locale.ROOT, "- Its wings carry it from about %.1f blocks/s (take-off speed at y %d), so "
                        + "it needs a run along the ground or water to get up to that.\n", takeoff, (int) TAKEOFF_Y));
                if (takeoff > 0.85 * v) notes.add(String.format(Locale.ROOT, "it only just flies: it takes off at %.1f blocks/s and "
                        + "tops out at %.1f; more wings or thrust give it margin to climb", takeoff, v));
                if (best != null) ground(b, w, side, best, p0, other, takeoff, out, faults, notes);
            }
        }
        for (Direction d : new Direction[] {Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST}) {
            double net = w.side[d.get3DDataValue()] - w.side[d.getOpposite().get3DDataValue()];
            if (net <= 0 || v <= 0) continue;
            double f = net * p0 * v;
            String text = String.format(Locale.ROOT, "its upright wings facing %s push it %s as it flies (%.0f at top speed), so "
                    + "it slides sideways: a wing pushes the way it faces whichever way it moves, so give each upright fin a twin "
                    + "facing the other way, or lay it flat", d.getName(), d.getName(), f);
            if (f > 0.1 * weight) faults.add(text);
            else if (f >= 1) notes.add(text);
        }
        if (best == null || w.up <= 0 || v <= 0) return;
        // Side to side: nothing levels a ship, so the wings' lift must sit over the centre of mass across it.
        Direction right = best.getClockWise();
        double l = 0, sum = 0;
        for (Wings.Wing wing : w.list) {
            if (wing.push.getAxis() != Direction.Axis.Y) continue;
            double f = wing.push == Direction.UP ? wing.lift : -wing.lift;
            sum += f;
            l += f * forward(b, right, wing.part.cx(), wing.part.cz());
        }
        if (sum > 0 && Math.abs(l / sum) >= 0.1) faults.add(String.format(Locale.ROOT, "it isn't balanced side to side: its wings "
                + "lift %.1f blocks to the %s of its centre of mass, so it rolls onto its %s side as it flies; make the wings the "
                + "same on both sides, or shift about %.0f mass x blocks of weight toward the %s", Math.abs(l / sum),
                l > 0 ? "right" : "left", l > 0 ? "left" : "right", Math.abs(l / sum) * b.m, l > 0 ? "right" : "left"));
        // Fore and aft: flown, since nothing in Sable trims a ship level (only an Aeroworks Gyroscope does); then, if it
        // fails, flown again with the wings moved, or with a gyroscope, to find what fixes it.
        int gyros = 0;
        double spin = 0;
        for (Part p : b.parts) {
            if (!p.id.equals("aeroworks:gyroscope")) continue;
            gyros++;
            spin += Math.min(1, Math.abs(rpm.getOrDefault(p.pos, 0f)) / GYRO_RPM);
        }
        if (gyros > 0 && spin == 0) faults.add("its Gyroscope isn't turning, so it holds nothing level: drive it from an engine on "
                + "board (full strength at " + (int) GYRO_RPM + " RPM, drawing 16 stress units per RPM)");
        // A Flight Control Computer holds it level through its Smart Vector Thrusters once its Smart Attitude Stabilizer
        // turns (any speed: linked to a computer it takes a flat 64 stress units).
        boolean fc = flightComputer(b), held = false;
        if (fc) for (Part p : b.parts)
            if (p.id.equals("create_flight_control:attitude_hold")) {
                if (Math.abs(rpm.getOrDefault(p.pos, 0f)) > 1e-3) held = true;
                else faults.add("the Smart Attitude Stabilizer at " + xyz(p.pos) + " isn't turning, so the flight computer holds "
                        + "nothing level: turn a shaft into its bottom from an engine on board (64 stress units)");
            }
        // Side to side nothing rights a plane: a wing lifts the way it faces however it leans, so the smallest lean
        // tips its lift, it slides toward the low wing and spirals down (a biplane flown without one did, within 20 s).
        // A pilot holds it level with ailerons, as in a real plane; a gyroscope or a flight computer does it for them.
        List<Surface> surfaces = surfaces(b, w, best);
        boolean ailerons = ailerons(surfaces);
        if (ailerons) {
            double roll = rollRate(b, w, surfaces, best, v, p0);
            FIGURES.get().put("roll", roll);
            // Through a full roll its lift turns with it and, on the whole, cancels out, so it sinks the way a flat sheet
            // falls (its wings and tail broadside to the air) for as long as the roll takes. Measured: the book's biplane
            // rolled at full stick from level flight came out 43 blocks lower, against 36 worked out this way, so the
            // figure is scaled up by that.
            double broadside = DAMP * b.m;
            for (Wings.Wing wing : w.all) if (wing.push().getAxis() == Direction.Axis.Y) broadside += wing.par() * p0;
            double sink = G * b.m / broadside, tau = b.m / broadside, takes = 360 / roll;
            double rollDrop = 1.2 * sink * (takes - tau * (1 - Math.exp(-takes / tau)));
            FIGURES.get().put("rollDrop", rollDrop);
            out.append(String.format(Locale.ROOT, "- Ailerons: full stick to one side tips them 45° opposite ways and rolls it at "
                    + "about %.0f°/s at top speed (a full roll in %.0f s; its lift turns round with it, so it comes out about %.0f "
                    + "blocks lower and nose down: roll with height to spare)%s.\n", roll, 360 / roll, Math.ceil(rollDrop / 5) * 5, gyros == 0 && !fc
                    ? "; nothing else levels it, so a lean the pilot leaves stays and slowly tightens into a turn and a "
                    + "sink toward the low wing: the pilot keeps it level, which is also what lets it roll and loop" : ""));
            if (roll < ROLL_BAD) faults.add(String.format(Locale.ROOT, "its ailerons barely roll it (%.0f°/s at full stick): "
                    + "longer aileron strips farther out along the wings, of Symmetric Sails (they meet the air hardest)", roll));
            else if (roll < ROLL_SLOW) notes.add(String.format(Locale.ROOT, "it rolls slowly (%.0f°/s at full stick)", roll));
        }
        if (gyros == 0 && !fc && other < weight && !ailerons) faults.add("nothing holds its wings level side to side: a wing lifts "
                + "the way it faces however the plane leans, so the smallest lean grows into a spiral down unless the pilot can "
                + "roll it back. Give it ailerons: near each wingtip a Swivel Bearing facing out along the wing with a strip of "
                + "Symmetric Sails glued out from its face (its own glue box) as the wing's trailing edge, its cog turned by a "
                + "Tilt Adapter that the stick's Left and Right signals swing (Redstone Links on the adapter's two sides). An "
                + "Aeroworks Gyroscope turned by an engine on board holds it level instead, but it also fights every roll and loop, "
                + "so it is the choice only for a plane meant to fly itself");
        // It levels only by swinging and throttling its thrusters, which at cruise push little, so it is judged as a
        // quarter-strength gyroscope: the book's jet with its wing far ahead of the centre of mass passed as a full one
        // and looped over on the runway; with the wing over it, it flew level.
        double gyro = held ? FC_LEVEL : gyros == 0 ? 0 : spin / gyros;
        // A flight computer holds a nose-up or nose-down trim only by swinging its thrusters, and every swing pushes
        // forward too: the book's first laid-out jet, wing a little off its balance, sped up past its set speed and
        // climbed away while holding level. So its wing must balance it fore and aft by itself (judged with nothing
        // levelling it), and the computer only steadies it.
        if (held && gyros == 0) {
            Trial bare = trial(b, w, side, best, v, 0, 0);
            if (Math.abs(bare.full().trim()) > FC_TRIM || bare.cruise() != null && Math.abs(bare.cruise().trim()) > FC_TRIM) {
                double fix = 0;
                for (double d = 1; d <= 6 && fix == 0; d++)
                    for (double shift : new double[] {-d, d}) {
                        Trial t = trial(b, w, side, best, v, shift, 0);
                        if (fix == 0 && Math.abs(t.full().trim()) <= FC_TRIM && (t.cruise() == null || Math.abs(t.cruise().trim()) <= FC_TRIM))
                            fix = shift;
                    }
                faults.add(String.format(Locale.ROOT, "its wing doesn't balance it fore and aft (left to itself it trims %.0f° nose %s), "
                        + "and its flight computer holds that only by swinging its thrusters, which pushes it faster and faster",
                        Math.abs(bare.full().trim()), bare.full().trim() > 0 ? "up" : "down")
                        + (fix == 0 ? "; move the wing over the centre of mass" : String.format(Locale.ROOT, ": with its wing %.0f "
                        + "block%s further toward the %s it balances", Math.abs(fix), Math.abs(fix) == 1 ? "" : "s", fix > 0 ? "nose" : "tail")));
            }
        }
        if (SEARCH.get() && !faults.isEmpty()) return;
        // A plane the pilot flies, with an elevator and nothing levelling it, is judged as it is flown (see flown()).
        Set<Part> elevator = gyro == 0 && !fc ? elevator(surfaces) : Set.of();
        if (!elevator.isEmpty()) {
            flown(b, w, side, best, v, elevator, out, faults, notes);
            return;
        }
        Trial trial = trial(b, w, side, best, v, 0, gyro);
        out.append(trial.describe());
        if (trial.ok()) {
            pitchControl(b, w, side, best, v, gyro, elevator(surfaces), trial, out, faults, notes);
            return;
        }
        double fix = 0;
        for (double d = 1; d <= 6 && fix == 0; d++)
            for (double shift : new double[] {-d, d}) if (fix == 0 && trial(b, w, side, best, v, shift, gyro).ok()) fix = shift;
        if (fix != 0) {
            faults.add(trial.problem() + String.format(Locale.ROOT, ". With its wings %.0f block%s further toward the %s (or "
                    + "about %.0f mass x blocks of weight moved toward the %s) it flies steadily", Math.abs(fix),
                    Math.abs(fix) == 1 ? "" : "s", fix > 0 ? "nose" : "tail", Math.abs(fix) * (b.m - w.mass()), fix > 0 ? "tail" : "nose"));
            return;
        }
        double need = 0;
        for (double g : new double[] {0.125, 0.25, 0.5, 0.75, 1}) if (need == 0 && g > gyro && trial(b, w, side, best, v, 0, g).ok()) need = g;
        faults.add(trial.problem() + (need > 0 ? String.format(Locale.ROOT, ". Nothing in the air levels a ship by itself and "
                + "moving its wings doesn't settle it; %s turning at least %d RPM holds it level (full strength at %d RPM; it "
                + "takes its shaft from below and draws 16 stress units per RPM from an engine on board), though it also "
                + "stops it rolling and looping", gyros == 0
                ? "an Aeroworks Gyroscope" : "its Gyroscope", (int) Math.round(need * GYRO_RPM), (int) GYRO_RPM)
                : ". Neither moving its wings nor a Gyroscope settles it: bring the thrusters' line level with the centre of "
                + "mass and keep the wings even around it"));
    }

    /**
     * Smart Vector Thruster push at full: its maxThrust (6000; the small one 2000), in the same units as Create
     * Propulsion's thrusters (measured: thrust level 1 of 15 pushed a sled like 400). The nozzle swings 30 degrees (the
     * small one 90), so the computer also steers and levels with it. Lava burns 1000 mB a minute at full, diesel 500,
     * gasoline 250; a test jet cruising at 28 blocks/s on two burned about 25 mB of lava a minute each.
     */
    private static final double SMART_THRUST = 6000, SMART_SMALL_THRUST = 2000;
    /** A flight computer's levelling, as a share of a full-speed gyroscope's (see the flight trial). */
    private static final double FC_LEVEL = 0.25;
    /** How far off level a flight-computer plane may trim by itself, degrees, for the computer to steady it at its set speed. */
    private static final double FC_TRIM = 2;
    /** The forward speed a laid-out jet's Velocity Coupler is set to, blocks/s (the coupler's own default is 5). */
    static final double JET_SPEED = 30;
    /** The yaw rate a laid-out jet's Angular Velocity Coupler allows each way, rad/s (its own default is 0.2). */
    static final double JET_TURN = 0.3;
    /**
     * Rolling drag of one Offroad wheel mount with a tire in it, per block/s: (0.075 + 0.3 x brake) x 20 x min(m, S) x
     * speed, from WheelMountBlockEntity, where m is the whole body's mass felt at the wheel (not its share of the weight,
     * and not lightened as the wings lift) and S the mount's suspension setting (5 to 180, 10 as placed). So every
     * wheel on a plane drags 1.5 x S per block/s until it leaves the ground, and full brake (redstone into its top) is 5
     * times that. Its spring holds up to 260 x min(m, S) before it bottoms out. Measured on a runway: a sled pushed by
     * 460 on three tired mounts ran 9.1 blocks/s at setting 10 and 16.3 at 5, as this gives (a Grindstone sled kept
     * speeding up past 50: it barely touches the ground's friction).
     */
    private static final double WHEEL_ROLL = 1.5, WHEEL_SUSPENSION = 10, WHEEL_LOWEST = 5, WHEEL_BRAKE = 5;
    private static final String TIRE_SETTING = "a Tire in each Wheel Mount and each mount's suspension scrolled down to 5 (its lowest; "
            + "the wheels drag in proportion to it)";

    /** Ground runs, blocks: longer than the first is a long field; longer than the second is no use. */
    private static final double RUN_LONG = 60, RUN_BAD = 150;
    /** Lift-off must come at no more than this share of the speed its wheels top out at (see the take-off run). */
    private static final double LIFTOFF_SHARE = 0.85;
    /**
     * How much faster than its wings' level lift-off speed a plane on wheels really leaves the ground. On its gear its
     * nose sits level or a little down, so the air meets its flat wing and tail from a shade above and presses them
     * down, and it lifts off only once the pilot raises the nose. Measured in a test world: two of the book's biplanes,
     * nose raised with the stick as they rolled, left the ground at 21.5 and 23 blocks/s where level lift equals their
     * weight at 19.6 and 20; one held level never left the ground at all at 23.8.
     */
    private static final double ROTATE = 1.1;
    /** How far a pilot raises the nose on the main wheels to lift off, radians, if the tail clears the ground. */
    private static final double NOSE_UP = Math.toRadians(10);
    /** The most a plane leans its nose up in level flight to carry its weight, radians, held with the stick. */
    private static final double CRUISE_UP = Math.toRadians(2.5);

    /**
     * How long full throttle takes to become full push, seconds: the lever, the controller and the propeller come up one
     * after the other. Measured: seven planes ran 12 to 76 blocks where full push from the first moment gives a third.
     */
    private static final double SPIN_UP = 2.5;

    /** The speed its wheels top out at with the wings carrying none of its weight. */
    private static double groundTop(Body b, List<double[]> push, double drag, int wheels, double setting) {
        double t0 = 0, t1 = drag + wheels * WHEEL_ROLL * Math.min(b.m, setting);
        for (double[] k : push) {
            t0 += k[0];
            if (k[1] < Double.MAX_VALUE) t1 += k[0] / k[1];
        }
        return t0 / t1;
    }

    /** How far its nose can lift, turning on its hindmost wheels, before something behind them touches the ground, radians. */
    private static double clearance(Body b, List<Part> mounts, Direction best) {
        double axle = Double.MAX_VALUE, lean = Math.PI / 2;
        for (Part p : mounts) axle = Math.min(axle, forward(b, best, p.cx(), p.cz()));
        double ground = mounts.stream().mapToInt(p -> p.pos.getY()).min().orElse(0) - WHEEL_FOOT;
        for (Part p : b.parts) {
            double back = axle - forward(b, best, p.cx(), p.cz()) + 0.5;
            if (p.mass > 0 && back > 1) lean = Math.min(lean, Math.atan2(p.pos.getY() - ground, back));
        }
        return Math.max(0, lean);
    }

    /** The height a plane's field is judged at. */
    private static final double GROUND_Y = 70;

    /**
     * The run along the ground to take off and to stop after landing, worked out step by step: the propellers' push
     * (falling toward their airflow), Sable's damping and the wings' drag, and what the plane stands on. Wheel mounts
     * drag in proportion to speed and the load on them, which is what makes a wheeled plane need a long field; blocks
     * slide with their Sable friction against the weight the wings don't yet carry (a Grindstone's 0.05 rolls almost
     * freely; planks and most blocks, 1, barely slide). Landing: it touches down near its take-off speed, and stops on
     * its friction, on wheel brakes, or on its propellers turned backwards (a Gearshift in each propeller line).
     */
    private static void ground(Body b, Wings w, List<Thrust> side, Direction best, double p0, double other, double takeoff,
            StringBuilder out, List<String> faults, List<String> notes) {
        // Judged on a field at about y 70, where most are; the air there is thicker than at y 100, where it flies.
        double weight = G * b.m;
        p0 = pressure(GROUND_Y);
        takeoff = ROTATE * (weight - other) / (w.up * p0);
        List<double[]> push = new ArrayList<>(); // force, airflow
        for (Thrust t : side)
            if (t.dir == best || t.reversible && t.dir == best.getOpposite()) push.add(new double[] {t.force * p0, t.airflow});
        if (push.isEmpty()) return;
        List<Part> mounts = b.parts.stream().filter(p -> p.id.equals("offroad:wheel_mount")).toList();
        // What touches the ground: the bottom row's blocks whose shape reaches the bottom of their cell (not a top slab).
        BlockGetter g = b.level != null ? b.level : EmptyBlockGetter.INSTANCE;
        List<Part> feet = mounts.isEmpty() ? b.parts.stream().filter(p -> p.pos.getY() == b.minY && p.mass > 0 && touchesBelow(g, p)).toList()
                : mounts;
        if (feet.isEmpty()) return;
        Direction right = best.getClockWise();
        double fore0 = Double.MAX_VALUE, fore1 = -Double.MAX_VALUE, side0 = Double.MAX_VALUE, side1 = -Double.MAX_VALUE, mu = 0;
        for (Part p : feet) {
            double f = forward(b, best, p.cx(), p.cz()), r = forward(b, right, p.cx(), p.cz());
            fore0 = Math.min(fore0, f - 0.5);
            fore1 = Math.max(fore1, f + 0.5);
            side0 = Math.min(side0, r - 0.5);
            side1 = Math.max(side1, r + 0.5);
            mu += friction(p.state);
        }
        mu /= feet.size();
        int wheels = mounts.size();
        String gear = wheels > 0 ? wheels + " wheel mount" + (wheels == 1 ? "" : "s")
                : feet.stream().map(p -> p.state.getBlock().getName().getString()).distinct().limit(3).reduce((a, c) -> a + ", " + c).orElse("")
                + String.format(Locale.ROOT, " (sliding friction %.2f)", mu);
        long grind = feet.stream().filter(p -> p.id.equals("minecraft:grindstone")).count();
        if (wheels == 0 && grind > 0) {
            String why = "it stands on Grindstones, which aren't landing gear: they skid on the ground with no tire, steering or "
                    + "brakes. Give it Wheel Mounts with a Tire in each (one under the nose, two just behind the centre of mass, each "
                    + "mount facing sideways so its wheel hangs beside it), suspension scrolled down to 5";
            if (Drives.canMake(new Drives.Part("offroad:wheel_mount", "landing gear"))) faults.add(why);
            else notes.add(why.replace("Give it", "Once the player can make them, give it") + "; until then tell the player the Grindstones only stand in for wheels");
        }
        // A tail-dragger: wheels ahead of the middle and the tail resting on the ground, its nose raised a little.
        double nose = 0;
        if (fore0 > 0 && !mounts.isEmpty()) {
            Part tail = null;
            double lean = Math.toRadians(TAIL_LEAN);
            double axle = fore0 + 0.5, ground = mounts.stream().mapToInt(p -> p.pos.getY()).min().orElse(0) - WHEEL_FOOT;
            for (Part p : b.parts) {
                double back = axle - forward(b, best, p.cx(), p.cz()) + 0.5;
                if (p.mass <= 0 || back < axle + 1 || Math.atan2(p.pos.getY() - ground, back) >= lean) continue;
                lean = Math.atan2(p.pos.getY() - ground, back);
                tail = p;
            }
            if (tail != null) {
                feet = new ArrayList<>(feet);
                feet.add(tail);
                fore0 = forward(b, best, tail.cx(), tail.cz());
                nose = Math.min(NOSE_UP, lean);
                out.append(String.format(Locale.ROOT, "- Parked it rests on its wheels and its tail (at %s), nose about %.0f° up, "
                        + "so its wings meet the air from below and lift it early.\n", xyz(tail.pos), Math.toDegrees(lean)));
            }
        }
        if (fore0 > 0 || fore1 < 0) {
            faults.add(String.format(Locale.ROOT, "it can't stand on the ground: everything it rests on (%s) is %s its centre of "
                    + "mass, so it tips onto its %s; put landing gear both ahead of and behind the centre of mass (a nose wheel "
                    + "and two mains just behind it)", gear, fore0 > 0 ? "ahead of" : "behind", fore0 > 0 ? "tail" : "nose"));
            return;
        }
        if (side0 > -0.5 || side1 < 0.5) {
            faults.add("it can't stand on the ground: what it rests on (" + gear + ") is all on one side of its centre of mass, "
                    + "so it tips onto a wing; put gear on both sides");
            return;
        }
        propClearance(b, feet, best, faults);
        double drag = DAMP * b.m + w.drag(best.getAxis(), p0);
        // Take-off: from standing, until the wings carry the weight. Wheel mounts placed in a model have no setting yet;
        // the player is told to turn them down to 5, so that is what the run is judged at, with the default for comparison.
        double setting = wheels > 0 ? suspension(b, mounts) : 0;
        boolean told = wheels > 0 && Double.isNaN(setting);
        if (told) setting = WHEEL_LOWEST;
        if (wheels > 0 && b.m / wheels > 23.6 * Math.min(b.m, setting))
            faults.add(String.format(Locale.ROOT, "each Wheel Mount carries about %.0f mass, more than its suspension holds at %.0f "
                    + "(about %.0f): it bottoms out; add a mount or set them higher (each step up adds drag)", b.m / wheels, setting,
                    23.6 * Math.min(b.m, setting)));
        double[] run = takeoffRun(b, w, push, p0, other, drag, wheels, mu, setting, nose);
        // A plane that sits level and doesn't come up by itself: the pilot pulls the nose up as it rolls.
        double top = wheels > 0 ? groundTop(b, push, drag, wheels, setting) : Double.MAX_VALUE;
        if (nose == 0 && wheels > 0 && (run[2] > 0 || takeoff > LIFTOFF_SHARE * top) && !elevator(surfaces(b, w, best)).isEmpty()) {
            nose = Math.min(NOSE_UP, clearance(b, mounts, best));
            run = takeoffRun(b, w, push, p0, other, drag, wheels, mu, setting, nose);
        }
        if (nose > 0 && run[2] == 0) takeoff = run[3];
        double x = run[0], t = run[1];
        if (run[2] > 0) {
            double tops = run[3];
            double[] low = wheels > 0 && setting > WHEEL_LOWEST ? takeoffRun(b, w, push, p0, other, drag, wheels, mu, WHEEL_LOWEST, nose) : null;
            faults.add(String.format(Locale.ROOT, "it never gets off the ground: on its %s it %s, short of the %.1f blocks/s its "
                    + "wings need, because what it stands on drags too hard. %s", gear, tops < 0.1 ? "doesn't move at all"
                    : String.format(Locale.ROOT, "tops out at %.1f blocks/s", tops), takeoff, wheels == 0
                    ? "Stand it on Wheel Mounts with Tires instead (one under the nose, two just behind the centre of mass)"
                    : low != null && low[2] == 0 ? String.format(Locale.ROOT, "Scroll each Wheel Mount's suspension down to 5: "
                    + "wheels drag in proportion to it, and at 5 it lifts off after about %.0f blocks", low[0])
                    : "Each Wheel Mount drags " + WHEEL_ROLL + " x its suspension setting per block/s until the plane leaves the "
                    + "ground, so use as few as stand it (three), set to 5, with more forward thrust or more wing to lift off sooner"));
            return;
        }
        // The speed its wheels top out at with the wings carrying none of it. Measured in a test world: a biplane this check
        // said lifts off at 14.5 blocks/s in 43 blocks had wheels topping out about 15.4; it crept up to 16 and needed 80
        // blocks. So lift-off has to come well short of the wheels' top speed for the run to be what it says.
        if (wheels > 0) {
            FIGURES.get().put("groundTop", top);
            if (takeoff > LIFTOFF_SHARE * top)
                faults.add(String.format(Locale.ROOT, "it barely gets off the ground: its wheels top out at about %.1f blocks/s and "
                        + "its wings need %.1f, so it creeps up to flying speed over a much longer run than it should; more wing "
                        + "(a deeper chord) or more thrust gives it a clear margin", top, takeoff));
        }
        if (told) {
            double[] dflt = takeoffRun(b, w, push, p0, other, drag, wheels, mu, WHEEL_SUSPENSION, nose);
            notes.add(dflt[2] > 0 ? "it only gets off the ground with " + TIRE_SETTING + ": at the default 10 it never reaches flying speed; "
                    + "tell the player" : String.format(Locale.ROOT, "its runs assume %s (at the default 10 the take-off run is about %.0f "
                    + "blocks); tell the player", TIRE_SETTING, dflt[0]));
        }
        // Landing: touching down at take-off speed with the propellers idle, braked or reversed.
        boolean reverse = reverser(b), brakes = wheels > 0;
        double idle = stop(b, w, p0, other, takeoff, drag, wheels, setting, mu, 0, 1), back = 0, braked = 0;
        if (reverse) {
            for (double[] k : push) back += k[0];
            back = stop(b, w, p0, other, takeoff, drag, wheels, setting, mu, back, 1);
        }
        if (brakes) braked = stop(b, w, p0, other, takeoff, drag, wheels, setting, mu, 0, WHEEL_BRAKE);
        double land = reverse ? back : brakes ? braked : idle;
        out.append(String.format(Locale.ROOT, "- On the ground it stands on %s: from a field at about y %d its take-off run is about %.0f blocks (%.0f s), "
                + "lifting off at %.1f blocks/s with its nose raised a little (a pilot eases the stick back; held nose-down it stays on its wheels), and after touching down at about %.0f blocks/s it stops in about %.0f blocks %s.\n", gear, (int) GROUND_Y, x, t,
                takeoff, takeoff, land,
                reverse ? String.format(Locale.ROOT, "with its propellers reversed (Gearshift lever on; %.0f with them just idle)", idle)
                : brakes ? String.format(Locale.ROOT, "on full wheel brakes (redstone into the mounts' tops; %.0f rolling free)", idle)
                : "rolling on its own friction with the propellers idle"));
        // Measured with the stick pulled at once, after 1 s and after 1.6 s: 13, 18 and 30 blocks on two wheels (12 worked
        // out), 22, 29 and 41 on four (11 worked out), which must first turn the nose up from level.
        if (wheels > 0) out.append(String.format(Locale.ROOT, "- That run is for a pilot who pulls back at once. One who eases back a second or "
                + "two later needs up to about %.0f blocks: give the player that longer figure for their field.\n", x * (wheels > 2 ? 3.7 : 2.5)));
        FIGURES.get().put("run", x);
        FIGURES.get().put("stop", land);
        FIGURES.get().put("liftoff", takeoff);
        double field = Math.max(x, land);
        if (field > RUN_BAD) faults.add(String.format(Locale.ROOT, "it needs a field about %.0f blocks long (%.0f to take off, "
                + "%.0f to stop), too long to be of use. %s", field, x, land, wheels > 0 ? "Each Wheel Mount drags "
                + WHEEL_ROLL + " x its suspension setting per block/s until the plane leaves the ground: three mounts set to 5, "
                + "more forward thrust or more wing shorten the run, and a Gearshift in each propeller line reverses them to stop"
                : !reverse && land > x ? "Put a Gearshift in each propeller line, on a lever at the pilot's hand: reversed, the "
                + "propellers stop it in a few blocks" : "More forward thrust or more wing shortens the run"));
        else if (field > RUN_LONG) notes.add(String.format(Locale.ROOT, "it needs a long field: about %.0f blocks to take off and "
                + "%.0f to stop%s", x, land, !reverse ? "; a Gearshift in each propeller line, on a lever at the pilot's hand, "
                + "reverses them and stops it in a few blocks" : ""));
        if (!reverse && wheels == 0 && mu < 0.3 && idle > 2 * x)
            notes.add(String.format(Locale.ROOT, "nothing stops it after landing but its own drag (about %.0f blocks): a Gearshift "
                    + "in each propeller line, on a lever at the pilot's hand, turns them backwards as an air brake", idle));
    }

    /**
     * How far below its block a Wheel Mount with a Tire stands on the ground, at suspension 5 with the plane's weight on
     * it. Measured on the book's plane: the mains' blocks stood 0.79 to 0.81 above the runway, the lighter nose 0.95.
     */
    static final double WHEEL_FOOT = 0.8;
    /** The most a tail-dragger leans back on its tail and still stands, sees and rolls, degrees. */
    private static final double TAIL_LEAN = 25;
    /** The least gap between a propeller's swept disc and the ground it stands on, blocks. */
    private static final double PROP_CLEAR = 0.5;

    /**
     * A propeller on its nose or tail must clear the ground, parked on what it stands on: its tips sweep a circle round
     * the bearing's axis, and the ground runs on the line through its front and back feet. Measured: the book's plane,
     * level on three Wheel Mounts with a propeller set a block lower on its nose, its lowest tip 0.01 above the runway,
     * struck the ground at 20 blocks/s as its nose dipped climbing out low, and spun off the field.
     */
    private static void propClearance(Body b, List<Part> feet, Direction best, List<String> faults) {
        // The ground line, along the way it flies: through the lowest foot of the front-most and of the back-most row.
        double f0 = Double.MAX_VALUE, f1 = -Double.MAX_VALUE;
        for (Part p : feet) {
            double f = forward(b, best, p.cx(), p.cz());
            f0 = Math.min(f0, f);
            f1 = Math.max(f1, f);
        }
        double y0 = Double.MAX_VALUE, y1 = Double.MAX_VALUE;
        for (Part p : feet) {
            double f = forward(b, best, p.cx(), p.cz()), y = p.pos.getY() - (p.id.equals("offroad:wheel_mount") ? WHEEL_FOOT : 0);
            if (f < f0 + 0.5) y0 = Math.min(y0, y);
            if (f > f1 - 0.5) y1 = Math.min(y1, y);
        }
        double slope = f1 - f0 < 0.5 ? 0 : (y1 - y0) / (f1 - f0), base0 = f1 - f0 < 0.5 ? Math.min(y0, y1) : y0;
        for (Part p : b.parts) {
            Direction f = facing(p.state);
            if (!p.id.endsWith("propeller_bearing") || f == null || !f.getAxis().isHorizontal()) continue;
            Set<BlockPos> cells = propeller(b.blocks, p.pos, f);
            if (cells.stream().noneMatch(q -> b.blocks.get(q).is(SAILS))) continue;
            // The swept circle's radius: the farthest corner of any of its cells from the axis through the bearing.
            double ax = p.pos.getX() + 0.5, ay = p.pos.getY() + 0.5, az = p.pos.getZ() + 0.5, r = 0, front = -Double.MAX_VALUE;
            for (BlockPos q : cells) {
                for (int i = 0; i <= 1; i++)
                    for (int j = 0; j <= 1; j++) {
                        double side = f.getAxis() == Direction.Axis.Z ? q.getX() + i - ax : q.getZ() + i - az;
                        r = Math.max(r, Math.hypot(side, q.getY() + j - ay));
                    }
                front = Math.max(front, Math.abs(forward(b, best, q.getX() + 0.5, q.getZ() + 0.5)));
            }
            double at = forward(b, best, p.pos.getX() + 0.5, p.pos.getZ() + 0.5) >= 0 ? front : -front;
            double ground = base0 + slope * (at - f0), gap = ay - r - ground;
            if (gap >= PROP_CLEAR) continue;
            faults.add(String.format(Locale.ROOT, "the propeller on the Propeller Bearing at %s %s: parked on its gear, its "
                    + "lowest tip sweeps %s the ground, and the least dip of the nose near the ground strikes it. Keep its tips "
                    + "at least half a block clear: a taller nose leg (the nose Wheel Mount a block lower, under a block of the "
                    + "body), the propeller higher on the nose (mind the pilot's view), or shorter blades", xyz(p.pos),
                    gap < 0 ? "hits the ground" : "barely clears the ground", gap < 0 ? String.format(Locale.ROOT, "%.1f blocks into",
                    -gap) : String.format(Locale.ROOT, "only %.1f blocks above", gap)));
        }
    }

    /**
     * The lift of its flat wings per block/s and pressure with its nose {@code nose} radians up: their own lift, and the
     * air meeting them from below, which their parallel drag pushes straight up.
     */
    private static double pitched(Wings w, double nose) {
        return w.up * Math.cos(nose) + w.parallel[Direction.Axis.Y.ordinal()] * Math.sin(nose);
    }

    /**
     * {x, t, stuck 1/0, top speed}: the take-off run from standing with wheel mounts at {@code setting} and its nose
     * {@code nose} radians up (a tail-dragger's lean, or raised with the stick), which tips its propellers' push up too.
     */
    private static double[] takeoffRun(Body b, Wings w, List<double[]> push, double p0, double other, double drag, int wheels,
            double mu, double setting, double nose) {
        double weight = G * b.m, u = 0, x = 0, t = 0, dt = 0.025, sin = Math.sin(nose);
        while (true) {
            double thrust = 0, wing = pitched(w, nose) * p0 * u / ROTATE;
            for (double[] k : push) thrust += k[1] < Double.MAX_VALUE ? k[0] * Math.max(0, 1 - u / k[1]) : k[0];
            thrust *= Math.min(1, t / SPIN_UP);
            double lift = other + wing + thrust * sin;
            if (lift >= weight) return new double[] {x, t, 0, u};
            double load = weight - lift;
            thrust -= wing * sin;
            double roll = wheels > 0 ? wheels * WHEEL_ROLL * Math.min(b.m, setting) * u : mu * load;
            if (u < 1e-6 && wheels == 0 && thrust <= roll && t >= SPIN_UP) return new double[] {x, t, 1, u};
            double a = (thrust - drag * u - roll) / b.m;
            u = Math.max(0, u + a * dt);
            x += u * dt;
            t += dt;
            if (t > 60 || a < 1e-4 && t > SPIN_UP) return new double[] {x, t, 1, u};
        }
    }

    /**
     * The wheel mounts' suspension setting (their average), from the design's block data or the world's block entities, or
     * NaN when neither says.
     */
    static double suspension(Body b, List<Part> mounts) {
        if (BlockData.known()) return mounts.stream().mapToInt(p -> BlockData.at(p.pos).getInt("ScrollValue")).average().orElse(Double.NaN);
        if (!(b.level instanceof net.minecraft.world.level.Level lvl)) return Double.NaN;
        double sum = 0;
        int n = 0;
        for (Part p : mounts) {
            var be = lvl.getBlockEntity(p.pos);
            if (be == null) continue;
            var tag = be.saveWithoutMetadata(lvl.registryAccess());
            if (!tag.contains("ScrollValue")) continue;
            sum += tag.getInt("ScrollValue");
            n++;
        }
        return n == 0 ? Double.NaN : sum / n;
    }

    private static boolean touchesBelow(BlockGetter g, Part p) {
        VoxelShape shape = p.state.getCollisionShape(g, p.pos);
        return !shape.isEmpty() && shape.min(Direction.Axis.Y) < 0.01;
    }

    /** The run to stop from {@code u0}, blocks: drag, the ground's friction (wheel mounts at {@code brake} times) and reverse push. */
    private static double stop(Body b, Wings w, double p0, double other, double u0, double drag, int wheels, double setting,
            double mu, double back, double brake) {
        double weight = G * b.m, u = u0, x = 0, dt = 0.025;
        for (int i = 0; i < 40 * 120 && u > 0.2; i++) {
            double load = Math.max(0, weight - other - w.up * p0 * u);
            double roll = wheels > 0 ? brake * wheels * WHEEL_ROLL * Math.min(b.m, setting) * u : mu * load;
            u = Math.max(0, u - (drag * u + roll + back) / b.m * dt);
            x += u * dt;
        }
        return x;
    }

    /** Whether a lever or link at a Gearshift can turn the propellers it drives backwards. */
    private static boolean reverser(Body b) {
        for (Part p : b.parts) {
            if (!p.id.equals("create:gearshift")) continue;
            boolean worked = false;
            for (Direction d : Direction.values()) {
                BlockState n = b.blocks.get(p.pos.relative(d));
                if (n == null) continue;
                String id = id(n);
                if (id.equals("minecraft:lever") || id.equals("create:redstone_link") || id.endsWith("_button") || id.equals("minecraft:redstone_wire"))
                    worked = true;
            }
            if (!worked) continue;
            if (b.level == null) return true;
            try {
                for (BlockPos q : BuildCheck.network(b.blocks, b.level, p.pos)) {
                    BlockState s = b.blocks.get(q);
                    if (s != null && isPropeller(id(s))) return true;
                }
            } catch (RuntimeException | LinkageError e) {
                return true;
            }
        }
        return false;
    }

    static double friction(BlockState s) {
        try {
            return dev.ryanhcode.sable.physics.config.block_properties.PhysicsBlockPropertyHelper.getFriction(s);
        } catch (RuntimeException | LinkageError e) {
            return 1;
        }
    }

    /** How it flies at full power, and at the power that holds its height (cruise; null when full power can't). */
    private record Trial(Flight full, Flight cruise, boolean onOff, boolean coupler) {
        boolean ok() {
            return !full.flipped() && full.swing() <= 15 && full.trim() > -12 && (cruise == null ? full.climb() > -1
                    : !cruise.flipped() && Math.abs(cruise.trim()) <= 12 && cruise.swing() <= 10);
        }

        String describe() {
            String text = full.describe("at full power");
            if (cruise != null && !full.flipped() && coupler) text += cruise.describe(String.format(Locale.ROOT, "with its Velocity "
                    + "Coupler set to about %.0f blocks/s (where it holds its height)", cruise.speed()));
            else if (cruise != null && !full.flipped()) text += cruise.describe(String.format(Locale.ROOT, "with %.0f%% of its thrust "
                    + "(where it holds its height%s)", cruise.power() * 100, onOff ? "; Solid Fuel Thrusters are only on or off, "
                    + "so that means running them part of the time" : ""));
            return text;
        }

        String problem() {
            if (full.flipped() || full.swing() > 15 || full.trim() <= -12 || cruise == null) return full.problem("at full power");
            return cruise.problem(String.format(Locale.ROOT, "with the %.0f%% of its thrust that holds its height", cruise.power() * 100));
        }
    }

    private static Trial trial(Body b, Wings w, List<Thrust> side, Direction best, double v, double shift, double gyro) {
        Flight full = fly(b, w, side, best, v, shift, gyro, 1);
        if (Boolean.getBoolean("creategalore.planes.debug") && shift == 0) {
            // A hands-off trace from level at 16 blocks/s, to set against the same start in a test world.
            Sim s = new Sim(b, w, side, best, 16, 0, gyro, Set.of());
            for (int i = 0; i <= 15 / Sim.DT; i++) {
                if (i % 20 == 0) System.out.printf(Locale.ROOT, "[hands] t %.1f th %.1f v %.1f vy %.1f%n", i * Sim.DT, Math.toDegrees(s.th), s.speed(), s.vy);
                s.step(0, 1);
            }
        }
        boolean onOff = side.stream().anyMatch(t -> t.what().contains("Solid Fuel"));
        boolean coupler = flightComputer(b) && b.count("create_flight_control:velocity_coupler") > 0;
        if (full.flipped() || full.climb() <= 0) return new Trial(full, null, onOff, coupler);
        double lo = 0, hi = 1;
        Flight cruise = full;
        for (int i = 0; i < 8; i++) {
            double mid = (lo + hi) / 2;
            Flight f = fly(b, w, side, best, v * mid, shift, gyro, mid);
            if (f.flipped() || f.climb() > 0) {
                hi = mid;
                cruise = f;
            } else lo = mid;
        }
        return new Trial(full, cruise, onOff, coupler);
    }

    /**
     * Fore and aft for a plane the pilot flies: an elevator, and nothing (no gyroscope, no flight computer) levelling it.
     * Its wings lift in proportion to its speed, so with the stick left alone it flies level at one speed and climbs when
     * faster; opened to full power from level flight and left alone, the extra lift curves it up and over, as a real
     * plane's does when the pilot opens the throttle and lets go. So it is judged the way it is flown: hands off at the
     * power that holds its height it must fly steadily, and at full power the pilot's stick must hold it level with
     * elevator to spare. Then the elevator's loop (see {@link #pitchControl}).
     */
    private static void flown(Body b, Wings w, List<Thrust> side, Direction best, double v, Set<Part> elevator,
            StringBuilder out, List<String> faults, List<String> notes) {
        Flown f = flown(b, w, side, best, v, 0, elevator);
        out.append(f.text());
        if (f.problem() == null) {
            pitchControl(b, w, side, best, v, 0, elevator, null, out, faults, notes);
            return;
        }
        double fix = 0;
        if (!SEARCH.get())
            for (double d = 1; d <= 6 && fix == 0; d++)
                for (double shift : new double[] {-d, d}) if (fix == 0 && flown(b, w, side, best, v, shift, elevator).problem() == null) fix = shift;
        if (SEARCH.get()) {
            faults.add(f.problem());
            return;
        }
        faults.add(f.problem() + (fix != 0 ? String.format(Locale.ROOT, ". With its wings %.0f block%s further toward the %s (or "
                + "about %.0f mass x blocks of weight moved toward the %s) it flies steadily", Math.abs(fix),
                Math.abs(fix) == 1 ? "" : "s", fix > 0 ? "nose" : "tail", Math.abs(fix) * (b.m - w.mass()), fix > 0 ? "tail" : "nose")
                : ". Moving its wings doesn't settle it: a bigger elevator and stabiliser, a tail farther back, or the propeller's "
                + "push brought level with the centre of mass"));
    }

    /** How far a hand-flown plane may rock nose up and down with the stick left alone (measured: one worked out at 11 held level). */
    private static final double HANDS_SWING = 15;

    /**
     * Whether the stick easily holds a plane that turns over by itself: at full power and at the power that holds its
     * height, within a few degrees and with half its travel to spare. Measured: a twin worked out to nose up and over with
     * the stick left alone held level all through its flight.
     */
    private static boolean easy(Body b, Wings w, List<Thrust> side, Direction best, double v, double shift, Set<Part> elevator,
            double[] full, Flight cruise) {
        // A plane the server lays out itself gets to pick its wing and tail, so it has to fly by itself.
        if (SEARCH.get()) return false;
        double[] low = cruise == null ? full : hold(b, w, side, best, v * cruise.power(), shift, elevator, cruise.power());
        for (double[] h : new double[][] {full, low}) if (h[0] != 0 || h[1] > 5 || h[2] > 0.5) return false;
        return true;
    }

    /** How a pilot-flown plane flies: what it does (text) and what is wrong with it (null if nothing). */
    private record Flown(String text, String problem) {}

    /** Most of the elevator's travel the pilot may need just to hold it level at full power, leaving the rest to fly it. */
    private static final double HOLD_STICK = 0.75;

    private static Flown flown(Body b, Wings w, List<Thrust> side, Direction best, double v, double shift, Set<Part> elevator) {
        Flight full = fly(b, w, side, best, v, shift, 0, 1);
        // The power that holds its height, hands off.
        double lo = 0, hi = 1;
        Flight cruise = null;
        for (int i = 0; i < 8; i++) {
            double mid = (lo + hi) / 2;
            Flight c = fly(b, w, side, best, v * mid, shift, 0, mid);
            if (c.flipped() || c.climb() > 0) {
                hi = mid;
                cruise = c;
            } else lo = mid;
        }
        double[] hold = hold(b, w, side, best, v, shift, elevator, 1);
        StringBuilder text = new StringBuilder();
        if (cruise != null && !cruise.flipped()) text.append(cruise.describe(String.format(Locale.ROOT, "hands off with %.0f%% of its "
                + "thrust (where it holds its height)", cruise.power() * 100)));
        text.append(full.flipped() ? String.format(Locale.ROOT, "- Opened to full power from level flight and left alone, its wings "
                + "lift more the faster it goes, so it noses %s and turns over within %.0f s: after take-off the pilot eases the "
                + "throttle back toward %.0f%% or holds the nose with the stick.\n", full.noseUp() ? "up" : "down",
                Math.max(1, full.flipTime()), cruise == null ? 100 : cruise.power() * 100) : full.describe("at full power, hands off"));
        if (cruise == null || cruise.flipped()) text.append("- With the stick left alone it noses over by itself, so the pilot keeps a "
                + "hand on it the whole flight (or adds a Gyroscope).\n");
        if (hold[0] == 0) text.append(String.format(Locale.ROOT, "- At full power the stick holds it level with about %.0f%% of its "
                + "travel %s%s.\n", hold[2] * 100, hold[3] >= 0 ? "back" : "forward", hold[4] <= -1 ? String.format(Locale.ROOT,
                ", sinking %.1f blocks/s", -hold[4]) : ""));
        String problem = null;
        if (hold[0] == 0 && hold[4] <= -1) problem = String.format(Locale.ROOT, "it can't hold its height: even at full power, held "
                + "level, it sinks %.1f blocks/s", -hold[4]);
        else if ((cruise == null || cruise.flipped()) && !easy(b, w, side, best, v, shift, elevator, hold, cruise)) problem = String.format(Locale.ROOT, "it isn't balanced in flight: even hands off "
                + "at the power that just holds its height it noses %s and turns over", cruise != null && !cruise.noseUp() ? "down" : "up");
        else if (cruise != null && !cruise.flipped() && cruise.swing() > (SEARCH.get() ? 10 : HANDS_SWING)) problem = cruise.problem(String.format(Locale.ROOT, "hands off with the %.0f%% of its thrust "
                + "that holds its height", cruise.power() * 100));
        else if (cruise != null && !cruise.flipped() && Math.abs(cruise.trim()) > 12) problem = cruise.problem(String.format(Locale.ROOT, "hands off with the %.0f%% of "
                + "its thrust that holds its height", cruise.power() * 100));
        else if (hold[0] != 0 || hold[1] > 10 || hold[2] > HOLD_STICK) problem = String.format(Locale.ROOT, "its elevator can't hold "
                + "it at full power: %s", hold[0] != 0 ? "even with the stick held against it, it turns over" : hold[1] > 10
                ? String.format(Locale.ROOT, "with the stick working against it, it still swings %.0f° off level", hold[1])
                : String.format(Locale.ROOT, "holding it level takes %.0f%% of the stick's travel, leaving too little to fly it",
                hold[2] * 100));
        return new Flown(text.toString(), problem);
    }

    /**
     * A pilot holding it level at {@code power} from level flight at {@code v}, with the stick as a pilot works it (firm
     * toward level, eased by how fast the nose already moves, and held further while it stays off): {flipped 1/0, worst
     * degrees off level after the first 5 s, mean stick as a share of full, mean stick sign (+ back), blocks/s climbed
     * over the last 5 s}.
     */
    private static double[] hold(Body b, Wings w, List<Thrust> side, Direction best, double v, double shift, Set<Part> elevator,
            double power) {
        Sim s = new Sim(b, w, side, best, v, shift, 0, elevator);
        double held = 0, worst = 0, stick = 0, sum = 0, y15 = s.y;
        int n = 0;
        for (int i = 1; i <= 20 / Sim.DT; i++) {
            held = Math.max(-SURFACE_LOCK, Math.min(SURFACE_LOCK, held - 1.0 * s.th * Sim.DT));
            double elev = Math.max(-SURFACE_LOCK, Math.min(SURFACE_LOCK, -2.0 * s.th - 0.8 * s.om + held));
            s.step(elev, power);
            double deg = Math.toDegrees(s.th);
            if (Math.abs(deg) > 60) return new double[] {1, Math.abs(deg), 1, Math.signum(elev), 0};
            if (i == Math.round(15 / Sim.DT)) y15 = s.y;
            if (i * Sim.DT > 5) {
                worst = Math.max(worst, Math.abs(deg));
                stick += Math.abs(elev);
                sum += elev;
                n++;
            }
        }
        return new double[] {0, worst, stick / n / SURFACE_LOCK, Math.signum(sum), (s.y - y15) / 5};
    }

    /**
     * The elevator, flown: from level at top speed with the stick pulled fully back (both elevator halves' trailing edges
     * up 45°), and again pushed fully forward; then a whole loop as a pilot flies one (see {@link #loop}). With no elevator
     * it climbs and sinks on its throttle alone.
     */
    private static void pitchControl(Body b, Wings w, List<Thrust> side, Direction best, double v, double gyro, Set<Part> elevator,
            Trial hands, StringBuilder out, List<String> faults, List<String> notes) {
        if (elevator.isEmpty()) {
            if (gyro == 0) notes.add("it has no elevator, so it climbs and sinks only on its throttle and can't loop: two Swivel "
                    + "Bearings at the tail, facing out either side, each with a strip of Symmetric Sails glued out from its face "
                    + "behind a fixed stabiliser and its cog turned by a Tilt Adapter on the stick's Forward and Back signals");
            return;
        }
        Flight up = fly(b, w, side, best, v, 0, gyro, 1, elevator, SURFACE_LOCK);
        Flight down = fly(b, w, side, best, v, 0, gyro, 1, elevator, -SURFACE_LOCK);
        String dive = down.flipped() && !down.noseUp() ? String.format(Locale.ROOT, "pushed fully forward it noses down past 60° "
                + "within %.0f s", Math.max(1, down.flipTime())) : String.format(Locale.ROOT, "pushed fully forward it settles "
                + "%.0f° nose %s", Math.abs(down.trim()), down.trim() >= 0 ? "up" : "down");
        String pull = up.flipped() ? up.noseUp() ? String.format(Locale.ROOT, "pulled fully back it noses up past 60° within %.0f s",
                Math.max(1, up.flipTime())) : "pulled fully back it doesn't lift the nose" : String.format(Locale.ROOT,
                "pulled fully back it only holds %.0f° nose %s", Math.abs(up.trim()), up.trim() >= 0 ? "up" : "down");
        out.append(String.format(Locale.ROOT, "- Elevator: %s; %s.\n", pull, dive));
        if (gyro > 0) {
            notes.add("its Gyroscope holds it level against the elevator, so it can't loop while the gyroscope is turning");
            return;
        }
        Loop loop = loop(b, w, side, best, v, elevator);
        if (loop.round()) {
            FIGURES.get().put("loop", loop.time());
            FIGURES.get().put("loopDrop", loop.drop());
            FIGURES.get().put("loopEntry", loop.entry());
            out.append(String.format(Locale.ROOT, "- Loops: from level flight at full power, pull the stick fully back and hold it "
                    + "all the way round until the nose is level again, keeping the wings level with the stick, then ease it; it "
                    + "takes about %.0f s, goes over the top at about %.0f blocks/s and the whole manoeuvre drops about %.0f blocks, "
                    + "so start it at least %.0f blocks above the ground.\n", loop.time(), loop.slowest(), Math.max(0, loop.drop()),
                    Math.max(0, loop.drop()) + 20));
            return;
        }
        if (b.parts.stream().filter(p -> p.id.endsWith("_seat")).count() >= CARRIER_SEATS) {
            // Measured: the twin with six seats held level and banked well, and crashed when made to loop.
            notes.add("it is a carrier, not a stunt plane: its elevator can't bring it round a loop, so tell the player to fly it "
                    + "level and in banked turns only");
            return;
        }
        String why = loop.slowest() <= LOOP_SLOWEST ? String.format(Locale.ROOT, "pulled from level flight at full power it runs "
                + "out of speed going up (%.1f blocks/s) and falls back", Math.max(0, loop.slowest())) : loop.turned() ? String.format(
                Locale.ROOT, "pulled from level flight at full power it crawls round in %.0f s, over the top at %.0f blocks/s, and a "
                + "plane that slow stalls nose high and falls off sideways", loop.time(), loop.slowest())
                : "pulled from level flight at full power it doesn't come round";
        faults.add("its elevator can't loop it: " + why + "; a bigger elevator (longer strips on its Swivel Bearings), a tail "
                + "farther back, more thrust or a lighter plane lets it loop");
    }

    /** Aeroworks' gyroscope: full strength at this RPM, a critically damped pull back to level (omega 3, damping 0.9). */
    private static final double GYRO_RPM = 256;

    /** Twenty seconds of flight from level at one power, worked out step by step: how the ship pitches and moves. */
    private record Flight(boolean flipped, boolean noseUp, double flipTime, double climb, double trim, double swing, double speed,
                          double power) {
        String describe(String how) {
            if (flipped) return String.format(Locale.ROOT, "- Flown %s, it noses %s and turns over within %.0f s.\n", how,
                    noseUp ? "up" : "down", Math.max(1, flipTime));
            return String.format(Locale.ROOT, "- Flown %s, it settles at %.0f blocks/s, %.0f° nose %s, %s %.1f blocks/s%s.\n", how,
                    speed, Math.abs(trim), trim >= 0 ? "up" : "down", climb >= 0 ? "climbing" : "sinking", Math.abs(climb),
                    swing > 3 ? String.format(Locale.ROOT, ", rocking %.0f° up and down", swing) : "");
        }

        String problem(String how) {
            if (flipped) return String.format(Locale.ROOT, "it isn't balanced in flight: %s it noses %s and turns over within "
                    + "%.0f s", how, noseUp ? "up" : "down", Math.max(1, flipTime));
            if (swing > 10) return String.format(Locale.ROOT, "it isn't steady in flight: %s it rocks %.0f° nose up and down", how, swing);
            if (climb <= -1) return String.format(Locale.ROOT, "it can't hold its height: %s it settles %.0f° nose %s and sinks "
                    + "%.1f blocks/s", how, Math.abs(trim), trim >= 0 ? "up" : "down", -climb);
            return String.format(Locale.ROOT, "it doesn't fly level: %s it flies %.0f° nose %s", how, Math.abs(trim),
                    trim >= 0 ? "up" : "down");
        }
    }

    /**
     * Flies the ship in its fore-and-aft plane with Sable's own rules: weight, damping (0.09 x mass and x inertia,
     * measured), each lift block's lift and drag at its own speed through the air, and each thruster or propeller
     * pushing where it sits. Starts level at top speed; shift moves every wing that far toward the nose.
     */
    private static Flight fly(Body b, Wings w, List<Thrust> side, Direction best, double v0, double shift, double gyro,
            double power) {
        return fly(b, w, side, best, v0, shift, gyro, power, Set.of(), 0);
    }

    /** As above, with the elevator's parts ({@code flaps}) tipped {@code elev} radians, trailing edge up (stick back) if positive. */
    private static Flight fly(Body b, Wings w, List<Thrust> side, Direction best, double v0, double shift, double gyro,
            double power, Set<Part> flaps, double elev) {
        Sim s = new Sim(b, w, side, best, v0, shift, gyro, flaps);
        double minTh = 0, maxTh = 0, sumTh = 0, y15 = 0;
        int counted = 0;
        for (int step = 1; step <= 800; step++) {
            s.step(elev, power);
            double deg = Math.toDegrees(s.th);
            if (Math.abs(deg) > 60) return new Flight(true, deg > 0, step * Sim.DT, 0, 0, 0, 0, power);
            if (step == 600) y15 = s.y;
            if (step > 600) {
                minTh = counted == 0 ? deg : Math.min(minTh, deg);
                maxTh = counted == 0 ? deg : Math.max(maxTh, deg);
                sumTh += deg;
                counted++;
            }
        }
        return new Flight(false, false, 0, (s.y - y15) / 5, sumTh / counted, maxTh - minTh, s.speed(), power);
    }

    /**
     * The ship flown in its fore-and-aft plane with Sable's own rules, a step at a time: weight, damping (0.09 x mass and
     * x inertia, measured), each lift block's lift and drag at its own speed through the air, and each thruster or
     * propeller pushing where it sits. Starts level at {@code v0}; shift moves every wing that far toward the nose; the
     * elevator's parts ({@code flaps}) tip by the angle each step is given.
     */
    private static final class Sim {
        static final double DT = 0.025;
        final List<double[]> lifts = new ArrayList<>(), pushes = new ArrayList<>();
        final double m, inertia, scale;
        double x, y = TAKEOFF_Y, vx, vy, th, om, felt;

        Sim(Body b, Wings w, List<Thrust> side, Direction best, double v0, double shift, double gyro, Set<Part> flaps) {
            java.util.IdentityHashMap<Part, Wings.Wing> wingOf = new java.util.IdentityHashMap<>();
            for (Wings.Wing wing : w.all) wingOf.put(wing.part, wing);
            int n = b.parts.size();
            double[] pa = new double[n], ph = new double[n];
            double mass = 0, ca = 0, ch = 0;
            for (int i = 0; i < n; i++) {
                Part p = b.parts.get(i);
                pa[i] = forward(b, best, p.cx(), p.cz()) + (wingOf.containsKey(p) ? shift : 0);
                ph[i] = p.cy() - b.cy;
                mass += p.mass;
                ca += p.mass * pa[i];
                ch += p.mass * ph[i];
            }
            ca /= mass;
            ch /= mass;
            double in = 0;
            for (int i = 0; i < n; i++) in += b.parts.get(i).mass * (1 / 6.0 + sq(pa[i] - ca) + sq(ph[i] - ch));
            m = mass;
            inertia = in;
            if (Boolean.getBoolean("creategalore.planes.debug"))
                System.out.printf(Locale.ROOT, "[sim] mass %.1f pitch inertia %.0f com fore %.2f up %.2f (from body centre %.2f %.2f %.2f)%n",
                        m, inertia, ca, ch, b.cx, b.cy, b.cz);
            // Lift blocks: place, normal (fore, up), scalars, and 1 if it is part of the elevator.
            for (int i = 0; i < n; i++) {
                Wings.Wing wing = wingOf.get(b.parts.get(i));
                if (wing == null) continue;
                Direction normal = wing.push.getOpposite();
                double nf = normal == best ? 1 : normal == best.getOpposite() ? -1 : 0, nu = normal.getStepY();
                lifts.add(new double[] {pa[i] - ca, ph[i] - ch, nf, nu, wing.lift, wing.par, wing.free, flaps.contains(b.parts.get(i)) ? pa[i] > ca ? -1 : 1 : 0});
            }
            for (Thrust t : side) { // fore, up, force, airflow
                double a = forward(b, best, t.at.getX() + 0.5, t.at.getZ() + 0.5) - ca, h = t.at.getY() + 0.5 - b.cy - ch;
                if (t.dir == best.getOpposite() && !t.reversible && t.airflow < Double.MAX_VALUE) {
                    pushes.add(new double[] {a, h, -t.force, Double.MAX_VALUE});
                    continue;
                }
                if (t.dir != best && !(t.reversible && t.dir == best.getOpposite())) continue;
                pushes.add(new double[] {a, h, t.force, t.airflow});
            }
            // The gyroscope's strength, as Aeroworks works it out: its RPM share, capped by its authority (5000 each at
            // full speed) over the ship's mean inertia.
            double meanInertia = (inertia + b.iYaw() + b.iRoll()) / 3;
            scale = Math.min(gyro, gyro * 5000 / Math.max(meanInertia, 1e-6));
            vx = v0;
        }

        /** Its speed along its own nose (backward if negative). */
        double along() {
            return vx * Math.cos(th) + vy * Math.sin(th);
        }

        double speed() {
            return Math.hypot(vx, vy);
        }

        /** One step with the elevator tipped {@code elev} radians (trailing edge up if positive) at {@code power} of full thrust. */
        void step(double elev, double power) {
            double cos = Math.cos(th), sin = Math.sin(th), fx = -DAMP * m * vx, fy = -G * m - DAMP * m * vy, tq = -DAMP * inertia * om;
            double ce = Math.cos(elev), se = Math.sin(elev);
            // A canard's flaps, ahead of the centre of mass, tip the other way for the same pull.
            for (double[] k : lifts) {
                double rx = k[0] * cos - k[1] * sin, ry = k[0] * sin + k[1] * cos;
                double px = vx - om * ry, py = vy + om * rx;
                // A flap tipped about the line across the plane: trailing edge up turns an upward normal forward.
                double nf = k[7] != 0 ? k[2] * ce + k[3] * se * k[7] : k[2], nu = k[7] != 0 ? -k[2] * se * k[7] + k[3] * ce : k[3];
                double nx = nf * cos - nu * sin, ny = nf * sin + nu * cos;
                double pr = pressure(y + ry), nv = nx * px + ny * py, par = nv * k[5] * pr;
                double lx = px - nx * par * DT, ly = py - ny * par * DT, lift = Math.hypot(lx, ly) * k[4] * pr;
                double gx = -(nx * par + px * k[6] * pr + nx * lift), gy = -(ny * par + py * k[6] * pr + ny * lift);
                fx += gx;
                fy += gy;
                tq += rx * gy - ry * gx;
            }
            double along = along();
            for (double[] k : pushes) {
                double rx = k[0] * cos - k[1] * sin, ry = k[0] * sin + k[1] * cos;
                double f = power * (k[3] < Double.MAX_VALUE ? k[2] * pressure(y + ry) * Math.max(0, 1 - along / k[3]) : k[2]);
                double gx = f * cos, gy = f * sin;
                fx += gx;
                fy += gy;
                tq += rx * gy - ry * gx;
            }
            if (scale > 0) {
                // It pulls toward level, damps the swing and cancels (smoothed) the torque it feels from everything else.
                felt += 0.2 * (tq - felt);
                tq += -scale * (9 * inertia * Math.sin(th) + 5.4 * inertia * om) - scale * felt;
            }
            vx += fx / m * DT;
            vy += fy / m * DT;
            om += tq / inertia * DT;
            x += vx * DT;
            y += vy * DT;
            th += om * DT;
        }

        /** The elevator a pilot gives to bring the nose to {@code target} radians: firm, eased by how fast it already turns. */
        double toward(double target) {
            return Math.max(-SURFACE_LOCK, Math.min(SURFACE_LOCK, 2.0 * (target - th) - 0.8 * om));
        }
    }

    /**
     * A loop as a pilot flies one: from level flight at top speed, the stick held fully back until the nose comes all the
     * way round to level, then eased. The drop is from where the pull began to the lowest point. It goes round if the
     * nose turns the full circle within {@link #LOOP_TIME} while the plane keeps flying forward through the top.
     */
    record Loop(boolean round, boolean turned, double entry, double slowest, double drop, double time) {}

    private static Loop loop(Body b, Wings w, List<Thrust> side, Direction best, double v, Set<Part> elevator) {
        Sim s = new Sim(b, w, side, best, v, 0, 0, elevator);
        boolean debug = Boolean.getBoolean("creategalore.planes.debug");
        double y0 = s.y, minY = s.y, entry = s.speed(), slowest = Double.MAX_VALUE, t = 0;
        boolean round = false;
        for (int i = 0; i < 30 / Sim.DT && !round; i++) {
            s.step(SURFACE_LOCK, 1);
            t += Sim.DT;
            // Its nose against the horizon, counted on round: 90 straight up, 180 upside down over the top, 270 straight down.
            double deg = Math.toDegrees(s.th);
            if (deg > 60 && deg < 270) slowest = Math.min(slowest, s.along());
            // Held fully back until the nose is level again: measured, the book's biplane pulled from level flight at full
            // power went over the top at 9 blocks/s and bottomed out about 20 blocks below where the pull began.
            if (deg >= 355) round = true;
            minY = Math.min(minY, s.y);
            if (debug && i % 20 == 0) System.out.printf(Locale.ROOT, "[loop] t %.1f th %.1f v %.1f along %.1f y %.1f%n", t, deg,
                    s.speed(), s.along(), s.y);
        }
        // Eased back to level, it bottoms out below where the pull began.
        double level = s.th - Math.toRadians(360) * Math.round(Math.toDegrees(s.th) / 360);
        s.th = level;
        for (int i = 0; i < 10 / Sim.DT; i++) {
            s.step(s.toward(0.1), 1);
            minY = Math.min(minY, s.y);
            if (s.vy > 0 && Math.abs(s.th - 0.1) < 0.05) break;
        }
        boolean over = round && slowest > LOOP_SLOWEST;
        return new Loop(over && (t <= LOOP_BRISK || t <= LOOP_TIME && slowest >= LOOP_CARRY), over, entry, slowest == Double.MAX_VALUE ? 0 : slowest, y0 - minY, t);
    }

    /** Seats from which a plane is a carrier, which needn't loop. */
    private static final int CARRIER_SEATS = 4;
    /** Below this forward speed through the top of a loop it hangs on its propeller and falls back (measured: 3.6 went round). */
    private static final double LOOP_SLOWEST = 3;
    /**
     * The longest a loop from level flight may take, seconds. Measured in a test world, full power, stick held fully back:
     * nine planes this check has round in 8 to 10 s, over the top at 10 to 25 blocks/s, looped in 8 to 13 s on every try;
     * a biplane it had crawling round in 11 s, and the same plane from a 40° dive, stood on its tail at 73 to 77°, slowed
     * to 8 blocks/s, rolled off and fell out sideways each time. So a loop longer than the brisk ones counts only with some
     * speed left over the top.
     */
    private static final double LOOP_TIME = 10.5, LOOP_BRISK = 8.5, LOOP_CARRY = 9.5;

    /** Offset from the centre of mass in a horizontal direction. */
    private static double forward(Body b, Direction d, double x, double z) {
        return (x - b.cx) * d.getStepX() + (z - b.cz) * d.getStepZ();
    }

    /**
     * How it hangs when hovering: a balloon lifts at the centre of its air, Levitite at its own blocks and an upward
     * propeller where it sits, and the ship swings until that lift is straight above its centre of mass (Sable doesn't
     * level anything; a Gyroscope does). Lift below the centre of mass turns it over.
     */
    /**
     * At speed the air drags on every envelope block at its own height and the propellers push at theirs, so a thrust line
     * below the middle of the drag tips the nose up (above it, down) until the lift over the centre of mass swings it back:
     * sin(pitch) = drag x (drag height - thrust height) / (weight x lift height).
     */
    private static void cruisePitch(Body b, List<Thrust> side, Direction best, double v, double p0, double liftAbove,
            List<String> faults, List<String> notes) {
        double drag = DAMP * b.m * v, dragY = DAMP * b.m * v * b.cy;
        for (Part p : b.parts) {
            double d = airtight(p.state) ? ENVELOPE_DRAG * p0 * v : p.state.is(LEVITITE) ? 0.55 * v : 0;
            drag += d;
            dragY += d * p.cy();
        }
        double push = 0, pushY = 0;
        for (Thrust t : side) {
            if (!(t.dir == best || t.reversible && t.dir == best.getOpposite())) continue;
            double f = t.airflow < Double.MAX_VALUE ? t.force * Math.max(0, 1 - v / t.airflow) : t.force;
            push += f;
            pushY += f * (t.at.getY() + 0.5);
        }
        if (push <= 0 || drag <= 0) return;
        double dy = dragY / drag, ty = pushY / push, gap = dy - ty;
        double pitch = Math.toDegrees(Math.asin(Math.max(-1, Math.min(1, drag * gap / (G * b.m * liftAbove)))));
        FIGURES.get().put("cruisePitch", pitch);
        if (Math.abs(pitch) < 4) return;
        if (b.parts.stream().noneMatch(p -> airtight(p.state))) {
            // A rotor craft: nothing but its weight drags, so the push should go through its centre of mass.
            String rotor = String.format(Locale.ROOT, "at full speed it pitches about %.0f° nose %s: its pushing propellers sit "
                    + "%.1f blocks %s its centre of mass, which is where the air holds it back, and the rotor overhead swings "
                    + "it only so far back; drive the pusher level with the centre of mass (or move heavy parts toward it)",
                    Math.abs(pitch), gap > 0 ? "up" : "down", Math.abs(gap), gap > 0 ? "below" : "above");
            if (Math.abs(pitch) >= 10) faults.add(rotor);
            else notes.add(rotor);
            return;
        }
        // The middle of the drag is the envelope's, pulled a shade down by the weight's own drag.
        String text = String.format(Locale.ROOT, "at full speed it pitches about %.0f° nose %s: its propellers push %.1f blocks %s the "
                + "middle of its drag (about %.1f blocks above its lowest block: mostly the envelope's, pulled a little down by "
                + "the weight's), so the air holds the %s back while they drive the %s on; drive propellers level with that "
                + "middle instead, by shafts from the engines in the gondola (one fan behind the tail or ahead of the nose, or a "
                + "pair on short shaft arms at the widest point), %s", Math.abs(pitch), gap > 0 ? "up" : "down",
                Math.abs(gap), gap > 0 ? "below" : "above", dy - b.minY, gap > 0 ? "top" : "bottom", gap > 0 ? "bottom" : "top",
                gap > 0 ? "or hang the gondola lower under the envelope" : "or hang the gondola closer under the envelope, or "
                        + "make the envelope a row taller with the shaft where it was");
        if (Math.abs(pitch) >= (round(b) ? 15 : 10)) faults.add(text);
        else notes.add(text);
    }

    /** Whether its envelope is a round balloon's: no longer than it is tall. */
    private static boolean round(Body b) {
        int x0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, y0 = x0, y1 = x1, z0 = x0, z1 = x1;
        for (Part p : b.parts) {
            if (!airtight(p.state)) continue;
            x0 = Math.min(x0, p.pos.getX());
            x1 = Math.max(x1, p.pos.getX());
            y0 = Math.min(y0, p.pos.getY());
            y1 = Math.max(y1, p.pos.getY());
            z0 = Math.min(z0, p.pos.getZ());
            z1 = Math.max(z1, p.pos.getZ());
        }
        return y1 >= y0 && Math.max(x1 - x0, z1 - z0) <= y1 - y0;
    }

    /** Hangs it under its lift; returns how far the lift centres above the centre of mass (NaN when nothing lifts it). */
    private static double hang(Body b, Map<BlockPos, int[]> balloons, Map<BlockPos, double[]> centres, List<Thrust> all,
            StringBuilder out, List<String> faults, List<String> notes) {
        double sum = 0, a = 0, l = 0, v = 0;
        for (Map.Entry<BlockPos, int[]> e : balloons.entrySet()) {
            double[] c = centres.get(e.getKey());
            double f = 16.5 * Math.min(e.getValue()[0], e.getValue()[1]);
            if (c == null || f <= 0) continue;
            sum += f;
            a += f * b.along(c[0], c[2]);
            l += f * b.lateral(c[0], c[2]);
            v += f * (c[1] - b.cy);
        }
        List<Part> lev = b.parts.stream().filter(p -> p.state.is(LEVITITE) || p.id.equals("minecraft:end_stone")).toList();
        double levTotal = 0;
        for (Part p : lev) levTotal += p.state.is(LEVITITE) ? 110 : 22;
        double levScale = levTotal > G * b.m ? G * b.m / levTotal : 1;
        for (Part p : lev) {
            double f = (p.state.is(LEVITITE) ? 110 : 22) * levScale;
            sum += f;
            a += f * b.along(p.cx(), p.cz());
            l += f * b.lateral(p.cx(), p.cz());
            v += f * (p.cy() - b.cy);
        }
        // A Gyroscopic Propeller Bearing (and a Smart Propeller, on its one hinge) keeps its push pointing straight up
        // whatever the craft does, up to 12 degrees off its own axis, so a rotor above the weight swings the craft back
        // under it like a pendulum (measured: kicked to 14 degrees it rocked back level). Any other upward propeller or
        // thruster pushes the way the craft points, so its push turns with it and rights nothing: kicked, such a rotor
        // craft rolled over and fell.
        double fixedUp = 0, levelUp = 0;
        String fixedWhat = null;
        for (Thrust t : all) {
            if (t.dir != Direction.UP) continue;
            if (t.what.startsWith("Gyroscopic") || t.what.equals("Smart Propeller")) levelUp += t.force;
            else {
                fixedUp += t.force;
                if (fixedWhat == null) fixedWhat = t.what;
                continue;
            }
            sum += t.force;
            a += t.force * b.along(t.at.getX() + 0.5, t.at.getZ() + 0.5);
            l += t.force * b.lateral(t.at.getX() + 0.5, t.at.getZ() + 0.5);
            v += t.force * (t.at.getY() + 0.5 - b.cy);
        }
        if (fixedUp > 0 && b.count("aeroworks:gyroscope") == 0 && fixedUp >= 0.25 * (sum + fixedUp)) {
            faults.add(String.format(Locale.ROOT, "it tips over: %.0f of its lift is upward push from its %s, which pushes the way "
                    + "the craft points, so when it leans the push leans with it and nothing swings it back; hovering, the first "
                    + "gust or turn rolls it over. Lift a rotor craft with a Gyroscopic Propeller Bearing above its weight (it keeps "
                    + "its push pointing straight up, up to 12 degrees off its own axis, so the craft hangs under it like a "
                    + "pendulum), or hold it level with an Aeroworks Gyroscope at 256 RPM", fixedUp, fixedWhat));
            return Double.NaN;
        }
        if (sum <= 0) return Double.NaN;
        a /= sum;
        l /= sum;
        v /= sum;
        if (b.count("aeroworks:gyroscope") > 0 || flightComputer(b)) {
            out.append(String.format(Locale.ROOT, "- Its lift centres %.1f blocks above its centre of mass; its %s holds it "
                    + "level.\n", v, b.count("aeroworks:gyroscope") > 0 ? "Gyroscope" : "flight computer"));
            return Double.NaN;
        }
        if (v <= 0.25) {
            faults.add(String.format(Locale.ROOT, "it is top-heavy: its lift centres %.1f blocks %s its centre of mass, so it "
                    + "turns over in the air; put the heavy blocks (engines, cargo) low, under the balloon, or add a Gyroscope",
                    Math.abs(v), v < 0 ? "below" : "level with"));
            return Double.NaN;
        }
        // The bow is where the helm is; only a ship without one is named by the way its propellers push, which flips
        // when they are wrenched round.
        Direction bow = helmEnd(b);
        double strongest = 0;
        for (Thrust t : all)
            if (bow == null && t.dir.getAxis() == b.keel && t.force > strongest) {
                strongest = t.force;
                bow = t.dir;
            }
        Direction plus = b.keel == Direction.Axis.X ? Direction.EAST : Direction.SOUTH;
        Direction side = b.keel == Direction.Axis.X ? Direction.SOUTH : Direction.EAST;
        String ahead = bow == null ? plus.getName() + " end" : "bow", behind = bow == null ? plus.getOpposite().getName() + " end" : "stern";
        double up = bow == null || bow == plus ? 1 : -1;
        String plusSide = bow == null ? side.getName() + " side" : bow.getClockWise() == side ? "starboard" : "port";
        String minusSide = bow == null ? side.getOpposite().getName() + " side" : plusSide.equals("starboard") ? "port" : "starboard";
        // With the model's own axis, so a fix in blocks ("slide it toward the stern") says which way that is.
        ahead += axis(bow == null ? plus : bow);
        behind += axis(bow == null ? plus.getOpposite() : bow.getOpposite());
        plusSide += axis(side);
        minusSide += axis(side.getOpposite());
        // Swinging till the lift is over the centre of mass raises the end the lift sits toward.
        double pd = Math.toDegrees(Math.atan2(a, v)) * up, ld = Math.toDegrees(Math.atan2(l, v));
        FIGURES.get().put("hangPitch", pd);
        FIGURES.get().put("hangList", ld);
        if (levelUp > 0 && Math.max(Math.abs(pd), Math.abs(ld)) > 10)
            faults.add(String.format(Locale.ROOT, "it hangs %.0f degrees over under its rotor, and a Gyroscopic Propeller Bearing "
                    + "keeps its push upright only up to 12 degrees off its own axis: set the rotor straight over the centre of "
                    + "mass (or move the heavy parts under it)", Math.max(Math.abs(pd), Math.abs(ld))));
        String trimText = Math.abs(pd) < 0.25 ? "level fore and aft" : String.format(Locale.ROOT, "%s %.1f° down", pd > 0 ? behind : ahead, Math.abs(pd));
        String listText = Math.abs(ld) < 0.25 ? "level side to side" : String.format(Locale.ROOT, "%.1f° down to %s", Math.abs(ld), ld > 0 ? minusSide : plusSide);
        out.append(String.format(Locale.ROOT, "- Hovering it hangs %s and %s (its lift centres %.1f blocks above its centre of "
                + "mass", trimText, listText, v));
        List<String> fix = new ArrayList<>();
        if (Math.abs(pd) >= 0.25) fix.add(String.format(Locale.ROOT, "%.0f mass x blocks toward the %s", Math.abs(a) * b.m, pd > 0 ? ahead : behind));
        if (Math.abs(ld) >= 0.25) fix.add(String.format(Locale.ROOT, "%.0f mass x blocks toward %s", Math.abs(l) * b.m, ld > 0 ? plusSide : minusSide));
        if (!fix.isEmpty()) out.append("; its lift sits ").append(String.join(", ", fix))
                .append(" of its weight: move the balloon or the gondola's rooms and machines to level it");
        out.append(").\n");
        // Sliding the balloon (or everything under it) by d moves lift and weight apart by d x the rest's share of the mass.
        double envelope = 0, skin = 0;
        for (Part p : b.parts)
            if (airtight(p.state)) {
                envelope += p.mass;
                skin += p.mass * b.along(p.cx(), p.cz());
            }
        double rest = Math.max(b.m - envelope, 0.25 * b.m);
        double slide = Math.abs(a) * b.m / rest;
        if (Math.abs(pd) >= TRIM_NOTE) {
            // In whole blocks, with what a block of slide does, and the rest of the way by moving heavy parts, so the
            // next try lands level instead of overshooting: a compact airship's lift sits only a few blocks above its
            // weight, so one block of gondola can be several degrees. Past TRIM_BAD it is a fault, else a note.
            double perBlock = Math.toDegrees(Math.atan2(rest / b.m, v)), tolerance = Math.tan(Math.toRadians(TRIM_NOTE)) * v * b.m;
            long whole = Math.round(slide);
            double left = (slide - whole) * rest;
            String toward = pd > 0 ? ahead : behind;
            StringBuilder how = new StringBuilder(String.format(Locale.ROOT, "it hangs %.1f° %s down%s: its weight must move about %.0f "
                    + "mass x blocks toward the %s (within about %.0f it hangs level, under %.1f°). Each block the gondola slides "
                    + "(with everything under the balloon) changes it about %.1f°, since its lift sits only %.1f blocks above its "
                    + "weight", Math.abs(pd), pd > 0 ? behind : ahead, Math.abs(pd) >= TRIM_BAD ? "" : ", which shows",
                    Math.abs(a) * b.m, toward, tolerance, TRIM_NOTE, perBlock, v));
            if (whole >= 1) how.append(String.format(Locale.ROOT, ", so slide it %d block%s toward the %s (or the balloon that far "
                    + "the other way)", whole, whole == 1 ? "" : "s", toward));
            if (Math.abs(left) > tolerance) how.append(String.format(Locale.ROOT, "%s move about %.0f mass x blocks %sof heavy parts "
                    + "toward the %s (an engine, gearbox, bearing or bed half is 1 mass, a shaft or cogwheel 0.5; a whole block of "
                    + "slide would overshoot)", whole >= 1 ? "; then" : ": instead", Math.abs(left), whole >= 1 ? "more " : "",
                    left > 0 ? toward : pd > 0 ? behind : ahead));
            // A streamlined envelope's thin tail is mostly skin and little air, so the envelope alone hangs tail down.
            double own = skin - envelope * a; // the envelope's own weight about the centre of its air
            if (Math.abs(own) >= 0.3 * Math.abs(a) * b.m && Math.signum(own) == -Math.signum(a))
                how.append(String.format(Locale.ROOT, ". The envelope alone pulls %.0f mass x blocks that way: its tapering %s end "
                        + "is mostly skin and little air, so its own weight sits off the middle of its air (a fan or heavy rooms "
                        + "toward the other end balance it)", Math.abs(own), pd > 0 ? behind : ahead));
            (Math.abs(pd) >= TRIM_BAD ? faults : notes).add(how.toString());
        }
        double sideways = Math.abs(l) * b.m / Math.max(b.m - envelope, 0.25 * b.m);
        if (Math.abs(ld) >= TRIM_BAD) faults.add(String.format(Locale.ROOT, "it hangs %.1f° down to %s: slide the balloon about %.0f "
                + "block%s toward %s, or balance the weight under it across it (the same side to side)", Math.abs(ld),
                ld > 0 ? minusSide : plusSide, Math.max(1, sideways), Math.round(Math.max(1, sideways)) == 1 ? "" : "s",
                ld > 0 ? minusSide : plusSide));
        else if (Math.abs(ld) >= TRIM_NOTE) notes.add(String.format(Locale.ROOT, "it hangs %.1f° down to %s, which shows",
                Math.abs(ld), ld > 0 ? minusSide : plusSide));
        return v;
    }

    /**
     * Levitite brakes slow movement hard (16.5 per block sideways, fading as exp(-1.5 v²/9)), so a slow turn meets far
     * more resistance than a fast one. The turn rate is where torque first meets that resistance; returned as the
     * damping that gives it.
     */
    private static double levititeBrake(Body b, double q, double damp) {
        double top = q / damp;
        for (int i = 1; i <= 2000; i++) {
            double w = top * i / 2000, r = damp * w;
            for (Part p : b.parts) {
                if (!p.state.is(LEVITITE)) continue;
                double r2 = sq(p.cx() - b.cx) + sq(p.cz() - b.cz);
                r += 16.5 * r2 * w * Math.exp(-1.5 * r2 * w * w / 9);
            }
            if (r >= q) return q / w;
        }
        return damp;
    }

    /**
     * The speed a steady push settles at: the first speed where linear drag, Levitite's low-speed brake
     * (brake·v·exp(-1.5 v²/9)) and propellers losing grip as they near their airflow (overAir·v) use it all up.
     */
    /**
     * What a slow balloon needs, in the two things that decide its speed: push (propellers lose it toward their airflow)
     * and drag, which is mostly its envelope (every envelope block drags, so an envelope bigger than its load needs costs
     * speed). Push is given for the two ways an early airship gets it: Wooden Propellers at 256 RPM (256 force, 1024 stress
     * each, two per Portable Engine) and a Propeller Bearing with 13 sails at 128 RPM (0.2 x 13^1.5 x 128 = 1200 force,
     * 3328 stress, two Portable Engines on one shaft).
     */
    private static void airshipAdvice(Body b, double v, double drag, double filled, double balloonY, double p0,
            List<String> faults, List<String> notes) {
        double u = AIRSHIP_GOOD, want = drag * u;
        int wooden = (int) Math.ceil(want / (256 * p0 * (1 - u / 25.6)));
        int bearings = (int) Math.ceil(want / (1200 * p0 * (1 - u / 23.1)));
        if (round(b)) {
            notes.add(String.format(Locale.ROOT, "it is a round balloon, made for looking around: %.1f blocks/s at full throttle, so "
                    + "tell the player it drifts more than it travels, and that a long pointed envelope is what makes an airship fast", v));
            return;
        }
        StringBuilder text = new StringBuilder(String.format(Locale.ROOT, "at %.1f blocks/s it is too slow to travel on (an "
                + "airship wants about %.0f): at %.0f blocks/s its drag would be about %.0f, so it needs that much push at that speed, "
                + "and a propeller pushes less the nearer the ship gets to its airflow. Spin "
                + "propellers fast, since each pushes only up to its airflow: %d Wooden Propeller%s at 256 RPM (from a Portable "
                + "Engine's 32 RPM: " + Drives.change(32, 256) + "; one engine turns two), or %d Propeller Bearing%s with 13 "
                + "sails at 128 RPM (" + Drives.change(32, 128) + "; two Portable Engines on the same shaft turn one, as "
                + "engines at the same speed add up their stress). A bearing's big fan pushes more for the same engines", v, u, u, want, wooden, wooden == 1 ? "" : "s",
                bearings, bearings == 1 ? "" : "s"));
        double need = G * b.m / (16.5 * pressure(200 + balloonY));
        if (filled > need * 1.3)
            text.append(String.format(Locale.ROOT, ". Its envelope also holds %.0f m3 where about %.0f would carry it to y 200, "
                    + "and every envelope block drags (each as much as %.0f mass of ship): a smaller envelope sized to its load "
                    + "is faster", filled, need, ENVELOPE_DRAG * p0 / DAMP));
        if (v < AIR_SLOW) faults.add(text.toString());
        else notes.add(text.toString());
    }

    /**
     * Scales an upright fin's broadside drag into a rotor craft's yaw brake, fitted in the world: the laid-out two-seat
     * helicopter (9 fin sails) held 23°/s at full wheel where this sum without the factor gave 80.
     */
    private static final double ROTOR_FIN = 4.4;

    private static double terminal(double force, double linear, double brake, double overAir) {
        if (force <= 0) return 0;
        for (double v = 0.005; v < 80; v += 0.005) {
            double drag = linear * v + brake * v * Math.exp(-1.5 * v * v / 9);
            if (drag >= force - overAir * v) return v;
        }
        return 80;
    }

    /**
     * What keeps a propeller plane on the ground, in the two things that decide it: propellers push only up to their
     * airflow (0.1 x RPM for a Wooden or Andesite Propeller, 0.05 x √sails x RPM for a Propeller Bearing), so they must
     * turn fast enough to pass the take-off speed; and the take-off speed falls with more wing and less weight, where
     * a Wing block weighs four times a Create sail that lifts the same.
     */
    private static void propPlaneAdvice(Body b, Wings w, List<Thrust> side, Direction best, Map<BlockPos, Float> rpm,
            double needSpeed, List<String> faults) {
        double fastest = 0, slowest = Double.MAX_VALUE;
        boolean thrusters = false;
        for (Thrust t : side) {
            if (best != null && t.dir.getAxis() != best.getAxis()) continue;
            if (t.airflow == Double.MAX_VALUE) thrusters = true;
            else {
                fastest = Math.max(fastest, t.airflow);
                slowest = Math.min(slowest, Math.abs(rpm.getOrDefault(t.at, 0f)));
            }
        }
        if (fastest > 0 && !thrusters && needSpeed > 0.75 * fastest) {
            String spin = slowest < 256 ? String.format(Locale.ROOT, "spin them at 256 RPM, the most a shaft turns (they turn %.0f "
                    + "now; from a Portable Engine's 32: " + Drives.change(32, 256) + "; at 256 a Wooden Propeller pushes "
                    + "air at 25.6 blocks/s and draws 1024 stress units, so one Portable Engine turns two), and ", slowest) : "";
            faults.add(String.format(Locale.ROOT, "its propellers push air at only %.1f blocks/s and their push falls to nothing as "
                    + "it nears that, short of the %.1f blocks/s it needs to take off: %slower the take-off speed with more wing "
                    + "for its weight (a propeller plane wants about three sails facing up per mass of everything else, and a "
                    + "take-off speed well under three quarters of its propellers' airflow)", fastest, needSpeed, spin));
        }
        double heavy = 0;
        int count = 0;
        for (Wings.Wing wing : w.list) {
            if (wing.part().state.is(SAILS) || wing.part().mass <= 0.25) continue;
            heavy += wing.part().mass - 0.25;
            count++;
        }
        if (count > 0) faults.add(String.format(Locale.ROOT, "its %d heavy wing blocks weigh %.0f more than Create sails would "
                + "(a sail weighs 0.25 and lifts the same, so sail wings, like a fabric-covered biplane's, take off far slower)",
                count, heavy));
    }

    /**
     * A Wooden or Andesite Propeller pushes along its facing or against it by which way its shaft turns (times -1 when
     * a wrench has reversed it), so two that face alike but turn opposite ways, as through a gearbox's straight-on and
     * sideways faces, push against each other. Which way a whole drive turns is the builder's to set, so among the
     * propellers facing one way, the larger push counts as pushing the way they face and the others as pushing back.
     */
    private static List<Thrust> againstEachOther(Body b, List<Thrust> all, Map<BlockPos, Float> rpm, List<String> faults) {
        Map<Direction, double[]> by = new java.util.EnumMap<>(Direction.class);
        Map<Thrust, Integer> spin = new java.util.IdentityHashMap<>();
        for (Thrust t : all) {
            BlockState s = b.blocks.get(t.at);
            String id = s == null ? "" : id(s);
            if (!id.equals("aeronautics:wooden_propeller") && !id.equals("aeronautics:andesite_propeller")) continue;
            float r = rpm.getOrDefault(t.at, 0f);
            if (r == 0) continue;
            boolean reversed = s.getProperties().stream().anyMatch(q -> q.getName().equals("reversed")
                    && q instanceof net.minecraft.world.level.block.state.properties.BooleanProperty bp && s.getValue(bp));
            int sign = (int) Math.signum(r * t.dir.getAxisDirection().getStep() * (reversed ? -1 : 1));
            spin.put(t, sign);
            by.computeIfAbsent(t.dir, k -> new double[2])[sign > 0 ? 0 : 1] += t.force;
        }
        List<Thrust> out = new ArrayList<>();
        Map<Direction, List<String>> wrong = new java.util.EnumMap<>(Direction.class);
        for (Thrust t : all) {
            Integer sign = spin.get(t);
            if (sign == null) {
                out.add(t);
                continue;
            }
            double[] f = by.get(t.dir);
            int forward = f[0] >= f[1] ? 1 : -1;
            // Its spin sets which way it pushes, so a sideways one no longer counts as pushing either way (one facing up
            // or down still lifts whichever way the whole drive turns).
            if (sign == forward) out.add(t.dir.getAxis().isVertical() ? t : new Thrust(t.at, t.dir, t.force, t.airflow, t.what, false));
            else {
                out.add(new Thrust(t.at, t.dir.getOpposite(), t.force, t.airflow, t.what, false));
                wrong.computeIfAbsent(t.dir, k -> new ArrayList<>()).add(xyz(t.at));
            }
        }
        wrong.forEach((d, at) -> faults.add(String.format(Locale.ROOT, "the propeller%s at %s turn%s the other way from the "
                + "other%s facing %s, so %s push%s backward against them: reverse %s with a wrench (or turn %s shaft the "
                + "other way)", at.size() == 1 ? "" : "s", String.join(", ", at), at.size() == 1 ? "s" : "",
                at.size() == 1 ? "s" : "s", d.getName(), at.size() == 1 ? "it" : "they", at.size() == 1 ? "es" : "",
                at.size() == 1 ? "it" : "each", at.size() == 1 ? "its" : "their")));
        return out;
    }

    /** The push of the propellers and thrusters facing that way (not reversed to it). */
    private static double facingPush(List<Thrust> side, Direction d) {
        double sum = 0;
        for (Thrust t : side) if (t.dir == d) sum += t.force;
        return sum;
    }

    private static String describe(List<Thrust> list) {
        java.util.Map<String, double[]> by = new java.util.LinkedHashMap<>();
        for (Thrust t : list) {
            double[] a = by.computeIfAbsent(t.what, k -> new double[3]);
            a[0]++;
            a[1] += t.force;
            a[2] = t.airflow;
        }
        List<String> s = new ArrayList<>();
        by.forEach((k, a) -> s.add(String.format(Locale.ROOT, "%d %s, %.0f force%s", (int) a[0], k, a[1],
                a[2] < Double.MAX_VALUE ? String.format(Locale.ROOT, ", pushing up to %.0f blocks/s", a[2]) : "")));
        return String.join("; ", s);
    }

    /** One propeller's or thruster's push, or null. */
    private static Thrust airThrust(Body b, Part p, Map<BlockPos, Float> rpm, List<String> faults) {
        Direction f = facing(p.state);
        if (isSmartThruster(p.id)) {
            // It points its nozzle the way it faces and pushes the other way (a south-facing one flew a jet north).
            if (f == null) return null;
            boolean small = p.id.endsWith("_small");
            return new Thrust(p.pos, f.getOpposite(), small ? SMART_SMALL_THRUST : SMART_THRUST, Double.MAX_VALUE,
                    small ? "Small Smart Vector Thruster" : "Smart Vector Thruster", false);
        }
        if (isThruster(p.id)) {
            if (f == null) return null;
            double base = switch (p.id) {
                case "createpropulsion:solid_fuel_thruster" -> 200;
                case "createpropulsion:thruster" -> 533;
                case "createpropulsion:vector_thruster", "createpropulsion:liquid_vector_thruster" -> 733;
                case "createpropulsion:ion_thruster" -> 800;
                default -> 0;
            };
            if (base == 0) return null;
            // It needs 10 clear blocks behind its nozzle (opposite the way it pushes) for full thrust.
            int clear = 0;
            for (BlockPos q = p.pos.relative(f.getOpposite()); clear < 10 && !b.solid(q); q = q.relative(f.getOpposite())) clear++;
            if (clear < 10) faults.add(String.format(Locale.ROOT, "the %s at %s has only %d clear blocks behind its nozzle, so it "
                    + "gives %d%% thrust; it needs 10", p.state.getBlock().getName().getString(), xyz(p.pos), clear, clear * 10));
            String name = p.id.contains("vector") ? "Vector Thruster" : p.state.getBlock().getName().getString();
            return new Thrust(p.pos, f, base * clear / 10.0, Double.MAX_VALUE, name, false);
        }
        if (!isPropeller(p.id)) return null;
        float r = Math.abs(rpm.getOrDefault(p.pos, 0f));
        if (r == 0) {
            faults.add("the " + p.state.getBlock().getName().getString() + " at " + xyz(p.pos) + " isn't turning: no engine on "
                    + "board drives it, so it pushes nothing");
            return null;
        }
        if (p.id.equals("aeronautics:smart_propeller")) return new Thrust(p.pos, Direction.UP, r, 0.1 * r, "Smart Propeller", false);
        if (f == null) return null;
        if (p.id.endsWith("propeller_bearing")) {
            int s = sails(b, p.pos, f);
            if (s < 2) {
                faults.add("the Propeller Bearing at " + xyz(p.pos) + " has " + s + " sail block" + (s == 1 ? "" : "s") + " on its "
                        + "face; it needs at least 2 (Create sails or Windcatchers) to push");
                return null;
            }
            return new Thrust(p.pos, f, 0.2 * Math.pow(s, 1.5) * r, 0.05 * Math.sqrt(s) * r, (p.id.equals("aeronautics:gyroscopic_propeller_bearing")
                    ? "Gyroscopic Propeller Bearing (" : "Propeller Bearing (") + s + " sails)", true);
        }
        if (p.id.equals("create_submarine:submarine_propeller")) return null;
        return new Thrust(p.pos, f, r, 0.1 * r, p.state.getBlock().getName().getString(), true);
    }

    private static double propellerStress(Body b, Part p, Map<BlockPos, Float> rpm) {
        float r = Math.abs(rpm.getOrDefault(p.pos, 0f));
        Direction f = facing(p.state);
        if (p.id.endsWith("propeller_bearing") && f != null) return 2 * Math.max(sails(b, p.pos, f), 2) * r;
        return 4 * r;
    }

    /** Sail blocks on a propeller bearing's face, in the plane in front of it. */
    private static int sails(Body b, BlockPos bearing, Direction f) {
        return sails(b, bearing, f, new HashSet<>());
    }

    private static int sails(Body b, BlockPos bearing, Direction f, Set<BlockPos> found) {
        Set<BlockPos> cells = propeller(b.blocks, bearing, f);
        int count = 0;
        for (BlockPos p : cells)
            if (sail(b.blocks, p)) {
                count++;
                found.add(p);
            }
        return count;
    }

    /**
     * What turns on a propeller bearing, glued as one: its hub (the block on its face, and up to two more straight ahead
     * of it, for a hub several deep) and the sails in the plane of each hub block, joined to it through each other. Empty
     * when its face is bare.
     */
    static Set<BlockPos> propeller(Map<BlockPos, BlockState> blocks, BlockPos bearing, Direction f) {
        Set<BlockPos> seen = new java.util.LinkedHashSet<>();
        ArrayDeque<BlockPos> todo = new ArrayDeque<>();
        for (int k = 1; k <= 3 && blocks.containsKey(bearing.relative(f, k)); k++) {
            seen.add(bearing.relative(f, k));
            todo.add(bearing.relative(f, k));
        }
        while (!todo.isEmpty() && seen.size() < 128) {
            BlockPos p = todo.poll();
            for (Direction d : Direction.values()) {
                if (d.getAxis() == f.getAxis()) continue;
                BlockPos n = p.relative(d);
                BlockState ns = blocks.get(n);
                if (ns != null && sail(blocks, n) && seen.add(n)) todo.add(n);
            }
        }
        return seen;
    }

    /**
     * Whether a block of a propeller counts as a sail: a copycat does when what it wears would (a white wool nose cap on a
     * propeller's hub made 13 sails of 12, and the engines stalled).
     */
    private static boolean sail(Map<BlockPos, BlockState> blocks, BlockPos p) {
        BlockState s = blocks.get(p);
        return s.is(SAILS) || BlockData.look(p, s).is(SAILS);
    }

    /**
     * A rotor's disc must be clear: whatever stands in the plane its blades sweep, or touches them from above or below,
     * is struck as they spin. Measured: a fin touching a blade tip was enough for Sable to cut the tail off the ship when
     * the rotor spun up (it took the blades as what held the tail on).
     */
    private static void rotorDisc(Body b, List<String> faults) {
        for (Part p : b.parts) {
            Direction f = facing(p.state);
            if (!p.id.endsWith("propeller_bearing") || f == null || !f.getAxis().isVertical()) continue;
            Set<BlockPos> blades = new HashSet<>();
            if (sails(b, p.pos, f, blades) < 2) continue;
            BlockPos hub = p.pos.relative(f);
            double reach = 0;
            for (BlockPos q : blades) reach = Math.max(reach, Math.hypot(q.getX() - hub.getX(), q.getZ() - hub.getZ()));
            List<String> hit = new ArrayList<>();
            for (BlockPos q : b.blocks.keySet()) {
                if (blades.contains(q) || q.equals(hub) || q.equals(p.pos) || Math.abs(q.getY() - hub.getY()) > 1) continue;
                if (q.getX() == hub.getX() && q.getZ() == hub.getZ()) continue;
                boolean inPlane = q.getY() == hub.getY() && Math.hypot(q.getX() - hub.getX(), q.getZ() - hub.getZ()) <= reach + 0.5;
                boolean touching = blades.contains(q.above()) || blades.contains(q.below());
                if (inPlane || touching) hit.add(xyz(q));
            }
            if (!hit.isEmpty())
                faults.add(String.format(Locale.ROOT, "%s stand%s in the sweep of the rotor on %s or touch%s its blades: they strike "
                        + "it as they spin, and the ship can come apart there when they start. Keep the disc the blades sweep, and the "
                        + "blocks just above and below them, clear", hit.size() > 3 ? hit.size() + " blocks (" + String.join(", ",
                        hit.subList(0, 3)) + "...)" : String.join(", ", hit), hit.size() == 1 ? "s" : "", xyz(p.pos),
                        hit.size() == 1 ? "es" : ""));
        }
    }

    /** A propeller or fin a Swivel Bearing swings round, its turning force at full lock and what turns the bearing. */
    private record Swivel(double torque, String how, BlockPos bearing, boolean wheel) {
    }

    /**
     * A control surface: a straight strip of flat lift blocks (Symmetric Sails, best) glued out from the face of a Swivel
     * Bearing whose axis lies across the plane, which tips the strip's trailing edge up or down as the bearing's cog turns.
     * Out along the wing it is an aileron (one up and one down rolls the plane), far aft an elevator (both up raise the nose).
     * {@code par}: the strip's parallel drag scalars summed; {@code fore} and {@code across}: where its middle is from the
     * centre of mass; {@code driven}: something on board turns the bearing's cog (a Tilt Adapter, a wheel or a servo).
     */
    private record Surface(BlockPos bearing, List<Part> cells, double par, double fore, double across, boolean driven) {
        boolean aileron() {
            return Math.abs(across) > Math.abs(fore);
        }
    }

    /** How far a Tilt Adapter swings a surface at full signal (15): 45°, the most it turns either way. */
    private static final double SURFACE_LOCK = Math.toRadians(45);

    private static List<Surface> surfaces(Body b, Wings w, Direction best) {
        List<Surface> out = new ArrayList<>();
        if (best == null) return out;
        Map<BlockPos, Wings.Wing> at = new java.util.HashMap<>();
        for (Wings.Wing wing : w.all) at.put(wing.part().pos, wing);
        Direction right = best.getClockWise();
        boolean turner = b.count("createpropulsion:tilt_adapter") > 0 || b.count("simulated:steering_wheel") > 0
                || b.count("aeroworks:mechanical_servo") > 0 || b.count("aeroworks:stepper_servo") > 0;
        for (Part p : b.parts) {
            if (!p.id.equals("simulated:swivel_bearing")) continue;
            Direction f = facing(p.state);
            if (f == null || f.getAxis() != right.getAxis()) continue;
            List<Part> cells = new ArrayList<>();
            double par = 0, fore = 0, across = 0;
            for (BlockPos q = p.pos.relative(f); at.containsKey(q) && at.get(q).push().getAxis() == Direction.Axis.Y; q = q.relative(f)) {
                // The strip, and the same blocks in line behind it: a surface hinged at its front edge trails back from
                // the bearing's line (what lies ahead of the hinge is the fixed wing or stabiliser).
                for (BlockPos r = q; at.containsKey(r) && at.get(r).push().getAxis() == Direction.Axis.Y
                        && (r.equals(q) || b.blocks.get(r).getBlock() == b.blocks.get(q).getBlock()); r = r.relative(best.getOpposite())) {
                    Wings.Wing wing = at.get(r);
                    cells.add(wing.part());
                    par += wing.par();
                    fore += wing.par() * forward(b, best, wing.part().cx(), wing.part().cz());
                    across += wing.par() * forward(b, right, wing.part().cx(), wing.part().cz());
                }
            }
            // Simulated's Symmetric Sails stick to the Symmetric Sails beside them in their own plane, glue or no glue, so
            // the bearing swings every one joined to its strip that way. Measured: an elevator strip laid against a
            // Symmetric Sail stabiliser took the whole stabiliser with it, an all-moving tail three times as strong.
            java.util.ArrayDeque<Part> open = new java.util.ArrayDeque<>(cells);
            Set<BlockPos> seen = new HashSet<>();
            for (Part c : cells) seen.add(c.pos);
            while (!open.isEmpty()) {
                Part c = open.poll();
                if (!c.id.endsWith("_symmetric_sail")) continue;
                Direction.Axis axis = c.state.getValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS);
                for (Direction d : Direction.values()) {
                    if (d.getAxis() == axis) continue;
                    BlockPos q = c.pos.relative(d);
                    if (q.equals(p.pos) || !seen.add(q) || !at.containsKey(q)) continue;
                    Wings.Wing wing = at.get(q);
                    if (!wing.part().id.endsWith("_symmetric_sail")) continue;
                    cells.add(wing.part());
                    open.add(wing.part());
                    par += wing.par();
                    fore += wing.par() * forward(b, best, wing.part().cx(), wing.part().cz());
                    across += wing.par() * forward(b, right, wing.part().cx(), wing.part().cz());
                }
            }
            if (cells.isEmpty() || par <= 0) continue;
            boolean cog = false;
            for (Direction d : Direction.values()) {
                if (d == f) continue;
                BlockState n = b.blocks.get(p.pos.relative(d));
                if (n != null && (id(n).endsWith("cogwheel"))) cog = true;
            }
            out.add(new Surface(p.pos, cells, par, fore / par, across / par, turner && cog));
        }
        return out;
    }

    /** Whether it has driven ailerons out along both wings. */
    private static boolean ailerons(List<Surface> surfaces) {
        boolean left = false, right = false;
        for (Surface s : surfaces) {
            if (!s.aileron() || !s.driven()) continue;
            if (s.across() < 0) left = true;
            else right = true;
        }
        return left && right;
    }

    /** The parts of its driven elevator: surfaces that aren't ailerons, well aft of the centre of mass or, on a canard, ahead of it. */
    private static Set<Part> elevator(List<Surface> surfaces) {
        Set<Part> out = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        for (Surface s : surfaces) if (!s.aileron() && s.driven() && Math.abs(s.fore()) > 2) out.addAll(s.cells());
        return out;
    }

    /**
     * How fast full aileron rolls it, degrees a second: each aileron's flat strip, tipped 45°, meets the air at that angle
     * and pushes up or down with its parallel drag (1.75 x pressure x speed x sin 45° for a Symmetric Sail; its upward
     * share cos 45°) at its distance out; against that, every flat lift block resists the roll in proportion to its own
     * distance out squared (its parallel drag as it moves up or down) and Sable damps 0.09 x the roll inertia.
     */
    private static double rollRate(Body b, Wings w, List<Surface> surfaces, Direction best, double v, double p0) {
        Direction right = best.getClockWise();
        double torque = 0, damp = DAMP * b.iRoll();
        for (Surface s : surfaces)
            if (s.aileron() && s.driven()) torque += s.par() * p0 * v * Math.sin(SURFACE_LOCK) * Math.cos(SURFACE_LOCK) * Math.abs(s.across());
        for (Wings.Wing wing : w.all) {
            if (wing.push().getAxis() != Direction.Axis.Y) continue;
            double r = forward(b, right, wing.part().cx(), wing.part().cz());
            damp += (wing.par() + wing.free()) * p0 * r * r;
        }
        return Math.toDegrees(torque / damp);
    }

    /**
     * How far the pilot can swing the Swivel Bearing at {@code bearing} either way, radians: what a Steering Wheel joined to
     * its rim is limited to (its panel's setting where that is known), or 45° for a wheel, servo or Tilt Adapter without one;
     * 0 when nothing at the helm turns its rim.
     */
    private static double lock(Body b, BlockPos bearing) {
        double most = 0;
        for (BlockPos q : b.level == null ? b.blocks.keySet() : BuildCheck.swinging(b.blocks, b.level, bearing)) {
            String id = id(b.blocks.get(q));
            double angle = 0;
            if (id.equals("simulated:steering_wheel")) {
                int limit = BlockData.at(q).getInt("ScrollValue");
                angle = limit > 0 ? Math.toRadians(limit) : SWIVEL_LOCK;
            } else if (id.equals("aeroworks:mechanical_servo") || id.equals("aeroworks:stepper_servo")
                    || id.equals("createpropulsion:tilt_adapter")) angle = SWIVEL_LOCK;
            // Gearing on the way makes the bearing swing less or more than what turns it.
            if (angle > 0 && b.level != null) angle *= Math.abs(BuildCheck.gearing(b.blocks, b.level, q, bearing));
            most = Math.max(most, Math.min(SWIVEL_LOCK, angle));
        }
        return most;
    }

    /** How far off its own axis a Gyroscopic Propeller Bearing still keeps its push straight up, radians. */
    private static final double GYRO_HOLD = Math.toRadians(12);
    /** What a tilted rotor really drives a craft at, as a share of what its lean alone would (five flown: 17.8 to 19.1 blocks/s). */
    private static final double HEAD_SHARE = 0.8;

    /**
     * Rotors on a tilting head: an upward propeller on a Swivel Bearing lying on its side, which a control at the helm
     * leans forward or back, so a share of the lift pushes the craft along. While the craft holds its height that share is
     * its weight x tan(lean).
     */
    private static List<Thrust> heads(Body b, List<Thrust> all) {
        List<Thrust> out = new ArrayList<>();
        for (Part p : b.parts) {
            Direction f = p.id.equals("simulated:swivel_bearing") ? facing(p.state) : null;
            if (f == null || !f.getAxis().isHorizontal()) continue;
            Thrust rotor = null;
            for (Thrust t : all) if (t.dir == Direction.UP && t.at.distManhattan(p.pos.relative(f)) <= 4 && (rotor == null || t.force > rotor.force)) rotor = t;
            if (rotor == null) continue;
            double lean = lock(b, p.pos) - (rotor.what.startsWith("Gyroscopic") ? GYRO_HOLD : 0);
            if (lean <= 0) continue;
            Direction ahead = f.getClockWise();
            Direction look = looks(b);
            if (look == ahead.getOpposite()) ahead = look;
            out.add(new Thrust(rotor.at, ahead, HEAD_SHARE * Math.min(G * b.m, rotor.force * pressure(TAKEOFF_Y)) * Math.tan(lean),
                    Double.MAX_VALUE, HEAD, true));
        }
        return out;
    }

    private static final String HEAD = "tilting rotor head";

    /** The way the pilot looks, from what they stand or sit at; null when nothing says. */
    private static Direction looks(Body b) {
        for (Part p : b.parts) {
            Direction f = facing(p.state);
            if (f == null || !f.getAxis().isHorizontal()) continue;
            if (p.id.startsWith("aeroworks:") && p.id.endsWith("control_stand")) return f;
            // A lectern faces its reader.
            if (p.id.equals("create:lectern_controller")) return f.getOpposite();
        }
        return null;
    }

    /** What a swung propeller turns the ship with, as a share of its sideways push. */
    private static final double SWUNG = 0.73;

    /** How far a Steering Wheel is taken to swing a swivelled part, either way: past this a propeller mostly pushes sideways. */
    private static final double SWIVEL_LOCK = Math.toRadians(45);

    /**
     * Steering on a Swivel Bearing standing upright (facing up or down): the part glued to its face swings round its
     * axis, so a propeller there pushes partly sideways and a fin of Symmetric Sails meets the air at an angle. Measured
     * in-world: a Steering Wheel at 45° on a stern Wooden Propeller turned an 11 by 15 blimp about 11° a second. The part
     * is taken as the blocks within 2 of the bearing's face, which is what a small glue box of its own would hold.
     */
    private static Swivel swivel(Body b, List<Thrust> all, double v, double p0) {
        Swivel best = null;
        for (Part p : b.parts) {
            if (!p.id.equals("simulated:swivel_bearing")) continue;
            Direction f = facing(p.state);
            if (f == null || f.getAxis() != Direction.Axis.Y) continue;
            BlockPos face = p.pos.relative(f);
            if (!b.blocks.containsKey(face)) continue;
            double lock = lock(b, p.pos);
            boolean wheel = lock > 0;
            if (!wheel) lock = SWIVEL_LOCK;
            Set<BlockPos> part = new HashSet<>(List.of(face));
            ArrayDeque<BlockPos> todo = new ArrayDeque<>(part);
            while (!todo.isEmpty()) {
                BlockPos q = todo.poll();
                for (Direction d : Direction.values()) {
                    BlockPos n = q.relative(d);
                    BlockState ns = b.blocks.get(n);
                    if (ns == null || ns.isAir() || n.equals(p.pos) || n.distManhattan(face) > 2 || !part.add(n)) continue;
                    todo.add(n);
                }
            }
            double arm = Math.abs(b.along(p.cx(), p.cz()));
            if (arm < 1.5) continue;
            double torque = 0;
            String what = null;
            for (Thrust t : all) {
                // A Propeller Bearing's fan rides a swivel too: eight airships steer with their main fan that way.
                if (!part.contains(t.at) || !t.dir.getAxis().isHorizontal()) continue;
                // At speed a propeller pushes only with the air it still outruns. Fitted to eight airships timed at full wheel.
                double tq = (t.airflow < Double.MAX_VALUE ? t.force * p0 * Math.max(0.2, 1 - v / t.airflow) * SWUNG : t.force)
                        * Math.sin(lock) * arm;
                if (tq > torque) {
                    torque = tq;
                    what = t.what;
                }
            }
            // A fin: Symmetric Sail drag 1.75 x pressure x the speed across it, whose sideways share peaks at 45 degrees.
            long fins = part.stream().filter(q -> id(b.blocks.get(q)).endsWith("_symmetric_sail")).count();
            double fin = 1.75 * p0 * v * fins * Math.sin(lock) * Math.cos(lock) * arm;
            if (fin > torque && what == null) {
                torque = fin;
                what = fins + "-sail fin";
            }
            if (what == null) continue;
            String how = "swinging its " + what + " on the Swivel Bearing at " + xyz(p.pos)
                    + (wheel ? String.format(Locale.ROOT, " with the Steering Wheel (at %.0f°)", Math.toDegrees(lock)) : "");
            if (!wheel) torque = 0;
            if (best == null || torque > best.torque()) best = new Swivel(torque, how, p.pos, wheel);
        }
        return best;
    }

    /**
     * Who steers it, and with what. A pilot steers with one control turned left or right: a Steering Wheel turning a Swivel
     * Bearing, a Steering Wheel whose comparators (one at each side, each lit only while the wheel is turned that way) cut
     * that side's propellers, or an Aeroworks console's wheel sending Left and Right on two Redstone Link frequencies.
     * Running each side's propellers from a lever of its own is the fallback for a player who can't make a wheel yet.
     */
    private static void steering(Body b, Swivel swivel, List<String> faults, List<String> notes, StringBuilder out) {
        if (swivel != null) {
            if (swivel.wheel()) out.append("- Steered with one Steering Wheel, which swings the Swivel Bearing at ").append(xyz(swivel.bearing()))
                    .append(" (its own small glue box must hold the part it swings).\n");
            return;
        }
        if (consoles(b) == 0 && b.count("create:lectern_controller") > 0 && b.count("create:redstone_link") > 0) {
            out.append("- Steered with the keys of its Lectern Controller: its Left and Right go out on two Redstone Link frequencies, "
                    + "each to the link that lets the propeller on one side turn.\n");
            return;
        }
        if (consoles(b) > 0) {
            out.append("- Steered from its Aeroworks console: its Yoke Module's Turn Left and Turn Right (or a Wheel Module's Left and "
                    + "Right) go out on two Redstone Link frequencies, each to the links that cut or slow that side.\n");
            return;
        }
        List<BlockPos> wheels = new ArrayList<>();
        for (Part p : b.parts) if (p.id.equals("simulated:steering_wheel")) wheels.add(p.pos);
        for (BlockPos w : wheels) {
            Direction f = facing(b.blocks.get(w));
            if (f == null || !f.getAxis().isHorizontal()) continue;
            if (reads(b, w, f.getClockWise()) && reads(b, w, f.getCounterClockWise())) {
                out.append("- Steered with one Steering Wheel: the comparator at each side of it lights only while the wheel is turned "
                        + "one way, and slows or cuts the propellers on one side.\n");
                return;
            }
        }
        boolean makeable = Drives.canMake(new Drives.Part("simulated:steering_wheel", "steers"))
                && Drives.canMake(new Drives.Part("minecraft:comparator", "reads the wheel"));
        String fix = "steer it from an Aeroworks Control Stand at the helm instead (on an aircraft above all: a Yoke Module sends "
                + "Turn Left and Turn Right on two Redstone Link frequencies, each to the links that slow that side), or with one "
                + "Steering Wheel: a comparator against each side of the wheel (its back to "
                + "the wheel) lights only while the wheel is turned one way (the other side's for the other way), so wire or Redstone "
                + "Link each one to " + (transmission() ? "that side's Analog Transmission (stronger the further the wheel turns, so a "
                + "small turn slows that side a little and a full turn stops it; a transmission takes the stronger of its throttle's "
                + "and the wheel's signals) or a Clutch (which cuts it outright)" : "a Clutch in the propeller line on one side")
                + "; slowing one side's push swings the nose toward it (if it steers backwards, swap "
                + "the two). Or let the wheel's cog turn a Swivel Bearing under a stern propeller";
        if (!wheels.isEmpty()) {
            faults.add("its Steering Wheel at " + xyz(wheels.get(0)) + " steers nothing: a wheel only turns what its shaft or cog drives "
                    + "and what comparators at its sides read. " + Character.toUpperCase(fix.charAt(0)) + fix.substring(1));
        } else if (makeable) {
            faults.add("it turns only by running one side's propellers harder than the other's, and nothing at the helm does that with "
                    + "one control, so the pilot would juggle a lever for each side: " + fix);
        } else {
            notes.add("it steers by running one side's propellers harder, from a lever for each side, because the player can't make a "
                    + "Steering Wheel and comparators yet; tell them so in the answer, and that once they can make a "
                    + "Steering Wheel (andesite casing, a large cogwheel and a shaft) and comparators they should " + fix);
        }
    }

    private static final Drives.Part TRANSMISSION = new Drives.Part("simulated:analog_transmission", "slows its cogwheel by redstone");
    private static final Drives.Part THROTTLE_LEVER = new Drives.Part("simulated:throttle_lever", "sets a redstone strength");

    private static boolean transmission() {
        return Drives.canMake(TRANSMISSION) && Drives.canMake(THROTTLE_LEVER);
    }

    /**
     * Whether the pilot can set how fast it goes, not just flat out or stopped. A propeller is throttled when it turns on
     * the cogwheel side of an Analog Transmission that a graded signal reaches (a Throttle Lever, an Analog Lever, a
     * Redstone Link, wire): the transmission's cogwheel turns at (15 - signal)/16 of its shaft and stops at 15 (measured;
     * its shaft runs through at full speed). Thrusters take the signal strength themselves. A lever or clutch alone only
     * turns the push on or off.
     */
    private static void throttle(Body b, List<Thrust> side, List<String> faults, List<String> notes, StringBuilder out) {
        if (side.isEmpty() || b.level == null) return;
        // A tilting rotor head is worked by its stick, and a helicopter's tail rotors by its turn keys.
        if (side.stream().anyMatch(t -> t.what.equals(HEAD))) {
            out.append("- Forward and back: the stick leans the rotor head, and the craft moves the way it leans; let go and it slows to a hover.\n");
            return;
        }
        List<String> free = new ArrayList<>();
        int props = 0, throttled = 0, thrusters = 0, graded = 0;
        for (Thrust t : side) {
            if (t.airflow == Double.MAX_VALUE) {
                thrusters++;
                if (gradedNear(b, t.at)) graded++;
                continue;
            }
            props++;
            BuildCheck.Throttled part = BuildCheck.cogSide(b.blocks, b.level, t.at);
            boolean ok = !part.source() && part.part().stream().anyMatch(p -> id(b.blocks.get(p)).equals("simulated:analog_transmission")
                    && gradedNear(b, p));
            if (ok) throttled++;
            else free.add(t.what + " at " + xyz(t.at));
        }
        if (props > 0 && throttled == props && graded == thrusters) {
            out.append("- Throttle: an Analog Transmission in each propeller line, set from the helm, picks any speed from stopped "
                    + "to full in 16 steps (the speeds above are at full throttle).\n");
            return;
        }
        if (props == 0 && graded == thrusters) {
            out.append("- Throttle: the signal strength reaching its thrusters sets how hard they push.\n");
            return;
        }
        String how = "an Analog Transmission in each propeller line (or one before the line splits), its shaft taking the engine's "
                + "turn and its cogwheel passing it on toward the propeller (only the cogwheel slows; the shaft runs through at full "
                + "speed), and one Throttle Lever at the helm wired or Redstone Linked to every transmission (links carry the "
                + "strength). A transmission slows its cogwheel to (15 - signal)/16 and stops it at 15, so wrench the Throttle Lever "
                + "once to invert it: pulled back the propellers stop, pushed fully forward they run flat out";
        if (throttled > 0) {
            faults.add("some propellers are behind the throttle and some aren't (" + String.join(", ", free) + "), so it slews "
                    + "round as the throttle moves: put every propeller line behind the throttle, with " + how);
            return;
        }
        if (props == 0) {
            String thr = "its thrusters only get full signal or none (a lever or repeater), so they push flat out or not at all: "
                    + "drive them from a Throttle Lever (its strength sets their push), wired or Redstone Linked";
            if (Drives.canMake(THROTTLE_LEVER)) faults.add(thr);
            else notes.add(thr + " once the player can make one (brass casing and a stick); tell them so in the answer");
            return;
        }
        String none = "its propellers have no throttle: they run at full speed or stop (a lever or clutch only turns them on or "
                + "off), so the pilot lurches between flat out and nothing and can't ease up to a dock or a mooring";
        if (transmission()) faults.add(none + ". Give it " + how);
        else notes.add(none + ", because the player can't make an Analog Transmission and a Throttle Lever yet (brass casing, "
                + "an electron tube); tell them so in the answer, and that once they can, the upgrade is " + how);
    }

    /** Whether a graded redstone signal reaches pos: a Throttle Lever, Analog Lever, Redstone Link or wire beside it. */
    private static boolean gradedNear(Body b, BlockPos pos) {
        for (Direction d : Direction.values()) {
            BlockState s = b.blocks.get(pos.relative(d));
            if (s == null) continue;
            String id = id(s);
            if (id.equals("simulated:throttle_lever") || id.equals("create:analog_lever") || id.equals("create:redstone_link")
                    || id.equals("simulated:modulating_linked_receiver") || s.is(net.minecraft.world.level.block.Blocks.REDSTONE_WIRE)) return true;
        }
        return false;
    }

    /** Whether the helm can run each side's propellers on its own: comparators reading a wheel, or an Aeroworks console. */
    private static boolean sideControls(Body b) {
        if (consoles(b) > 0) return true;
        for (Part p : b.parts) {
            if (!p.id.equals("simulated:steering_wheel")) continue;
            Direction f = facing(p.state);
            if (f != null && f.getAxis().isHorizontal() && reads(b, p.pos, f.getClockWise()) && reads(b, p.pos, f.getCounterClockWise()))
                return true;
        }
        return false;
    }

    /** Whether a comparator beside the wheel, on its {@code side}, reads it (its back against the wheel). */
    private static boolean reads(Body b, BlockPos wheel, Direction side) {
        BlockState s = b.blocks.get(wheel.relative(side));
        return s != null && s.is(net.minecraft.world.level.block.Blocks.COMPARATOR) && facing(s) == side.getOpposite();
    }

    private static double differentialAir(Body b, List<Thrust> side, Direction forward) {
        if (forward == null) return 0;
        double left = 0, right = 0;
        for (Thrust t : side) {
            if (t.dir.getAxis() != forward.getAxis()) continue;
            double lat = forward.getAxis() == Direction.Axis.X ? t.at.getZ() + 0.5 - b.cz : t.at.getX() + 0.5 - b.cx;
            if (Math.abs(lat) < 0.75) continue;
            if (lat > 0) right += t.force * lat;
            else left -= t.force * lat;
        }
        return left > 0 && right > 0 ? Math.max(left, right) : 0;
    }

    /** The upside-down bucket a burner fills: up and sideways through open cells, then down while each layer stays closed. */
    private static Set<BlockPos> balloon(Body b, BlockPos seed) {
        Set<BlockPos> cells = new HashSet<>();
        ArrayDeque<BlockPos> todo = new ArrayDeque<>(List.of(seed));
        cells.add(seed);
        while (!todo.isEmpty()) {
            BlockPos p = todo.poll();
            for (Direction d : new Direction[] {Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST}) {
                BlockPos n = p.relative(d);
                if (cells.contains(n)) continue;
                BlockState s = b.blocks.get(n);
                if (s != null && airtight(s)) continue;
                if (outside(b, n)) return Set.of(); // the air escapes: no seal
                cells.add(n);
                todo.add(n);
            }
        }
        // Grow down a layer at a time while the layer under the lowest one is closed in sideways.
        int bottom = seed.getY();
        while (true) {
            int y = bottom - 1;
            Set<BlockPos> layer = new HashSet<>();
            boolean open = false;
            ArrayDeque<BlockPos> q = new ArrayDeque<>();
            for (BlockPos c : cells) if (c.getY() == bottom) {
                BlockPos below = c.below();
                BlockState s = b.blocks.get(below);
                if (s == null || !airtight(s)) {
                    if (layer.add(below)) q.add(below);
                }
            }
            while (!q.isEmpty() && !open) {
                BlockPos p = q.poll();
                for (Direction d : Direction.Plane.HORIZONTAL) {
                    BlockPos n = p.relative(d);
                    if (layer.contains(n)) continue;
                    BlockState s = b.blocks.get(n);
                    if (s != null && airtight(s)) continue;
                    if (outside(b, n)) {
                        open = true;
                        break;
                    }
                    layer.add(n);
                    q.add(n);
                }
            }
            if (open || layer.isEmpty()) break;
            cells.addAll(layer);
            bottom = y;
        }
        // Blocks inside the envelope take up room the air can't.
        cells.removeIf(c -> b.blocks.containsKey(c) && !b.blocks.get(c).isAir());
        return cells;
    }

    /**
     * Why a balloon's air stops short of the envelope around it, or null when it fills it: the burner's opening ends in
     * a second layer of a thick belly (the air stays in the hole), or the air finds a gap in the side lower down (a
     * bare shaft or another block that isn't airtight, or a missing block) and stops filling at that height.
     */
    private static String leak(Body b, BlockPos seed, Set<BlockPos> cells) {
        if (cells.size() <= 3) {
            List<BlockPos> thick = new ArrayList<>();
            BlockPos q = seed.above();
            while (q.getY() <= b.maxY && b.blocks.get(q) != null && airtight(b.blocks.get(q))) {
                thick.add(q);
                q = q.above();
            }
            BlockPos inside = q;
            boolean room = false;
            for (; q.getY() <= b.maxY; q = q.above()) {
                BlockState s = b.blocks.get(q);
                if (s != null && airtight(s)) {
                    room = q.getY() > inside.getY();
                    break;
                }
            }
            if (!thick.isEmpty() && room) return String.format(Locale.ROOT, "the burner's opening at %s ends in more envelope (%s), "
                    + "so its air stays in the opening instead of filling the envelope above; take %s out as well (Envelope "
                    + "Encased Shaft or envelope), or put the burner under a part of the belly one block thick",
                    xyz(seed), String.join(", ", thick.stream().map(VehicleCheck::xyz).toList()), thick.size() == 1 ? "it" : "them");
            return null;
        }
        int bottom = Integer.MAX_VALUE;
        for (BlockPos c : cells) bottom = Math.min(bottom, c.getY());
        // The layer under the air: it is still inside the envelope when most of it is closed in by envelope all round.
        List<BlockPos> start = new ArrayList<>();
        for (BlockPos c : cells)
            if (c.getY() == bottom) {
                BlockState s = b.blocks.get(c.below());
                if (s == null || !airtight(s)) start.add(c.below());
            }
        if (start.isEmpty()) return null;
        long enclosed = start.stream().filter(c -> enclosed(b, c)).count();
        if (enclosed * 2 < start.size()) return null;
        Map<BlockPos, BlockPos> from = new java.util.HashMap<>();
        ArrayDeque<BlockPos> q = new ArrayDeque<>(start);
        for (BlockPos c : start) from.put(c, c);
        BlockPos out = null;
        while (!q.isEmpty() && out == null) {
            BlockPos p = q.poll();
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos n = p.relative(d);
                if (from.containsKey(n)) continue;
                BlockState s = b.blocks.get(n);
                if (s != null && airtight(s)) continue;
                from.put(n, p);
                if (outside(b, n)) {
                    out = p;
                    break;
                }
                q.add(n);
            }
        }
        if (out == null) return null;
        List<BlockPos> path = new ArrayList<>();
        for (BlockPos p = out; ; p = from.get(p)) {
            path.add(0, p);
            if (from.get(p).equals(p)) break;
        }
        return String.format(Locale.ROOT, "its air stops at y %d, above the bottom of the envelope, because at y %d %s; sealed, the "
                + "burner fills it on down to the belly and it lifts more", bottom, bottom - 1, gap(b, path));
    }

    /** The way a balloon's first fill (up and sideways from its seed) gets out of the model, inside first; empty if none. */
    private static List<BlockPos> escape(Body b, BlockPos seed) {
        Map<BlockPos, BlockPos> from = new java.util.HashMap<>();
        ArrayDeque<BlockPos> q = new ArrayDeque<>(List.of(seed));
        from.put(seed, seed);
        while (!q.isEmpty()) {
            BlockPos p = q.poll();
            for (Direction d : new Direction[] {Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST}) {
                BlockPos n = p.relative(d);
                if (from.containsKey(n)) continue;
                BlockState s = b.blocks.get(n);
                if (s != null && airtight(s)) continue;
                if (outside(b, n)) {
                    List<BlockPos> path = new ArrayList<>();
                    for (BlockPos c = p; ; c = from.get(c)) {
                        path.add(0, c);
                        if (from.get(c).equals(c)) break;
                    }
                    return path;
                }
                from.put(n, p);
                q.add(n);
            }
        }
        return List.of();
    }

    /**
     * What lets the air out along its way out of the envelope (inside first): the blocks that stand in the skin, walled
     * in by envelope across the way the air goes, but aren't airtight, such as a bare shaft carried through it; else the
     * first block on the way, or where the way leaves the envelope's outline.
     */
    private static String gap(Body b, List<BlockPos> path) {
        List<BlockPos> run = new ArrayList<>();
        boolean walled = false;
        for (int i = 0; i < path.size(); i++) {
            BlockPos p = path.get(i);
            BlockState s = b.blocks.get(p);
            // The way the air goes through this cell: on to the next one, or in from the last at the end.
            BlockPos from = i + 1 < path.size() ? p : i > 0 ? path.get(i - 1) : p, to = i + 1 < path.size() ? path.get(i + 1) : p;
            Direction.Axis along = from.equals(to) ? Direction.Axis.Y
                    : from.getX() != to.getX() ? Direction.Axis.X : from.getY() != to.getY() ? Direction.Axis.Y : Direction.Axis.Z;
            // The skin is the last wall on the way out, so the last such run of blocks is the gap.
            if (s != null && !s.isAir() && skinned(b, p, along)) {
                if (!walled) run.clear();
                walled = true;
                if (run.size() < 4) run.add(p);
            } else walled = false;
        }
        if (run.isEmpty()) {
            BlockPos gap = null;
            for (BlockPos p : path) {
                BlockState s = b.blocks.get(p);
                if (s != null && !s.isAir()) {
                    gap = p;
                    break;
                }
                if (gap == null && !enclosed(b, p)) gap = p;
            }
            if (gap == null) gap = path.get(path.size() - 1);
            BlockState s = b.blocks.get(gap);
            if (s == null || s.isAir()) return "the envelope has a gap at about " + xyz(gap) + " (fill it with envelope)";
            run.add(gap);
        }
        List<String> names = new ArrayList<>();
        boolean shaft = false;
        for (BlockPos p : run) {
            BlockState s = b.blocks.get(p);
            names.add(s.getBlock().getName().getString() + " at " + xyz(p));
            shaft |= id(s).equals("create:shaft");
        }
        String list = names.size() == 1 ? names.get(0) : String.join(", ", names.subList(0, names.size() - 1)) + " and " + names.get(names.size() - 1);
        return list + (run.size() == 1 ? " lets it out (it isn't" : " let it out (they aren't") + " airtight"
                + (shaft ? ": an Envelope Encased Shaft carries a shaft through the skin and keeps it sealed"
                        : "; build " + (run.size() == 1 ? "that cell" : "those cells") + " of the skin in envelope") + ")";
    }

    /** Whether a cell stands in the envelope's skin: envelope on three of its four sides across the way the air goes. */
    private static boolean skinned(Body b, BlockPos p, Direction.Axis along) {
        int n = 0;
        for (Direction d : Direction.values()) {
            if (d.getAxis() == along) continue;
            BlockState s = b.blocks.get(p.relative(d));
            if (s != null && airtight(s)) n++;
        }
        return n >= 3;
    }

    /** Whether envelope closes a cell in on all four sides at its own height (inside a balloon's outline). */
    private static boolean enclosed(Body b, BlockPos c) {
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockPos q = c.relative(d);
            while (true) {
                if (outside(b, q)) return false;
                BlockState s = b.blocks.get(q);
                if (s != null && airtight(s)) break;
                q = q.relative(d);
            }
        }
        return true;
    }

    private static boolean outside(Body b, BlockPos p) {
        return p.getX() < b.minX || p.getX() > b.maxX || p.getY() < b.minY || p.getY() > b.maxY || p.getZ() < b.minZ || p.getZ() > b.maxZ;
    }

    // ---------- land ----------

    private static void land(Body b, Map<BlockPos, Float> rpm, StringBuilder out, List<String> faults, List<String> notes) {
        List<Part> mounts = b.parts.stream().filter(p -> p.id.equals("offroad:wheel_mount")).toList();
        int n = mounts.size();
        double setting = suspension(b, mounts);
        // A design's mounts are printed at 5 unless it says otherwise.
        double k = Math.min(b.m, Double.isNaN(setting) ? WHEEL_LOWEST : setting), perWheel = b.m / n;
        double drive = 0;
        int driven = 0;
        for (Part p : mounts) {
            float r = Math.abs(rpm.getOrDefault(p.pos, 0f));
            if (r > 0) {
                driven++;
                drive += 1.75 * r;
            }
        }
        out.append(String.format(Locale.ROOT, "- %d wheel mount%s, %d driven, carrying about %.0f mass each.\n", n, n == 1 ? "" : "s",
                driven, perWheel));
        if (n < 3) faults.add("it has " + n + " wheel mount" + (n == 1 ? "" : "s") + "; it needs at least 3 (better 4) to stand");
        if (perWheel > 23.6 * k) faults.add(String.format(Locale.ROOT, "each wheel carries about %.0f mass, more than its "
                + "suspension holds at %s (about %.0f): it bottoms out; add wheels, or raise the mounts' suspension setting",
                perWheel, Double.isNaN(setting) ? "the default setting" : "its setting", 23.6 * k));
        if (driven == 0) {
            faults.add("no wheel mount is turned: drive at least two with a shaft from an engine on board");
            return;
        }
        // Matches 24 cars and trucks driven on a test server to 0.1: wool and envelope drag like a balloon's skin.
        double v = drive / (n * WHEEL_ROLL * k + DAMP * b.m + 0.2 * b.parts.stream().filter(p -> airtight(p.state)).count());
        FIGURES.get().put("top", v);
        out.append(String.format(Locale.ROOT, "- Top speed on flat ground about %.1f blocks/s.\n", v));
        judgeSpeed(v, CAR_BAD, CAR_SLOW, "vehicle", faults, notes);
        double push = drive / b.m;
        if (push < WHEEL_STALLS) notes.add(String.format(Locale.ROOT, "it is weak for its weight (push %.1f per mass): it stalls on a "
                + "long 1:2 hill, which takes 2.7; tell the player, or give it more RPM, a second driven axle or a lighter body "
                + "(a painted Copycat Block weighs 0.01, concrete 1)", push));
        // Turned mounts on parallel axles all roll the same way only when they turn the same way.
        for (Direction.Axis axis : List.of(Direction.Axis.X, Direction.Axis.Z)) {
            List<String> plus = new ArrayList<>(), minus = new ArrayList<>();
            for (Part p : mounts) {
                Direction f = facing(p.state);
                float r = rpm.getOrDefault(p.pos, 0f);
                if (f != null && f.getAxis() == axis && r != 0) (r > 0 ? plus : minus).add(xyz(p.pos));
            }
            if (!plus.isEmpty() && !minus.isEmpty()) faults.add("its driven wheels work against each other: the mounts at "
                    + String.join(", ", plus) + " roll one way and those at " + String.join(", ", minus) + " the other; turn "
                    + "their lines the same way (one more cogwheel between them, or an engine turned round)");
        }
        if (mounts.stream().noneMatch(p -> steered(b, p))) faults.add("nothing steers it: a wheel turns (up to 30°) when a signal "
                + "reaches the cell just ahead of or just behind its Wheel Mount, and no mount has one there. Put a Redstone Link "
                + "receiver ahead of and behind each front mount, on the frequencies the links beside the Steering Wheel's two "
                + "comparators send on");
        else notes.add("it steers by redstone into a mount's sides (up to 30°); tyres go in the mounts");
    }

    /** Push per mass a vehicle needs to get up a long hill of one block in two. */
    private static final double WHEEL_STALLS = 2.2;

    /** Whether a signal can come in ahead of or behind the mount: a part that gives one there, or a solid block beside one. */
    private static boolean steered(Body b, Part mount) {
        Direction f = facing(mount.state);
        if (f == null) return true;
        for (Direction d : List.of(f.getClockWise(), f.getCounterClockWise())) {
            BlockPos at = mount.pos.relative(d);
            BlockState s = b.blocks.get(at);
            if (s == null) continue;
            if (signal(s)) return true;
            if (s.isRedstoneConductor(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, BlockPos.ZERO) || BlockData.copycat(s))
                for (Direction e : Direction.values()) {
                    BlockState t = b.blocks.get(at.relative(e));
                    if (t != null && signal(t)) return true;
                }
        }
        return false;
    }

    /** Whether the block can give a redstone signal; a link only when it receives. */
    private static boolean signal(BlockState s) {
        return id(s).equals(LINK) ? receives(s) : s.isSignalSource() || id(s).contains("linked");
    }

    // ---------- verdicts ----------

    private static void judgeSpeed(double v, double bad, double slow, String what, List<String> faults, List<String> notes) {
        if (v < bad) faults.add(String.format(Locale.ROOT, "it crawls at %.1f blocks/s: too slow to be a usable %s (it should "
                + "manage at least %.0f); more thrust or less weight and drag", v, what, slow));
        else if (v < slow) notes.add(String.format(Locale.ROOT, "it is slow for a %s (%.1f blocks/s)", what, v));
    }

    /**
     * Turning by banking: rolled into a lean, the wings' lift tips with the plane and its sideways share curves the path
     * round (rate = gravity x tan(bank) / speed), and an upright fin far aft swings the nose to follow (it meets the air
     * sideways as the path curves). Without a fin the plane slides round nose-first only as far as its drag lets it.
     */
    private static void bankTurn(Body b, Wings w, Direction best, double v, List<String> faults, StringBuilder out) {
        double fin = 0;
        for (Wings.Wing wing : w.all) {
            if (wing.push().getAxis() != best.getClockWise().getAxis()) continue;
            double arm = forward(b, best, wing.part().cx(), wing.part().cz());
            if (arm < -2) fin += wing.par() * -arm;
        }
        if (fin <= 0) {
            faults.add("nothing keeps its nose into a turn: banked, its wings pull it round but nothing swings the nose to follow, "
                    + "so it slides sideways. Give it an upright fin at the tail (Symmetric Sails standing on edge along the boom)");
            return;
        }
        double deg = Math.toDegrees(G * Math.tan(Math.toRadians(30)) / Math.max(v, 1));
        FIGURES.get().put("turn", deg);
        out.append(String.format(Locale.ROOT, "- Turns by banking, as a real plane does: the stick rolls it into a lean, and its "
                + "wings' lift, tipped with it, curves its path round while the upright fin at the tail swings the nose to "
                + "follow. Banked 30° at %.0f blocks/s it turns about %.0f°/s (slower is a wider, gentler turn); a little back "
                + "stick holds its height in the turn, and rolling level again stops it.\n", v, deg));
    }

    /**
     * Who flies an aileron plane: its Tilt Adapters swing the surfaces to the strength of the Redstone Links beside them,
     * so something at the seat must send those signals: an Aeroworks console's stick (a Joystick Module or a Yoke).
     */
    private static void stick(Body b, List<String> faults, StringBuilder out) {
        if (consoles(b) == 0 && b.count("aeroworks:joystick") == 0) {
            faults.add("nothing at the pilot's seat sends its Tilt Adapters their signals, so the ailerons and elevator never move: "
                    + "put an Aeroworks Control Stand in front of the seat with a Joystick Module (Left and Right to the ailerons' "
                    + "links, Forward and Back to the elevator's), each direction on its own Redstone Link frequency");
            return;
        }
        out.append("- Flown from its Aeroworks console: the stick's Left and Right swing the ailerons, its Forward and Back the "
                + "elevator, each direction on its own Redstone Link frequency to the links at the Tilt Adapters' sides (a "
                + "stronger signal swings them further, up to 45° at full stick).\n");
    }

    private static void turn(double torque, double damping, String how, List<String> faults, List<String> notes, StringBuilder out, String what) {
        if (torque <= 0 || how == null) {
            faults.add("nothing turns it: it can only go straight. " + switch (what) {
                case "aircraft" -> "Steer it from an Aeroworks Control Stand at the helm, its Yoke Module sending Turn Left and "
                        + "Turn Right on two Redstone Link frequencies to the links that slow that side's propeller line through an "
                        + "Analog Transmission, or with one Steering Wheel: its cog turning a Swivel Bearing under a "
                        + "propeller at the stern, or a propeller on each side with a comparator at each side of the wheel (its back "
                        + "against the wheel, pointing away) slowing that side's line through an Analog Transmission, or cutting it "
                        + "through a Clutch; rudders work only in water";
                case "submarine" -> "Put propellers on both sides and slow one side at a time from the Steering Wheel, or glue High "
                        + "Seas Rudder blocks under a Swivel Bearing at the stern, its cog joined to the Steering Wheel's by a row of cogwheels";
                default -> "Steer with the Boat Engine's tiller, High Seas Rudder blocks glued under a Swivel Bearing at the stern (its "
                        + "cog joined to the Steering Wheel's by a row of cogwheels), or propellers on both sides";
            });
            return;
        }
        double deg = Math.toDegrees(torque / damping);
        FIGURES.get().put("turn", deg);
        out.append(String.format(Locale.ROOT, "- Turns at about %.0f°/s at speed, by %s.\n", deg, how));
        // Measured: the airships laid out like this turned about 1°/s.
        if (deg < TURN_BAD && how.contains("Wooden Propeller on the Swivel Bearing")) {
            faults.add(String.format(Locale.ROOT, "it barely turns (%.1f°/s: a full circle takes about %.0f minutes), because its small "
                    + "Wooden Propeller can't push much at speed. Carry the main fan on the Swivel Bearing instead, swung 4 to 8° by "
                    + "the Steering Wheel: that turns an airship about 10°/s", deg, Math.max(1, 6 / deg)));
            return;
        }
        if (deg < TURN_BAD) faults.add(String.format(Locale.ROOT, "it barely turns (%.1f°/s): a full circle takes %.0f s; it "
                + "needs a stronger turning force farther from its centre", deg, 360 / deg));
        else if (deg < TURN_SLOW) notes.add(String.format(Locale.ROOT, "it turns slowly (%.0f°/s)", deg));
    }

    // ---------- helpers ----------

    static double mass(BlockGetter getter, BlockPos pos, BlockState s) {
        try {
            return dev.ryanhcode.sable.physics.config.block_properties.PhysicsBlockPropertyHelper.getMass(getter, pos, s);
        } catch (RuntimeException | LinkageError e) {
            return s.getCollisionShape(getter, pos).isEmpty() ? 0 : 1;
        }
    }

    private static double volume(BlockState s) {
        try {
            return dev.ryanhcode.sable.physics.config.block_properties.PhysicsBlockPropertyHelper.getVolume(s);
        } catch (RuntimeException | LinkageError e) {
            return 1;
        }
    }

    /**
     * The Boat Engine's own rules for a usable tiller: taking it (empty-hand right-click) is refused with "There is no room to sit
     * at the tiller" when any block's collision touches the box HelmServer.tryMount tests at helmAnchor, and the engine can't be
     * placed on top of a block (its propeller hangs in the space below).
     */
    private static void boatEngines(Map<BlockPos, BlockState> blocks, BlockGetter getter, List<String> faults) {
        for (Map.Entry<BlockPos, BlockState> e : blocks.entrySet()) {
            if (!id(e.getValue()).equals("create_high_seas:boat_engine")) continue;
            BlockPos pos = e.getKey();
            Direction f = facing(e.getValue());
            if (f == null || !f.getAxis().isHorizontal()) continue;
            BlockState below = blocks.get(pos.below());
            if (below != null && !below.canBeReplaced())
                faults.add("the Boat Engine at " + xyz(pos) + " sits on " + below.getBlock().getName().getString() + ", but a Boat Engine "
                        + "can't be placed on top of a block: its propeller hangs in the block below, so mount it where that block is open "
                        + "or water (over the stern edge)");
            Vec3 a;
            try {
                a = com.maxenonyme.highseas.block.entity.BoatEngineBlockEntity.helmAnchor(pos, f);
            } catch (LinkageError err) {
                continue;
            }
            AABB seat = new AABB(a.x - 0.25, a.y + 0.3, a.z - 0.25, a.x + 0.25, a.y + 1.5, a.z + 0.25);
            List<String> in = new ArrayList<>();
            for (BlockPos q : BlockPos.betweenClosed(BlockPos.containing(seat.minX, seat.minY, seat.minZ),
                    BlockPos.containing(seat.maxX, seat.maxY, seat.maxZ))) {
                BlockState s = blocks.get(q);
                if (s == null || s.getCollisionShape(getter, q).isEmpty()) continue;
                VoxelShape shape = s.getCollisionShape(getter, q).move(q.getX(), q.getY(), q.getZ());
                if (shape.toAabbs().stream().anyMatch(box -> box.intersects(seat))) in.add(s.getBlock().getName().getString() + " at " + xyz(q));
            }
            if (!in.isEmpty())
                faults.add("no one can take the tiller of the Boat Engine at " + xyz(pos) + ": the engine needs open space for the "
                        + "helmsman two blocks out from its " + f.getSerializedName() + " side (the side it faces), at its height and one "
                        + "above, reaching a sliver into the column on the helmsman's left, and " + String.join(", ", in) + " fill that, so the "
                        + "engine says there is no room to sit at the tiller; clear those blocks (a deck, carpet or top slab is fine)");
            // The helmsman is held at that spot only while at the tiller: on letting go they drop from it, so the
            // vehicle has to be under their feet there, not open water beside the stern.
            BlockPos spot = BlockPos.containing(a.x, a.y, a.z);
            if (footing(blocks, getter, a) == null) {
                String turn = "turn the engine to face into the boat, with deck (or a floor block) two blocks in from it";
                for (Direction d : Direction.Plane.HORIZONTAL) {
                    if (d == f) continue;
                    Vec3 other;
                    try {
                        other = com.maxenonyme.highseas.block.entity.BoatEngineBlockEntity.helmAnchor(pos, d);
                    } catch (LinkageError err) {
                        break;
                    }
                    if (footing(blocks, getter, other) != null) {
                        turn = "turn the engine to face " + d.getSerializedName() + ", into the boat, so the helmsman stands on the "
                                + "deck at " + xyz(BlockPos.containing(other.x, other.y, other.z));
                        break;
                    }
                }
                faults.add("whoever takes the tiller of the Boat Engine at " + xyz(pos) + " stands two blocks out from the side it "
                        + "faces (" + f.getSerializedName() + "), at " + xyz(spot) + ", and no block of the vehicle is under their feet "
                        + "there: they would hang outside the boat at the tiller and fall off as soon as they let go; " + turn);
            }
        }
    }

    /**
     * Heavy storage blocks (iron, gold, copper and the like) carried as dead weight. A player may add one to trim a ship
     * they built; a designed ship sits level by its hull shape and layout, so in a model they are a fault.
     */
    private static void ballast(Map<BlockPos, BlockState> blocks, BlockGetter getter, List<String> faults) {
        Map<String, Integer> found = new java.util.TreeMap<>();
        blocks.forEach((p, s) -> {
            if (s.is(STORAGE_BLOCKS) && mass(getter, p, s) >= 2 && !powers(blocks, p, s))
                found.merge(s.getBlock().getName().getString(), 1, Integer::sum);
        });
        if (found.isEmpty()) return;
        List<String> what = new ArrayList<>();
        found.forEach((n, c) -> what.add(c + " " + n));
        faults.add("it carries " + String.join(", ", what) + " as dead weight: a designed ship sits level and upright by the "
                + "shape of its hull and where its rooms and machines go, not by ballast (that is the player's own fix for a "
                + "ship they built). Take the ballast out and shape or lay out the hull so it balances");
    }

    /** A block of redstone that touches something else of the vehicle is powering it (a burner, a bearing), not ballast. */
    private static boolean powers(Map<BlockPos, BlockState> blocks, BlockPos p, BlockState s) {
        if (!s.isSignalSource()) return false;
        for (Direction d : Direction.values()) {
            BlockState next = blocks.get(p.relative(d));
            if (next != null && !next.isAir() && !next.is(STORAGE_BLOCKS)) return true;
        }
        return false;
    }

    /** Aeroworks consoles (stands and desks, plain or copycat): their modules send on Redstone Link frequencies. */
    private static long consoles(Body b) {
        return b.count("aeroworks:control_desk") + b.count("aeroworks:control_stand") + b.count("aeroworks:copycat_control_desk")
                + b.count("aeroworks:copycat_control_stand");
    }

    /** Controls a player has to stand at and use by hand, from the vehicle itself. */
    static boolean isControl(String id) {
        return id.equals("simulated:steering_wheel") || id.equals("simulated:throttle_lever") || id.equals("simulated:linked_typewriter")
                || id.equals("minecraft:lever") || id.equals("create_submarine:pump_controller") || id.equals("aeroworks:control_stand")
                || id.equals("aeroworks:control_desk") || id.equals("aeroworks:copycat_control_stand") || id.equals("aeroworks:copycat_control_desk");
    }

    /**
     * Where a player's feet rest at {@code feet} (a point on the vehicle): the top of the highest vehicle block under the
     * middle of their footprint, from half a block below to the 0.3 the helm's room test leaves free, or null when
     * nothing of the vehicle is there to stand on.
     */
    static Double footing(Map<BlockPos, BlockState> blocks, BlockGetter getter, Vec3 feet) {
        AABB under = new AABB(feet.x - 0.15, feet.y - 0.5, feet.z - 0.15, feet.x + 0.15, feet.y + 0.3, feet.z + 0.15);
        Double top = null;
        for (BlockPos q : BlockPos.betweenClosed(BlockPos.containing(under.minX, under.minY, under.minZ),
                BlockPos.containing(under.maxX, under.maxY, under.maxZ))) {
            BlockState s = blocks.get(q);
            if (s == null) continue;
            VoxelShape shape = s.getCollisionShape(getter, q);
            if (shape.isEmpty()) continue;
            for (AABB box : shape.move(q.getX(), q.getY(), q.getZ()).toAabbs())
                if (box.intersects(under) && box.maxY <= under.maxY && (top == null || box.maxY > top)) top = box.maxY;
        }
        return top;
    }

    /**
     * Every Steering Wheel, Throttle Lever, lever and other hand control has to be in reach (a player's 4.5 blocks, from
     * the eyes to the nearest point of the block) of a spot on the vehicle a player can stand on: vehicle blocks under
     * the feet and room for a body above. A control that can only be worked from outside the vehicle, from the water or
     * from thin air, is of no use once it moves.
     */
    private static void controls(Map<BlockPos, BlockState> blocks, BlockGetter getter, List<String> faults) {
        List<BlockPos> controls = new ArrayList<>();
        blocks.forEach((p, s) -> {
            if (isControl(id(s))) controls.add(p);
        });
        if (controls.isEmpty()) return;
        List<Vec3> eyes = new ArrayList<>();
        for (Map.Entry<BlockPos, BlockState> e : blocks.entrySet()) {
            // Nobody works a wheel standing on top of it.
            if (isControl(id(e.getValue()))) continue;
            BlockPos cell = e.getKey().above();
            Vec3 feet = Vec3.atBottomCenterOf(cell);
            Double top = footing(blocks, getter, feet.add(0, 0.25, 0));
            if (top == null || top < cell.getY() - 0.5 || top > cell.getY() + 0.25) continue;
            AABB body = new AABB(feet.x - 0.3, top + 0.01, feet.z - 0.3, feet.x + 0.3, top + 1.8, feet.z + 0.3);
            if (blocked(blocks, getter, body)) continue;
            eyes.add(new Vec3(feet.x, top + 1.62, feet.z));
        }
        List<String> out = new ArrayList<>();
        for (BlockPos c : controls) {
            AABB box = new AABB(c);
            boolean reach = eyes.stream().anyMatch(eye -> {
                double dx = Math.max(box.minX - eye.x, Math.max(0, eye.x - box.maxX));
                double dy = Math.max(box.minY - eye.y, Math.max(0, eye.y - box.maxY));
                double dz = Math.max(box.minZ - eye.z, Math.max(0, eye.z - box.maxZ));
                return dx * dx + dy * dy + dz * dz <= 4.5 * 4.5;
            });
            if (!reach) out.add(blocks.get(c).getBlock().getName().getString() + " at " + xyz(c));
        }
        if (!out.isEmpty())
            faults.add("no one can work " + String.join(", ", out) + " from the vehicle: there is no spot on board to stand within "
                    + "reach (4.5 blocks) of it, with vehicle blocks underfoot and two blocks of room above. Put the controls by the "
                    + "deck or cabin floor where the driver stands");
    }

    private static boolean blocked(Map<BlockPos, BlockState> blocks, BlockGetter getter, AABB body) {
        for (BlockPos q : BlockPos.betweenClosed(BlockPos.containing(body.minX, body.minY, body.minZ),
                BlockPos.containing(body.maxX, body.maxY, body.maxZ))) {
            BlockState s = blocks.get(q);
            if (s == null) continue;
            VoxelShape shape = s.getCollisionShape(getter, q);
            if (!shape.isEmpty() && shape.move(q.getX(), q.getY(), q.getZ()).toAabbs().stream().anyMatch(b -> b.intersects(body)))
                return true;
        }
        return false;
    }

    /** Sable gives a block no buoyancy or drag when all six neighbours are full blocks. */
    private static boolean interior(Map<BlockPos, BlockState> blocks, BlockGetter getter, BlockPos pos) {
        for (Direction d : Direction.values()) {
            BlockPos n = pos.relative(d);
            BlockState s = blocks.get(n);
            if (s == null || !s.isCollisionShapeFullBlock(getter, n)) return false;
        }
        return true;
    }

    private static boolean airtight(BlockState s) {
        return s.is(AIRTIGHT) || s.is(BlockTags.WOOL);
    }

    /** Whether it holds a balloon's air in (envelope, encased shafts through it, wool). */
    static boolean isAirtight(BlockState s) {
        return airtight(s);
    }

    private static boolean isPropeller(String id) {
        return id.equals("aeronautics:propeller_bearing") || id.equals("aeronautics:gyroscopic_propeller_bearing")
                || id.equals("aeronautics:wooden_propeller") || id.equals("aeronautics:andesite_propeller") || id.equals("aeronautics:smart_propeller");
    }

    /** Create: Flight Control's Smart Vector Thrusters (the big one and the small pan-tilt one), not the nozzle item. */
    static boolean isSmartThruster(String id) {
        return id.equals("create_flight_control:smart_vector_thruster") || id.equals("create_flight_control:smart_vector_thruster_small");
    }

    /**
     * A Flight Control Computer flying it: one on board with a Smart Attitude Stabilizer and Smart Vector Thrusters,
     * which it swings and throttles to hold the stabilizer's attitude (measured: a 21-wide test jet held level within
     * 1.5 degrees at 28 to 47 blocks/s with the Medium preset; at the default Weak preset it sagged 12 to 27 degrees).
     */
    static boolean flightComputer(Body b) {
        return b.count("create_flight_control:flight_control_computer") > 0 && b.count("create_flight_control:attitude_hold") > 0
                && b.parts.stream().anyMatch(p -> isSmartThruster(p.id));
    }

    /** The forward speed its Velocity Coupler holds: the setting in the world, JET_SPEED in a model; 0 with none. */
    private static double couplerSpeed(Body b) {
        double best = 0;
        for (Part p : b.parts) {
            if (!p.id.equals("create_flight_control:velocity_coupler")) continue;
            // A model's blocks have no block entities (its cells aren't in the world): the laid-out setting.
            var be = b.level instanceof net.minecraft.world.level.Level lvl ? lvl.getBlockEntity(p.pos) : null;
            if (be == null || !net.minecraft.core.registries.BuiltInRegistries.BLOCK_ENTITY_TYPE
                    .getKey(be.getType()).toString().equals(p.id)) return JET_SPEED;
            var lvl = (net.minecraft.world.level.Level) b.level;
            var tag = be.saveWithoutMetadata(lvl.registryAccess());
            for (String k : new String[] {"maxVzNeg", "maxVzPos", "maxVxNeg", "maxVxPos"}) best = Math.max(best, tag.getDouble(k));
        }
        return best;
    }

    /** The yaw rate its Angular Velocity Coupler allows, rad/s: the setting in the world, JET_TURN in a model. */
    private static double couplerTurn(Body b) {
        double best = 0;
        for (Part p : b.parts) {
            if (!p.id.equals("create_flight_control:angular_velocity_coupler")) continue;
            var be = b.level instanceof net.minecraft.world.level.Level lvl ? lvl.getBlockEntity(p.pos) : null;
            if (be == null || !net.minecraft.core.registries.BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(be.getType()).toString().equals(p.id))
                return JET_TURN;
            var lvl = (net.minecraft.world.level.Level) b.level;
            var tag = be.saveWithoutMetadata(lvl.registryAccess());
            best = Math.max(best, Math.max(tag.getDouble("maxWyPos"), tag.getDouble("maxWyNeg")));
        }
        return best;
    }

    /**
     * How the crew flies a flight-computer plane: the couplers take their inputs from Redstone Proxy faces, which a
     * console's Redstone Links feed, all linked with the Tool Gun or printed linked from a schematic.
     */
    private static void jetControls(Body b, List<String> faults, List<String> notes, StringBuilder out) {
        boolean proxy = b.count("create_flight_control:flight_control_redstone_proxy") > 0;
        if (b.count("create_flight_control:velocity_coupler") > 0)
            out.append("- Throttle: its Velocity Coupler, through the flight computer: while its forward input is on, the "
                    + "thrusters hold the forward speed set in its screen; off, they stop pushing and it slows.\n");
        if (!proxy && b.count("create_flight_control:mouse_flight_controller") == 0)
            faults.add("nothing at the helm reaches its couplers: put a Flight Control Redstone Proxy on board, link the couplers "
                    + "to it with the Tool Gun and map its faces (Forward Velocity, yaw left and right) to Redstone Link receivers "
                    + "the console's controls send to");
        notes.add("its flight computer works only once it is linked and set. A schematic carries Create: Flight Control's links "
                + "and settings (a jet the server lays out has them all; a schematic the player saves keeps what they set), so "
                + "a Schematicannon prints them ready; built by hand, the player links it with the Flight Control Tool Gun "
                + "(select each Smart Vector Thruster, the Smart Attitude Stabilizer and each coupler, then right-click the "
                + "computer; select each thruster, then right-click its Fluid Tank; select each coupler, then right-click the "
                + "Redstone Proxy), opens the computer empty-handed, sets Default ON and presses Apply Thrust, and sets the "
                + "stabilizer's Default Enabled On; tell the player each step the model's wiring doesn't carry");
        notes.add("each Smart Vector Thruster needs a Smart Vector Thruster Nozzle installed (right-click it with one) and fuel: "
                + "lava, or TFMG diesel, gasoline or kerosene (two to four times as long a burn), piped into its sides or from a Fluid Tank within 2 blocks linked to it with the "
                + "Tool Gun (lava burns 1000 mB a minute at full thrust; cruising takes a few percent "
                + "of that)");
        notes.add("its Smart Attitude Stabilizer should be set to Level (no yaw hold) with the Medium preset (P 50, D 10): at the "
                + "Weak preset it sags many degrees nose down at speed");
        notes.add("assemble it with the engine that turns the controllers cold, and light it after: assembled with that shaft "
                + "turning, the stabilizer and a coupler went missing from the ship");
    }

    private static boolean isThruster(String id) {
        return id.startsWith("createpropulsion:") && (id.endsWith("thruster")) && !id.startsWith("createpropulsion:creative");
    }

    private static Direction facing(BlockState s) {
        if (s.hasProperty(BlockStateProperties.FACING)) return s.getValue(BlockStateProperties.FACING);
        if (s.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) return s.getValue(BlockStateProperties.HORIZONTAL_FACING);
        return null;
    }

    /** Air pressure at height y: 1 at sea level, thinning as exp(-0.004·(y-63)), capped at 1.5. */
    static double pressure(double y) {
        return Math.min(1.5, Math.exp(-0.004 * (y - 63)));
    }

    static String id(BlockState s) {
        return BuiltInRegistries.BLOCK.getKey(s.getBlock()).toString();
    }

    private static TagKey<Block> tag(String id) {
        return TagKey.create(Registries.BLOCK, ResourceLocation.parse(id));
    }

    private static String xyz(BlockPos p) {
        return p.getX() + "," + p.getY() + "," + p.getZ();
    }

    private static double sq(double d) {
        return d * d;
    }
}
