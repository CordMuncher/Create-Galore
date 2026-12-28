package dev.creategalore.bridge.guideai;

import java.lang.reflect.Method;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.HalfTransparentBlock;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.SupportType;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.common.Tags;

/**
 * Whether a build works for the player using it, not only for its machines: posts that rest on something, and on a
 * vehicle a crew that can walk from the helm to everything they have to tend, climb aboard once it has landed, see
 * out ahead from the helm, and stay warm at the heights it climbs to.
 *
 * <p>Players are modelled the way Minecraft moves them: 0.6 wide and 1.8 tall, eyes 1.62 up, a jump of 1.25 (a full
 * block and a slab's step), a 4.5 block reach that needs a clear line to the block. Doors, trapdoors and fence gates
 * are walked through (a player opens them); ladders, vines and scaffolding are climbed. Warmth uses Cold Sweat
 * Altitude's own shelter test (ShelterManager.enclosure, radius 4 as the pack's coldsweat_altitude-server.toml sets
 * it) on the blocks of the vehicle: from y 128 the open air chills, from y 192 (low_sky, wind 0.65) it freezes a bare
 * player within about half a minute, and a place counts as sheltered from 0.9 enclosure.
 */
final class PlayerCheck {
    private static final double REACH = 4.5, EYE = 1.62, HEIGHT = 1.8, JUMP = 1.25, DROP = 3.5;
    private static final int COLD = 128, FREEZING = 192, SHELTER_RADIUS = 4;
    private static final double SHELTERED = 0.9;
    /** A seated player's eyes above the seat block's bottom, and how far a line of sight is followed. */
    private static final double SEATED_EYE = 1.43, SIGHT = 24;

    private PlayerCheck() {
    }

    /** Where a player can be: feet in {@code cell} on a floor at {@code top}, or holding a ladder there. */
    record Node(BlockPos cell, double top, boolean climb, boolean ground) {
        Vec3 eye() {
            return new Vec3(cell.getX() + 0.5, top + EYE, cell.getZ() + 0.5);
        }

        /** The block Cold Sweat Altitude tests shelter from: one above the player's feet. */
        BlockPos head() {
            return BlockPos.containing(cell.getX() + 0.5, top + 1, cell.getZ() + 0.5);
        }
    }

    /** The blocks of a model as a world of their own, air everywhere else. */
    record Cells(Map<BlockPos, BlockState> blocks) implements BlockGetter {
        @Override
        public BlockEntity getBlockEntity(BlockPos pos) {
            return null;
        }

        @Override
        public BlockState getBlockState(BlockPos pos) {
            return blocks.getOrDefault(pos, Blocks.AIR.defaultBlockState());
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

    // ---------- posts ----------

    /**
     * Fences and walls stand as posts and rails: a post shows a gap, and joins nothing, where the block it stands on
     * or meets has no full face under its middle (a bottom slab's top, a top slab's underside, a trapdoor's edge).
     * Null when nothing is wrong.
     */
    static BuildCheck.Report posts(Map<BlockPos, BlockState> blocks) {
        BlockGetter getter = new Cells(blocks);
        List<String> gaps = new ArrayList<>();
        for (BlockPos p : sorted(blocks.keySet())) {
            BlockState s = blocks.get(p);
            if (!post(s)) continue;
            BlockState below = blocks.get(p.below()), above = blocks.get(p.above());
            if (below != null && !post(below) && !below.getCollisionShape(getter, p.below()).isEmpty()
                    && !below.isFaceSturdy(getter, p.below(), Direction.UP, SupportType.CENTER))
                gaps.add(name(s) + " at " + xyz(p) + " stands on " + what(below) + " at " + xyz(p.below()));
            if (above != null && !post(above) && !above.getCollisionShape(getter, p.above()).isEmpty()
                    && !above.isFaceSturdy(getter, p.above(), Direction.DOWN, SupportType.CENTER))
                gaps.add(name(s) + " at " + xyz(p) + " meets " + what(above) + " at " + xyz(p.above()) + " above it");
        }
        if (gaps.isEmpty()) return null;
        String list = gaps.size() > 6 ? String.join("; ", gaps.subList(0, 6)) + " and " + (gaps.size() - 6) + " more"
                : String.join("; ", gaps);
        String fault = "posts that don't meet what holds them: " + list + ". A fence or wall post only reaches a full face, so "
                + "a half-block gap shows there and the post joins nothing; stand posts on full blocks or top slabs, and end "
                + "them under full blocks or bottom slabs";
        return new BuildCheck.Report("How its posts meet the blocks around them" + BuildCheck.FOR_YOU + ":\n- PROBLEM: "
                + fault + ".", List.of(fault));
    }

    private static boolean post(BlockState s) {
        return s != null && (s.is(BlockTags.FENCES) || s.is(BlockTags.WALLS));
    }

    private static String what(BlockState s) {
        if (s.getBlock() instanceof SlabBlock && s.hasProperty(SlabBlock.TYPE))
            return (s.getValue(SlabBlock.TYPE) == SlabType.BOTTOM ? "a bottom " : "a top ") + name(s);
        if (s.getBlock() instanceof TrapDoorBlock) return "the edge of " + name(s);
        return name(s);
    }

    // ---------- the crew ----------

    /**
     * The crew's checks on a vehicle, added to its faults and notes: fuel and the Physics Assembler within walking
     * reach of the helm, a way aboard from the ground it lands on (when it lands), and a sheltered helm at the heights
     * it reaches ({@code ceiling}, NaN when it doesn't fly).
     */
    static void vehicle(Map<BlockPos, BlockState> blocks, double ceiling, boolean lands, boolean open, List<String> faults,
            List<String> notes) {
        vehicle(blocks, ceiling, lands, open, false, faults, notes);
    }

    /**
     * As above; {@code parks}: it stands on the ground between trips (a car, a plane, a helicopter), so what burns fuel is
     * filled there: from the ground beside it, through its doors and hatches, or from on board (a Portable Engine's one
     * slot takes a whole stack). An airship or a boat stays out for long and has to be fuelled under way.
     */
    static void vehicle(Map<BlockPos, BlockState> blocks, double ceiling, boolean lands, boolean open, boolean parks, List<String> faults,
            List<String> notes) {
        BlockGetter getter = new Cells(blocks);
        int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        int groundY = Integer.MAX_VALUE;
        for (Map.Entry<BlockPos, BlockState> e : blocks.entrySet()) {
            BlockPos p = e.getKey();
            minX = Math.min(minX, p.getX());
            maxX = Math.max(maxX, p.getX());
            minZ = Math.min(minZ, p.getZ());
            maxZ = Math.max(maxZ, p.getZ());
            if (!e.getValue().getCollisionShape(getter, p).isEmpty()) groundY = Math.min(groundY, p.getY());
        }
        if (groundY == Integer.MAX_VALUE) return;
        // On wheels it stands higher: they reach down below the mounts, and the ground lies there.
        final int low = groundY;
        final double ground = low - (parks && blocks.entrySet().stream().anyMatch(e -> e.getKey().getY() == low
                && id(e.getValue()).equals("offroad:wheel_mount")) ? VehicleCheck.WHEEL_FOOT : 0);

        Map<BlockPos, Node> aboard = standing(blocks, getter);
        // Landed, it rests on its lowest blocks: the ground's top is their bottom, and a player can stand anywhere
        // around and under it that leaves room.
        Map<BlockPos, Node> landed = new HashMap<>(aboard);
        for (int x = minX - 2; x <= maxX + 2; x++)
            for (int z = minZ - 2; z <= maxZ + 2; z++) {
                BlockPos cell = new BlockPos(x, groundY, z);
                if (!landed.containsKey(cell) && free(blocks, getter, cell, ground, ground + HEIGHT))
                    landed.put(cell, new Node(cell, ground, false, true));
            }

        // The helm: wherever the controls can be worked from, or beside a seat when there are none.
        List<BlockPos> controls = new ArrayList<>(), seats = new ArrayList<>(), fuel = new ArrayList<>(), assemblers = new ArrayList<>();
        blocks.forEach((p, s) -> {
            String id = id(s);
            if (VehicleCheck.isControl(id)) controls.add(p);
            if (id.endsWith("_seat") || id.endsWith(":seat")) seats.add(p);
            if (fuelled(id)) fuel.add(p);
            if (id.equals("simulated:physics_assembler")) assemblers.add(p);
        });
        Set<Node> helm = new LinkedHashSet<>();
        for (Node n : aboard.values()) {
            if (n.climb) continue;
            if (!controls.isEmpty() ? controls.stream().anyMatch(c -> reaches(blocks, getter, n.eye(), c, null))
                    : seats.stream().anyMatch(c -> Math.abs(c.getX() - n.cell.getX()) + Math.abs(c.getZ() - n.cell.getZ()) <= 1
                    && Math.abs(c.getY() - n.cell.getY()) <= 1)) helm.add(n);
        }

        if (!helm.isEmpty()) {
            // The crew walks from the helm and back again: only places both ways count as in their reach.
            Set<Node> from = walk(blocks, getter, aboard, helm, false), back = walk(blocks, getter, aboard, helm, true);
            Set<Node> crew = new HashSet<>(from);
            crew.retainAll(back);
            // Grouped by what keeps the crew away: one line for every engine stranded the same way.
            Map<Boolean, List<String>> cut = new java.util.TreeMap<>();
            List<String> cold = new ArrayList<>(), onGround = new ArrayList<>(), high = new ArrayList<>();
            boolean freezing = ceiling >= FREEZING;
            Set<Node> about = new HashSet<>(crew);
            if (parks) {
                Set<Node> ground0 = new HashSet<>();
                for (Node n : landed.values()) if (n.ground) ground0.add(n);
                about.addAll(walk(blocks, getter, landed, ground0, false));
            }
            for (BlockPos f : sorted(fuel)) {
                // Fuel goes in by hand at the engine, or anywhere along a funnel, chute or hopper line feeding it and the
                // storage that line takes from; a funnel fed from nothing the crew reaches doesn't help.
                Set<BlockPos> points = feeds(blocks, f);
                List<Node> at = aboard.values().stream().filter(n -> points.stream().anyMatch(q -> reaches(blocks, getter, n.eye(), q, null))).toList();
                List<Node> mine = at.stream().filter(crew::contains).toList();
                String what = name(blocks.get(f));
                if (mine.isEmpty() && parks && about.stream().anyMatch(n -> points.stream().anyMatch(q -> clicks(blocks, getter, n, q, ground))))
                    onGround.add(what + " at " + xyz(f));
                else if (mine.isEmpty() && parks && landed.values().stream().anyMatch(n -> points.stream().anyMatch(q ->
                        clicks(blocks, getter, n, q, ground) || n.ground && clicks(blocks, getter, new Node(n.cell.above(STEP), n.top + STEP, false, true), q, ground))))
                    high.add(what + " at " + xyz(f));
                else if (mine.isEmpty())
                    cut.computeIfAbsent(at.isEmpty(), k -> new ArrayList<>()).add(what + " at " + xyz(f));
                else if (freezing && mine.stream().noneMatch(n -> sheltered(getter, n.head()))) cold.add(what + " at " + xyz(f));
            }
            if (!cut.isEmpty()) {
                List<String> why = new ArrayList<>();
                cut.forEach((nowhere, list) -> {
                    String it = list.size() > 1 ? "them" : "it";
                    why.add(String.join(", ", list) + ": " + (nowhere ? "there is nowhere on board to stand within reach of " + it
                            + ", in plain view" : "the places to stand by " + it + " can't be walked to from the helm (no floor, "
                            + "steps or ladder leads there)"));
                });
                faults.add("no one can get to " + String.join("; ", why) + ". So nobody can put fuel in while it travels, and it "
                        + "stops when the fuel runs out. Put whatever burns fuel where the crew walks: in or beside the cabin, or "
                        + "along a railed walkway, steps or ladder from it, within 4.5 blocks of where they stand with nothing in "
                        + "between (or feed it with a funnel or chute from a hold they can reach)");
            }
            if (!onGround.isEmpty())
                notes.add("its " + String.join(", ", onGround) + " " + (onGround.size() > 1 ? "are" : "is") + " fuelled while "
                        + "it stands on the ground, from beside it or through its doors and hatches: an engine's or burner's slot takes a "
                        + "whole stack, and a stack of Coal Blocks runs it for hours; a Solid Fuel Thruster holds one item (tell the player to "
                        + "fill each one before setting off)");
            if (!high.isEmpty())
                notes.add("its " + String.join(", ", high) + " " + (high.size() > 1 ? "are" : "is") + " fuelled while it stands on the "
                        + "ground, but too high to reach from there: tell the player to stand on a block or two beside it (or on its "
                        + "roof); steps or a ladder up to it would be better");
            if (!cold.isEmpty())
                notes.add(open ? "fuelling " + String.join(", ", cold) + " is out on the open deck the player chose (asked for, or built that way), which "
                        + "freezes from y " + FREEZING + ": Windproof Lining on every armour piece keeps whoever fuels it warm"
                        : "fuelling " + String.join(", ", cold) + " means standing out in the open air, and at the heights it "
                        + "climbs (from y " + FREEZING + ") that freezes a player in under a minute: better reached from inside a "
                        + "closed room");

            if (lands) boarding(blocks, getter, landed, crew, helm, seats, ground, faults);

            view(blocks, getter, helm, controls, seats, faults);

            if (ceiling >= COLD) {
                double best = 0;
                for (Node n : helm) best = Math.max(best, enclosure(getter, n.head()));
                for (BlockPos s : seats) if (helm.stream().anyMatch(n -> n.cell.distManhattan(s) <= 2)) best = Math.max(best, enclosure(getter, s.above()));
                if (!Double.isNaN(best) && best < SHELTERED) {
                    String where = controls.isEmpty() ? "its seat" : controls.stream().limit(3).map(c -> name(blocks.get(c)) + " at " + xyz(c))
                            .reduce((a, b) -> a + ", " + b).orElse("");
                    String fix = "Close a cabin around the helm: walls, a roof and a door or hatch that shuts (glass and glass panes "
                            + "count), within 4 blocks of the pilot on every side, so whoever flies it stays warm";
                    if (freezing && open)
                        // The player chose an open ship: their call, and what keeps them warm in it is their armour.
                        notes.add(String.format(Locale.ROOT, "it climbs to about y %.0f, and above y %d the open wind freezes a "
                                + "player in under a minute; the player chose it open (asked for it, or built it that way), so whoever works %s stands in that "
                                + "wind: tell them to sew Windproof Lining onto every piece of their armour at a Sewing Table (it "
                                + "takes away most of the wind's chill) before flying it high, or to close a cabin around the helm",
                                ceiling, FREEZING, where));
                    else if (freezing)
                        faults.add(String.format(Locale.ROOT, "it climbs to about y %.0f, and above y %d the open wind freezes a player in "
                                + "under a minute (the cold starts at y %d), but whoever works %s stands in the open air. %s (or, "
                                + "if the player asked for an open ship, set open_by_request)",
                                ceiling, FREEZING, COLD, where, fix));
                    else
                        notes.add(String.format(Locale.ROOT, "it climbs to about y %.0f, where the open wind chills a player who stays "
                                + "out in it; whoever works %s stands in the open air there. %s", ceiling, where, fix));
                }
            }
        }

        for (BlockPos a : assemblers) {
            boolean used = landed.values().stream().anyMatch(n -> clicks(blocks, getter, n, a, ground));
            if (!used)
                faults.add("no one can use the Physics Assembler at " + xyz(a) + ": it is shut in by blocks on every side a player "
                        + "could reach it from (to assemble or put the ship down, they hold right-click on it and push its lever over), "
                        + "so set it where it stays open to a floor the crew stands on, such as into the cabin floor or the deck");
        }
    }

    /** Every place on the build itself where a player can stand, or hold a ladder. */
    static Map<BlockPos, Node> standing(Map<BlockPos, BlockState> blocks, BlockGetter getter) {
        Map<BlockPos, Node> aboard = new HashMap<>();
        for (Map.Entry<BlockPos, BlockState> e : blocks.entrySet()) {
            BlockPos p = e.getKey();
            if (climbs(e.getValue())) aboard.put(p, new Node(p, p.getY(), true, false));
            BlockPos cell = p.above();
            if (aboard.containsKey(cell)) continue;
            Double top = VehicleCheck.footing(blocks, getter, Vec3.atBottomCenterOf(cell).add(0, 0.25, 0));
            // A slab or the low side of a slope: they stand on the highest of it under their feet.
            if (top == null && under(getter, p, e.getValue()) >= 0.4) top = p.getY() + Math.min(1, under(getter, p, e.getValue()));
            if (top == null || top < cell.getY() - 0.6 || top > cell.getY() + 0.25) continue;
            if (!free(blocks, getter, cell, top, top + HEIGHT)) {
                top = Math.max(top, p.getY() + Math.min(1, under(getter, p, e.getValue())));
                if (!free(blocks, getter, cell, top, top + HEIGHT)) continue;
            }
            aboard.put(cell, new Node(cell, top, false, false));
        }
        return aboard;
    }

    /** Can a player climb aboard from the ground the vehicle has landed on, and walk to the helm? */
    private static void boarding(Map<BlockPos, BlockState> blocks, BlockGetter getter, Map<BlockPos, Node> landed, Set<Node> crew,
                                 Set<Node> helm, List<BlockPos> seats, double groundY, List<String> faults) {
        Set<Node> start = new HashSet<>();
        // They come from outside it: a gap in the frame that the ground happens to show through is no place to start.
        var around = landed.values().stream().filter(Node::ground).mapToInt(n -> n.cell.getX()).summaryStatistics();
        for (Node n : landed.values()) if (n.ground && (n.cell.getX() == around.getMin() || n.cell.getX() == around.getMax())) start.add(n);
        Set<Node> reached = walk(blocks, getter, landed, start, false);
        Set<BlockPos> tight = DoorCheck.tight(blocks, getter);
        List<BlockPos> helmSeats = seats.stream().filter(s -> helm.stream().anyMatch(n -> n.cell.distManhattan(s) <= 2)).toList();
        // On a hood or a cargo bed they are aboard, and may even reach a lever, but shut out of the seat by a flap.
        // A seat glimpsed past the edge of such a flap is no way in either, so it counts as a full block here.
        Map<BlockPos, BlockState> flaps = new HashMap<>(blocks);
        tight.forEach(p -> flaps.put(p, Blocks.STONE.defaultBlockState()));
        Predicate<Node> sits = n -> !tight.contains(n.cell) && !tight.contains(n.cell.above())
                && helmSeats.stream().anyMatch(s -> clicks(flaps, new Cells(flaps), n, s, groundY));
        if (crew.stream().anyMatch(n -> reached.contains(n) && (tight.isEmpty() || helmSeats.isEmpty() || sits.test(n)))) return;
        // A seat takes whoever clicks it: one at the helm in reach of the ground, or of a ladder or step up to it, is the
        // way in, over the side of an open cockpit or through a car's door.
        // Only a door someone fits through counts as open for that: reaching in past the flap of a trapdoor is no way in.
        if (reached.stream().anyMatch(sits)) return;
        // Shutters up on a cabin are not to blame: only what they get to from outside.
        List<BlockPos> met = tight.stream().filter(p -> reached.stream().anyMatch(n -> n.cell.distManhattan(p) <= 2)).sorted().toList();
        Set<BlockPos> locked = DoorCheck.locked(blocks, getter);
        BlockPos shut = met.stream().filter(locked::contains).findFirst().orElse(null);
        if (shut != null) {
            faults.add("once it has landed no one can climb aboard: no one can open the " + name(blocks.get(shut)) + " at " + xyz(shut)
                    + ": " + DoorCheck.UNLOCK);
            return;
        }
        if (!met.isEmpty()) {
            String doors = met.stream().limit(4).map(p -> name(blocks.get(p)) + " at " + xyz(p)).reduce((a, b) -> a + ", " + b).orElse("");
            faults.add("once it has landed no one can climb aboard: a player is 1.8 high and 0.6 wide, and doesn't fit through the "
                    + doors + " (a trapdoor in a wall stands across the way when open, and lies across it when shut). Make the way in "
                    + "a door two high, a Fence Gate with nothing above it, or a gap two high left open, with steps or a ladder up to it");
            return;
        }
        // The lowest place the crew can step out from: a spot with open air beside it.
        Node low = null;
        for (Node n : crew) {
            if (n.climb) continue;
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos out = n.cell.relative(d);
                if (landed.containsKey(out) && !landed.get(out).ground) continue;
                if (!free(blocks, getter, out, n.top, n.top + HEIGHT)) continue;
                if (low == null || n.top < low.top) low = n;
            }
        }
        if (low == null) {
            faults.add("once it has landed no one can climb aboard: nothing leads in from the ground to where the crew stands. "
                    + "Give it a door at the side with steps or a ladder down to the ground");
            return;
        }
        BlockState at = blocks.get(low.cell);
        String way = at != null && at.getBlock() instanceof DoorBlock ? "the " + name(at) + " at " + xyz(low.cell)
                : "the opening at " + xyz(low.cell);
        faults.add(String.format(Locale.ROOT, "once it has landed no one can climb aboard: the lowest way in, %s, is %.1f blocks above "
                + "the ground it rests on (its lowest blocks stand on it), and a player only jumps %.2f. Give it a ladder or steps "
                + "outside the door down to the ground, or lower the door to the floor of a lower deck", way, low.top - groundY, JUMP));
    }

    /**
     * Every place a player gets to from {@code start} (or, {@code back}, every place they get to {@code start} from):
     * stepping and jumping up to 1.25 between neighbouring places with room to pass, dropping up to 3.5, and climbing.
     */
    static Set<Node> walk(Map<BlockPos, BlockState> blocks, BlockGetter getter, Map<BlockPos, Node> nodes, Set<Node> start,
                                  boolean back) {
        return steps(blocks, getter, nodes, start, back).keySet();
    }

    /** As {@link #walk}, with how many moves each place takes. */
    static Map<Node, Integer> steps(Map<BlockPos, BlockState> blocks, BlockGetter getter, Map<BlockPos, Node> nodes, Set<Node> start,
                                    boolean back) {
        Map<Node, Integer> seen = new HashMap<>();
        for (Node n : start) seen.put(n, 0);
        ArrayDeque<Node> todo = new ArrayDeque<>(start);
        while (!todo.isEmpty()) {
            Node a = todo.poll();
            for (Node b : near(nodes, a)) {
                if (seen.containsKey(b)) continue;
                if (back ? !step(blocks, getter, b, a) : !step(blocks, getter, a, b)) continue;
                seen.put(b, seen.get(a) + 1);
                todo.add(b);
            }
        }
        return seen;
    }

    private static List<Node> near(Map<BlockPos, Node> nodes, Node a) {
        List<Node> out = new ArrayList<>();
        for (int dy = -4; dy <= 2; dy++) {
            for (Direction d : Direction.Plane.HORIZONTAL) {
                Node n = nodes.get(a.cell.relative(d).above(dy));
                if (n != null) out.add(n);
            }
            if (dy != 0) {
                Node n = nodes.get(a.cell.above(dy));
                if (n != null) out.add(n);
            }
            // Off a ladder's top a player jumps round the corner of what it leans on.
            if (a.climb && dy >= 0)
                for (Direction d : Direction.Plane.HORIZONTAL) {
                    Node n = nodes.get(a.cell.relative(d).relative(d.getClockWise()).above(dy));
                    if (n != null && !n.climb) out.add(n);
                }
        }
        return out;
    }

    /** One move from {@code a} to {@code b}, a neighbouring place. */
    private static boolean step(Map<BlockPos, BlockState> blocks, BlockGetter getter, Node a, Node b) {
        boolean beside = a.cell.getX() != b.cell.getX() || a.cell.getZ() != b.cell.getZ();
        if (!beside) {
            // Up or down one column: only on a ladder, or off its top onto a floor.
            return (a.climb || b.climb) && Math.abs(a.cell.getY() - b.cell.getY()) <= 1;
        }
        double rise = b.top - a.top;
        if (a.cell.getX() != b.cell.getX() && a.cell.getZ() != b.cell.getZ()) {
            double y = Math.max(a.top + 1, b.top);
            return rise <= JUMP + 1 && free(blocks, getter, a.cell.above(), y, y + HEIGHT)
                    && (free(blocks, getter, new BlockPos(a.cell.getX(), b.cell.getY(), b.cell.getZ()), y, y + HEIGHT)
                    || free(blocks, getter, new BlockPos(b.cell.getX(), b.cell.getY(), a.cell.getZ()), y, y + HEIGHT));
        }
        double hi = Math.max(a.top, b.top);
        if (a.climb || b.climb) return rise <= JUMP + 1 && rise >= -DROP && DoorCheck.passes(blocks, getter, a.cell, b.cell, hi);
        if (rise > JUMP || rise < -DROP) return false;
        // Room to rise in its own column, to pass over into the next and to come down in that (not through a roof), and
        // through any door on the way.
        return free(blocks, getter, a.cell, a.top, hi + HEIGHT) && free(blocks, getter, b.cell, b.top, hi + HEIGHT)
                && DoorCheck.passes(blocks, getter, a.cell, b.cell, hi);
    }

    /** How high the block's shape comes under a player standing in the middle of it. */
    private static double under(BlockGetter getter, BlockPos p, BlockState s) {
        double high = 0;
        for (AABB box : s.getCollisionShape(getter, p).toAabbs())
            if (box.maxX > 0.2 && box.minX < 0.8 && box.maxZ > 0.2 && box.minZ < 0.8) high = Math.max(high, box.maxY);
        return high;
    }

    /**
     * Room for a player's body in {@code cell} from y0 to y1, whatever doors, trapdoors, gates and ladders stand there:
     * {@link DoorCheck#passes} says whether they let anyone through.
     */
    static boolean free(Map<BlockPos, BlockState> blocks, BlockGetter getter, BlockPos cell, double y0, double y1) {
        AABB body = new AABB(cell.getX() + 0.2, y0 + 0.01, cell.getZ() + 0.2, cell.getX() + 0.8, y1, cell.getZ() + 0.8);
        for (BlockPos q : BlockPos.betweenClosed(BlockPos.containing(body.minX, body.minY, body.minZ),
                BlockPos.containing(body.maxX, body.maxY, body.maxZ))) {
            BlockState s = blocks.get(q);
            if (s == null || passable(s)) continue;
            VoxelShape shape = s.getCollisionShape(getter, q);
            if (!shape.isEmpty() && shape.move(q.getX(), q.getY(), q.getZ()).toAabbs().stream().anyMatch(b -> b.intersects(body)))
                return false;
        }
        return true;
    }

    private static boolean passable(BlockState s) {
        return DoorCheck.opens(s) || climbs(s);
    }

    /** A ladder or the like; a Copycat Ladder climbs as one whatever it wears. */
    static boolean climbs(BlockState s) {
        return s.is(BlockTags.CLIMBABLE) || id(s).endsWith("_ladder");
    }

    /** Whether a player about the parked vehicle at {@code n} can click {@code target}, standing or crouched, its doors and hatches open. */
    static boolean clicks(Map<BlockPos, BlockState> blocks, BlockGetter getter, Node n, BlockPos target, double groundY) {
        for (double down : new double[] {0, CROUCH})
            for (double dx = -0.3; dx <= 0.31; dx += 0.3)
                for (double dz = -0.3; dz <= 0.31; dz += 0.3)
                    if (reaches(blocks, getter, n.eye().add(dx, -down, dz), target, groundY, true)) return true;
        return false;
    }

    /** How much lower a crouching player's eyes are. */
    private static final double CROUCH = 0.35;
    /** How high a player piles blocks beside a parked vehicle to reach an engine. */
    private static final int STEP = 2;

    /**
     * Whether a player with eyes at {@code eye} can click {@code target}: some point of it within 4.5 blocks with
     * nothing in the way. With {@code groundY}, the vehicle has landed and the ground below that height blocks the view.
     */
    private static boolean reaches(Map<BlockPos, BlockState> blocks, BlockGetter getter, Vec3 eye, BlockPos target, Double groundY) {
        return reaches(blocks, getter, eye, target, groundY, false);
    }

    /** As above; {@code open} looks through doors, trapdoors and gates, which the player opens first. */
    private static boolean reaches(Map<BlockPos, BlockState> blocks, BlockGetter getter, Vec3 eye, BlockPos target, Double groundY,
                                   boolean open) {
        if (new AABB(target).distanceToSqr(eye) > REACH * REACH) return false;
        BlockState t = blocks.get(target);
        VoxelShape shape = t == null ? null : t.getShape(getter, target);
        List<AABB> boxes = shape == null || shape.isEmpty() ? List.of(new AABB(target)) : shape.move(target.getX(), target.getY(), target.getZ()).toAabbs();
        for (AABB box : boxes) {
            AABB in = box.deflate(0.02);
            Vec3 c = in.getCenter();
            for (Vec3 pt : new Vec3[] {c, new Vec3(in.minX, c.y, c.z), new Vec3(in.maxX, c.y, c.z), new Vec3(c.x, in.minY, c.z),
                    new Vec3(c.x, in.maxY, c.z), new Vec3(c.x, c.y, in.minZ), new Vec3(c.x, c.y, in.maxZ)}) {
                if (pt.distanceToSqr(eye) > REACH * REACH) continue;
                if (groundY != null && Math.min(pt.y, eye.y) < groundY) continue;
                if (clear(blocks, getter, eye, pt, target, open)) return true;
            }
        }
        return false;
    }

    private static boolean clear(Map<BlockPos, BlockState> blocks, BlockGetter getter, Vec3 from, Vec3 to, BlockPos target,
                                 boolean open) {
        for (BlockPos q : BlockPos.betweenClosed(BlockPos.containing(Math.min(from.x, to.x), Math.min(from.y, to.y), Math.min(from.z, to.z)),
                BlockPos.containing(Math.max(from.x, to.x), Math.max(from.y, to.y), Math.max(from.z, to.z)))) {
            if (q.equals(target)) continue;
            BlockState s = blocks.get(q);
            if (s == null || open && passable(s)) continue;
            VoxelShape shape = s.getShape(getter, q);
            if (shape.isEmpty()) continue;
            for (AABB b : shape.move(q.getX(), q.getY(), q.getZ()).toAabbs())
                if (!b.contains(from) && b.clip(from, to).isPresent()) return false;
        }
        return true;
    }

    /** Blocks a player puts fuel in by hand. */
    private static boolean fuelled(String id) {
        return id.startsWith("simulated:") && id.endsWith("_portable_engine") || id.equals("create_high_seas:boat_engine")
                || id.equals("create:blaze_burner") || id.equals("createpropulsion:solid_burner")
                || id.equals("createpropulsion:solid_fuel_thruster");
    }

    /**
     * Where fuel can be put in for the engine at {@code p}: the engine itself, and the funnels, chutes and hoppers feeding
     * it, followed back through each other to the storage, belts and depots they take from (up to 24 blocks).
     */
    private static Set<BlockPos> feeds(Map<BlockPos, BlockState> blocks, BlockPos p) {
        Set<BlockPos> out = new LinkedHashSet<>();
        out.add(p);
        // A Blaze Burner is fed by hand (or an arm): a hopper or funnel over it hands it nothing.
        if (id(blocks.get(p)).equals("create:blaze_burner")) return out;
        ArrayDeque<BlockPos> todo = new ArrayDeque<>();
        if (FuelCheck.isSolidThruster(blocks.get(p))) {
            // It takes from a container at its intake by itself, and from nothing on its other sides.
            BlockPos in = FuelCheck.intake(p, blocks.get(p));
            BlockState s = blocks.get(in);
            if (FuelCheck.isStore(s)) out.add(in);
            else if (FuelCheck.isFeeder(s)) {
                out.add(in);
                todo.add(in);
            }
        } else todo.add(p);
        while (!todo.isEmpty() && out.size() < 25) {
            BlockPos a = todo.poll();
            boolean line = a.equals(p) || isFeedLine(id(blocks.get(a)));
            if (!line) continue;
            for (Direction d : Direction.values()) {
                BlockPos q = a.relative(d);
                BlockState s = blocks.get(q);
                if (s == null || out.contains(q)) continue;
                String id = id(s);
                if (isFeedLine(id) || !a.equals(p) && java.util.stream.Stream.of("barrel", "chest", "vault", "crate", "shulker_box", "belt", "depot").anyMatch(id::contains)) {
                    out.add(q);
                    todo.add(q);
                }
            }
        }
        return out;
    }

    private static boolean isFeedLine(String id) {
        return id.contains("funnel") || id.contains("chute") || id.endsWith(":hopper");
    }

    // ---------- the view ahead ----------

    /** Where the pilot's eyes are and how that place reads in a report. */
    private record Eye(Vec3 at, String where) {
    }

    /** What one place at the helm sees ahead: lines out in the build and through its shell alone, and what stops the rest. */
    private record Sight(Eye eye, Vec3 ahead, int open, int shell, Map<BlockPos, Integer> blockers) {
    }

    /** The middle of the view ahead, where a spinning propeller is judged: degrees either side, down and up. */
    private static final int MID_SIDE = 12, MID_DOWN = 10, MID_UP = 4;

    /**
     * Whether whoever steers can see where they are going. From each place at the helm, and each seat beside it (eyes
     * about 1.43 above the seat block: Create seats a player with their feet 0.19 under it), lines of sight fan out ahead toward the controls they work (the Steering Wheel when
     * there is one): 35 degrees either side, 15 down to 10 up. Glass, panes and ice let sight through; anything else stops
     * it. The same lines are cast again through the vehicle's shell alone (full blocks, glass, stairs, slabs, fences,
     * walls, doors and trapdoors) for the view its windows and openings give, and whatever stops a line the shell leaves
     * open (a control, link, machine or fitting) is blocking the view. The pilot takes the best place at the helm: from
     * there, more than a quarter of the view out lost, or no view out ahead at all, is a fault. A propeller's blades are
     * looked past there (at rest they stand anywhere) and judged spinning instead: one that sweeps across more than a
     * quarter of the middle of the view ahead (12 degrees either side, 10 down to 4 up) hides where it goes. Measured on a
     * plane from its back seat: a five-wide disc of twelve sails level with the pilot's eyes hid about half of it, two
     * slim blades five wide at the same height under a fifth, a cross of four such blades there a third.
     */
    private static void view(Map<BlockPos, BlockState> blocks, BlockGetter getter, Set<Node> helm, List<BlockPos> controls,
                             List<BlockPos> seats, List<String> faults) {
        if (controls.isEmpty()) return;
        Map<BlockPos, BlockPos> spinning = propellers(blocks);
        List<Eye> eyes = new ArrayList<>();
        for (BlockPos s : seats)
            if (helm.stream().anyMatch(n -> n.cell.distManhattan(s) <= 2))
                eyes.add(new Eye(new Vec3(s.getX() + 0.5, s.getY() + SEATED_EYE, s.getZ() + 0.5), "sitting on the " + name(blocks.get(s))
                        + " at " + xyz(s)));
        // A seat at the helm is where the pilot flies from: a spot to stand on beyond the wheel (looking back at it, into
        // the machinery behind) is no pilot's view. With no seat there, the pilot stands.
        if (eyes.isEmpty()) for (Node n : helm) eyes.add(new Eye(n.eye(), "standing at " + xyz(n.cell)));
        // Where a propeller ahead hides the view, the pilot sits wherever it hides less than a quarter, if anywhere.
        Sight best = null;
        Blur blur = null;
        for (Eye eye : eyes) {
            Vec3 ahead = ahead(blocks, getter, eye.at, controls);
            if (ahead == null) continue;
            Sight s = sight(blocks, getter, eye, ahead, spinning.keySet());
            Blur b = blur(blocks, getter, spinning, eye.at, ahead);
            boolean hid = b != null && b.hides(), bestHid = blur != null && blur.hides();
            if (best == null || bestHid && !hid || hid == bestHid && (s.open > best.open || s.open == best.open && s.shell > best.shell)) {
                best = s;
                blur = b;
            }
        }
        if (best == null) return;
        if (best.shell == 0) {
            faults.add("whoever steers can't see where it goes: " + best.eye.where + " (the best place at the helm), every line of "
                    + "sight ahead ends at the vehicle's own walls, roof or floor. Put windows (glass or panes) or an opening in "
                    + "the wall ahead of the helm, at the pilot's eye height (about 1.6 above the floor they stand on)");
            return;
        }
        if (blur != null && blur.hides())
            faults.add(String.format(Locale.ROOT, "the propeller hides the way ahead: spinning, the blades on the %s at %s sweep "
                    + "across %.0f%% of the middle of the pilot's view (%s, the best place at the helm; %d° either side, %d° down "
                    + "to %d° up). Keep a propeller ahead of the pilot out of the middle of the view: two slim blades with open sky "
                    + "between them rather than a full disc (from the book's biplane's back seat two blades five wide cross about "
                    + "a sixth of it, a five-wide disc half), a smaller one, or the pilot's seat farther back from it", name(blocks.get(blur.bearing)),
                    xyz(blur.bearing), blur.percent, best.eye.where, MID_SIDE, MID_DOWN, MID_UP));
        int lost = best.shell - best.open;
        if (lost * 4 <= best.shell) return;
        List<String> what = best.blockers.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(5)
                .map(e -> name(blocks.get(e.getKey())) + " at " + xyz(e.getKey())).toList();
        int more = best.blockers.size() - what.size();
        faults.add(String.format(Locale.ROOT, "the pilot can't see out ahead: %s (the best place at the helm), %d%% of the view out "
                + "through the windows and openings ahead is blocked by %s%s. Set controls, links, levers and anything else at "
                + "the window on a dashboard below the window sill (under the pilot's eye height) or on the wall beside the "
                + "window, and keep the glass in front of the pilot clear", best.eye.where, Math.round(100.0 * lost / best.shell),
                String.join(", ", what), more > 0 ? " and " + more + " more" : ""));
    }

    /** Level, from the eye toward what the pilot steers with: the nearest Steering Wheel in reach, else the controls in reach. */
    private static Vec3 ahead(Map<BlockPos, BlockState> blocks, BlockGetter getter, Vec3 eye, List<BlockPos> controls) {
        List<BlockPos> mine = controls.stream().filter(c -> reaches(blocks, getter, eye, c, null)).toList();
        if (mine.isEmpty()) return null;
        Vec3 to = mine.stream().filter(c -> id(blocks.get(c)).equals("simulated:steering_wheel")).map(Vec3::atCenterOf)
                .min(java.util.Comparator.comparingDouble(c -> c.distanceToSqr(eye))).orElse(null);
        if (to == null) {
            double x = 0, z = 0;
            for (BlockPos c : mine) {
                x += c.getX() + 0.5;
                z += c.getZ() + 0.5;
            }
            to = new Vec3(x / mine.size(), eye.y, z / mine.size());
        }
        Vec3 f = new Vec3(to.x - eye.x, 0, to.z - eye.z);
        return f.length() < 0.3 ? null : f.normalize();
    }

    private static Sight sight(Map<BlockPos, BlockState> blocks, BlockGetter getter, Eye eye, Vec3 ahead, Set<BlockPos> spinning) {
        int open = 0, shell = 0;
        Map<BlockPos, Integer> blockers = new HashMap<>();
        for (int yaw = -35; yaw <= 35; yaw += 5)
            for (int pitch = -15; pitch <= 10; pitch += 5) {
                Vec3 to = eye.at.add(line(ahead, yaw, pitch).scale(SIGHT));
                BlockPos all = sightStop(blocks, getter, eye.at, to, false, spinning);
                if (all == null) open++;
                if (sightStop(blocks, getter, eye.at, to, true, spinning) != null) continue;
                shell++;
                if (all != null) blockers.merge(all, 1, Integer::sum);
            }
        return new Sight(eye, ahead, open, shell, blockers);
    }

    /** The way {@code yaw} degrees to the right of level {@code ahead} and {@code pitch} up. */
    private static Vec3 line(Vec3 ahead, double yaw, double pitch) {
        double y = Math.toRadians(yaw), p = Math.toRadians(pitch);
        double x = ahead.x * Math.cos(y) - ahead.z * Math.sin(y), z = ahead.x * Math.sin(y) + ahead.z * Math.cos(y);
        return new Vec3(x * Math.cos(p), Math.sin(p), z * Math.cos(p));
    }

    /**
     * The first block that stops sight from {@code from} to {@code to}, or null; {@code shell} looks past all but the shell.
     * The cells in {@code skip} (a propeller's, judged spinning) are looked past.
     */
    private static BlockPos sightStop(Map<BlockPos, BlockState> blocks, BlockGetter getter, Vec3 from, Vec3 to, boolean shell,
                                      Set<BlockPos> skip) {
        return BlockGetter.traverseBlocks(from, to, null, (ctx, pos) -> {
            BlockState s = blocks.get(pos);
            if (s == null || skip.contains(pos) || seeThrough(BlockData.look(pos, s)) || helmPart(s) || shell && !shell(getter, pos, s)) return null;
            VoxelShape shape = s.getShape(getter, pos);
            if (shape.isEmpty() || shape.move(pos.getX(), pos.getY(), pos.getZ()).toAabbs().stream().anyMatch(b -> b.contains(from)))
                return null;
            return shape.clip(from, to, pos) != null ? pos.immutable() : null;
        }, ctx -> null);
    }

    /** How far along from {@code from} to {@code to} sight is first stopped by one of {@code cells}; infinity if it isn't. */
    private static double stopsAt(Map<BlockPos, BlockState> cells, BlockGetter getter, Vec3 from, Vec3 to, Set<BlockPos> skip) {
        Vec3 hit = BlockGetter.traverseBlocks(from, to, null, (ctx, pos) -> {
            BlockState s = cells.get(pos);
            if (s == null || skip.contains(pos) || seeThrough(BlockData.look(pos, s)) || helmPart(s)) return null;
            VoxelShape shape = s.getShape(getter, pos);
            if (shape.isEmpty() || shape.move(pos.getX(), pos.getY(), pos.getZ()).toAabbs().stream().anyMatch(b -> b.contains(from)))
                return null;
            var r = shape.clip(from, to, pos);
            return r != null ? r.getLocation() : null;
        }, ctx -> null);
        return hit == null ? Double.POSITIVE_INFINITY : hit.distanceTo(from);
    }

    /** Every cell that turns on a Propeller Bearing (its hub and sails), with the bearing it turns on. */
    private static Map<BlockPos, BlockPos> propellers(Map<BlockPos, BlockState> blocks) {
        Map<BlockPos, BlockPos> out = new HashMap<>();
        blocks.forEach((p, s) -> {
            String id = id(s);
            if (!id.equals("aeronautics:propeller_bearing") && !id.equals("aeronautics:gyroscopic_propeller_bearing")
                    || !s.hasProperty(BlockStateProperties.FACING)) return;
            for (BlockPos q : VehicleCheck.propeller(blocks, p, s.getValue(BlockStateProperties.FACING))) out.putIfAbsent(q, p);
        });
        return out;
    }

    /** How much of the middle of the view ahead a propeller hides, spinning. */
    private record Blur(BlockPos bearing, double percent) {
        /** More than a quarter is a fault. */
        boolean hides() {
            return percent > 25;
        }
    }

    /**
     * The propeller that hides the most of the middle of the view ahead from {@code eye}, spinning, or null when none
     * turns there: lines 2 degrees apart across it, each cast past the blades at 24 places round their turn, and the
     * share of them the blades meet before anything else.
     */
    private static Blur blur(Map<BlockPos, BlockState> blocks, BlockGetter getter, Map<BlockPos, BlockPos> spinning, Vec3 eye,
                             Vec3 ahead) {
        if (spinning.isEmpty()) return null;
        Map<BlockPos, Map<BlockPos, BlockState>> props = new HashMap<>();
        spinning.forEach((q, b) -> props.computeIfAbsent(b, k -> new HashMap<>()).put(q, blocks.get(q)));
        List<Vec3> ends = new ArrayList<>();
        List<Double> still = new ArrayList<>();
        for (int yaw = -MID_SIDE; yaw <= MID_SIDE; yaw += 2)
            for (int pitch = -MID_DOWN; pitch <= MID_UP; pitch += 2) {
                Vec3 to = eye.add(line(ahead, yaw, pitch).scale(SIGHT));
                ends.add(to);
                still.add(stopsAt(blocks, getter, eye, to, spinning.keySet()));
            }
        Blur worst = null;
        for (Map.Entry<BlockPos, Map<BlockPos, BlockState>> e : props.entrySet()) {
            Direction.Axis axis = blocks.get(e.getKey()).getValue(BlockStateProperties.FACING).getAxis();
            Vec3 c = Vec3.atCenterOf(e.getKey());
            int lines = 0, hidden = 0;
            for (int i = 0; i < ends.size(); i++)
                for (int k = 0; k < 24; k++) {
                    double th = Math.toRadians(15 * k + 7);
                    lines++;
                    if (stopsAt(e.getValue(), getter, turn(eye, c, axis, -th), turn(ends.get(i), c, axis, -th), Set.of()) < still.get(i))
                        hidden++;
                }
            Blur b = new Blur(e.getKey(), 100.0 * hidden / lines);
            if (worst == null || b.percent > worst.percent) worst = b;
        }
        return worst;
    }

    /** {@code p} turned by {@code th} radians about the line through {@code c} along {@code axis}. */
    private static Vec3 turn(Vec3 p, Vec3 c, Direction.Axis axis, double th) {
        double cs = Math.cos(th), sn = Math.sin(th);
        Vec3 r = p.subtract(c);
        return c.add(switch (axis) {
            case X -> new Vec3(r.x, r.y * cs - r.z * sn, r.y * sn + r.z * cs);
            case Y -> new Vec3(r.x * cs + r.z * sn, r.y, -r.x * sn + r.z * cs);
            case Z -> new Vec3(r.x * cs - r.y * sn, r.x * sn + r.y * cs, r.z);
        });
    }

    /** What the pilot holds or leans on in front of them: they look over a wheel, a console or a lectern, not into it. */
    private static boolean helmPart(BlockState s) {
        String id = id(s);
        return id.equals("simulated:steering_wheel") || id.equals("aeroworks:control_stand") || id.equals("create:lectern_controller");
    }

    private static boolean seeThrough(BlockState s) {
        return s.getBlock() instanceof HalfTransparentBlock || s.getBlock() instanceof IronBarsBlock
                || s.is(Tags.Blocks.GLASS_BLOCKS) || s.is(Tags.Blocks.GLASS_PANES);
    }

    /** What a vehicle is built of, as against what is fitted into it: controls, links, machines, lamps and the like. */
    private static boolean shell(BlockGetter getter, BlockPos p, BlockState s) {
        if (BlockData.copycat(s)) return true;
        if (s.hasBlockEntity() || VehicleCheck.isControl(id(s))) return false;
        Block b = s.getBlock();
        return seeThrough(s) || s.isCollisionShapeFullBlock(getter, p) || b instanceof StairBlock || b instanceof SlabBlock
                || b instanceof WallBlock || b instanceof FenceBlock || b instanceof FenceGateBlock || b instanceof DoorBlock
                || b instanceof TrapDoorBlock;
    }

    // ---------- warmth ----------

    private static Method enclosure;

    /** Cold Sweat Altitude's enclosure (0 open to 1 shut in) around {@code head}, or NaN when the mod isn't there. */
    private static double enclosure(BlockGetter getter, BlockPos head) {
        try {
            if (enclosure == null) {
                Method m = Class.forName("net.sprocketgames.coldsweataltitude.shelter.ShelterManager")
                        .getDeclaredMethod("enclosure", BlockGetter.class, BlockPos.class, int.class);
                m.setAccessible(true);
                enclosure = m;
            }
            return (double) enclosure.invoke(null, getter, head, SHELTER_RADIUS);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            return Double.NaN;
        }
    }

    private static boolean sheltered(BlockGetter getter, BlockPos head) {
        double e = enclosure(getter, head);
        return Double.isNaN(e) || e >= SHELTERED;
    }

    /** Bottom to top, then along x and z, so a report reads the same each time. */
    private static List<BlockPos> sorted(java.util.Collection<BlockPos> ps) {
        return ps.stream().sorted(java.util.Comparator.<BlockPos>comparingInt(q -> q.getY()).thenComparingInt(q -> q.getX())
                .thenComparingInt(q -> q.getZ())).toList();
    }

    private static String name(BlockState s) {
        return dev.creategalore.bridge.DiagonalJoins.plain(s.getBlock()).getName().getString();
    }

    private static String id(BlockState s) {
        return BuiltInRegistries.BLOCK.getKey(s.getBlock()).toString();
    }

    private static String xyz(BlockPos p) {
        return p.getX() + "," + p.getY() + "," + p.getZ();
    }
}
