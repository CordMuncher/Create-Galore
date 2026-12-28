package dev.creategalore.bridge.guideai;

import dev.creategalore.bridge.mixin.TrapDoorTypeAccessor;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DiodeBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.LightningRodBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.phys.AABB;

/**
 * The doors, trapdoors and gates of a vehicle: whether a player fits through them, open or shut, by the shapes the game
 * gives them, and whether a control beside them opens and shuts them by accident. A trapdoor set in a wall is no door:
 * open it stands across the way, shut it lies across it (in the top half) or on the sill (in the bottom half, which does
 * let a player over it when the cell above is free). All of them follow any redstone signal that reaches them, and iron
 * ones follow nothing else: with no button, plate or lever to work it, an iron door stays as it was built.
 */
final class DoorCheck {
    /** Half a player's width, with the slack the crew's walk leaves everywhere, and how high they stand. */
    private static final double HALF = 0.3, HEIGHT = 1.8;
    /** How high a player steps without jumping. */
    private static final double STEP = 0.6;

    private DoorCheck() {
    }

    /** A block a player opens and shuts to pass. */
    static boolean opens(BlockState s) {
        return s.getBlock() instanceof DoorBlock || s.getBlock() instanceof TrapDoorBlock || s.getBlock() instanceof FenceGateBlock;
    }

    /** Whether a hand opens it: iron doors and trapdoors, and what mods make like them, only follow redstone. */
    static boolean byHand(BlockState s) {
        if (s.getBlock() instanceof DoorBlock d) return d.type().canOpenByHand();
        return !(s.getBlock() instanceof TrapDoorBlock t) || ((TrapDoorTypeAccessor) t).create_galore_bridge$type().canOpenByHand();
    }

    /** Whether the door, trapdoor or gate at {@code p} can be opened and shut: by hand, or by a signal that reaches either half of it. */
    static boolean works(Map<BlockPos, BlockState> blocks, BlockGetter getter, BlockPos p) {
        BlockState s = blocks.get(p);
        if (byHand(s) || worked(blocks, getter, p)) return true;
        if (!(s.getBlock() instanceof DoorBlock)) return false;
        BlockPos half = s.getValue(DoorBlock.HALF) == DoubleBlockHalf.UPPER ? p.below() : p.above();
        return blocks.containsKey(half) && worked(blocks, getter, half);
    }

    /** Whether something a crew can use sends a signal there: a Lightning Rod does so only when it is struck. */
    private static boolean worked(Map<BlockPos, BlockState> blocks, BlockGetter getter, BlockPos p) {
        return sources(blocks, getter, p).stream().anyMatch(q -> !(blocks.get(q).getBlock() instanceof LightningRodBlock));
    }

    /** The doors and trapdoors shut for good: iron, with nothing on board to work them. */
    static Set<BlockPos> locked(Map<BlockPos, BlockState> blocks, BlockGetter getter) {
        Set<BlockPos> out = new TreeSet<>();
        blocks.forEach((p, s) -> {
            if (opens(s) && !s.getValue(BlockStateProperties.OPEN) && !works(blocks, getter, p)) out.add(p);
        });
        return out;
    }

    /** What to do about a door that is {@link #locked}. */
    static final String UNLOCK = "iron only opens to redstone, and nothing on board works it. Use one a hand opens from both "
            + "sides (copper, wood, locometal), or put a button beside it on each side";

    /**
     * Whether a player on the ladder under the hatch at {@code p} can't get out over its rim. The ladder ends at the hatch's
     * own cell, and an open trapdoor carries it on only when it faces the way the ladder does.
     */
    static boolean stuck(Map<BlockPos, BlockState> blocks, BlockGetter getter, BlockPos p) {
        BlockState s = blocks.get(p), below = blocks.get(p.below());
        if (!(s.getBlock() instanceof TrapDoorBlock) || below == null || !PlayerCheck.climbs(below)) return false;
        if (below.getBlock() instanceof LadderBlock && below.getValue(LadderBlock.FACING) == s.getValue(TrapDoorBlock.FACING)) return false;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockPos q = p.relative(d);
            BlockState t = blocks.get(q);
            if (t == null || opens(t) || t.getCollisionShape(getter, q).max(Direction.Axis.Y) <= 0.2) return false;
        }
        return true;
    }

    /**
     * Whether a player at height {@code y} gets from the middle of one cell to the middle of the next past the doors,
     * trapdoors and gates in the two, each open or shut as suits them, or stepping over a trapdoor shut on the sill.
     */
    static boolean passes(Map<BlockPos, BlockState> blocks, BlockGetter getter, BlockPos a, BlockPos b, double y) {
        Set<Double> levels = new TreeSet<>(List.of(y));
        for (BlockPos c : new BlockPos[] {a, b}) {
            BlockPos q = BlockPos.containing(c.getX(), y + 0.01, c.getZ());
            double sill = sill(blocks.get(q), getter, q);
            if (sill > y && sill <= y + STEP) levels.add(sill);
        }
        for (double at : levels) {
            AABB way = new AABB(Math.min(a.getX(), b.getX()) + 0.5 - HALF, at + 0.01, Math.min(a.getZ(), b.getZ()) + 0.5 - HALF,
                    Math.max(a.getX(), b.getX()) + 0.5 + HALF, at + HEIGHT, Math.max(a.getZ(), b.getZ()) + 0.5 + HALF);
            if (clear(blocks, getter, way) && (at == y || PlayerCheck.free(blocks, getter, a, at, at + HEIGHT)
                    && PlayerCheck.free(blocks, getter, b, at, at + HEIGHT))) return true;
        }
        return false;
    }

    /** The top of a trapdoor shut in the bottom half of its cell, NaN for anything else. */
    private static double sill(BlockState s, BlockGetter getter, BlockPos p) {
        if (s == null || !(s.getBlock() instanceof TrapDoorBlock) || s.getValue(TrapDoorBlock.HALF) != Half.BOTTOM) return Double.NaN;
        var shape = s.setValue(TrapDoorBlock.OPEN, false).getCollisionShape(getter, p);
        return shape.isEmpty() ? Double.NaN : p.getY() + shape.max(Direction.Axis.Y);
    }

    /** Whether each door, trapdoor and gate {@code way} crosses leaves it free in one of its two positions. */
    private static boolean clear(Map<BlockPos, BlockState> blocks, BlockGetter getter, AABB way) {
        for (BlockPos q : BlockPos.betweenClosed(BlockPos.containing(way.minX, way.minY, way.minZ), BlockPos.containing(way.maxX, way.maxY, way.maxZ))) {
            BlockState s = blocks.get(q);
            if (s == null || !opens(s)) continue;
            boolean free = false, works = works(blocks, getter, q);
            for (boolean open : new boolean[] {true, false})
                free |= (works || s.getValue(BlockStateProperties.OPEN) == open) && s.setValue(BlockStateProperties.OPEN, open).getCollisionShape(getter, q).move(q.getX(), q.getY(), q.getZ()).toAabbs()
                        .stream().noneMatch(b -> b.intersects(way));
            if (!free) return false;
        }
        return true;
    }

    /** The doors, trapdoors and gates no player gets through, along either way through their cell or, by a ladder, up and down it. */
    static Set<BlockPos> tight(Map<BlockPos, BlockState> blocks, BlockGetter getter) {
        Set<BlockPos> out = new HashSet<>();
        blocks.forEach((p, s) -> {
            if (!opens(s)) return;
            BlockPos foot = s.getBlock() instanceof DoorBlock && s.getValue(DoorBlock.HALF) == DoubleBlockHalf.UPPER ? p.below() : p;
            for (Direction d : new Direction[] {Direction.EAST, Direction.SOUTH})
                if (through(blocks, getter, foot, d)) return;
            // A hatch, open, stands aside of whoever climbs or drops through.
            if (s.getBlock() instanceof TrapDoorBlock && hatch(blocks, p) && (s.getValue(TrapDoorBlock.OPEN) || works(blocks, getter, p))) return;
            out.add(p);
        });
        return out;
    }

    /** Whether a player passes right through the one cell {@code p} along {@code d}'s axis: its doors and what stands above them. */
    private static boolean through(Map<BlockPos, BlockState> blocks, BlockGetter getter, BlockPos p, Direction d) {
        // Along the wall it stands in there is nowhere to go.
        for (BlockPos q : new BlockPos[] {p.relative(d), p.relative(d.getOpposite())}) {
            BlockState s = blocks.get(q);
            if (s != null && !opens(s) && s.isCollisionShapeFullBlock(getter, q)) return false;
        }
        double sill = sill(blocks.get(p), getter, p);
        for (double y : Double.isNaN(sill) ? new double[] {p.getY()} : new double[] {p.getY(), sill}) {
            boolean x = d.getAxis() == Direction.Axis.X;
            AABB way = new AABB(p.getX() + (x ? 0.01 : 0.5 - HALF), y + 0.01, p.getZ() + (x ? 0.5 - HALF : 0.01),
                    p.getX() + (x ? 0.99 : 0.5 + HALF), y + HEIGHT, p.getZ() + (x ? 0.5 + HALF : 0.99));
            if (clear(blocks, getter, way) && PlayerCheck.free(blocks, getter, p, y, y + HEIGHT)) return true;
        }
        return false;
    }

    /** Whether a trapdoor lies in a floor or a roof, with blocks on three sides of it at its own level and none over it: a hatch, not a flap in a wall. */
    private static boolean hatch(Map<BlockPos, BlockState> blocks, BlockPos p) {
        if (blocks.containsKey(p.above()) && !opens(blocks.get(p.above()))) return false;
        int round = 0;
        for (Direction d : Direction.Plane.HORIZONTAL) if (blocks.containsKey(p.relative(d))) round++;
        return round >= 3;
    }

    // ---------- opened by accident ----------

    /**
     * Doors, trapdoors and gates that a signal meant for something else opens and shuts. One of the vehicle's own controls
     * beside them (a throttle, a linked lever, a wheel's comparator) is a fault; a plain lever, a wire or a link's receiver
     * may be there to work them, so those are only named.
     */
    static void powered(Map<BlockPos, BlockState> blocks, BlockGetter getter, List<String> faults, List<String> notes) {
        Map<String, Set<String>> bad = new LinkedHashMap<>(), maybe = new LinkedHashMap<>();
        for (BlockPos p : blocks.keySet().stream().sorted().toList()) {
            BlockState s = blocks.get(p);
            if (!opens(s)) continue;
            boolean door = s.getBlock() instanceof DoorBlock;
            if (door && s.getValue(DoorBlock.HALF) == DoubleBlockHalf.UPPER) continue;
            List<BlockPos> from = new ArrayList<>(sources(blocks, getter, p));
            if (door) from.addAll(sources(blocks, getter, p.above()));
            for (BlockPos q : from) {
                BlockState t = blocks.get(q);
                if (steers(blocks, q, t)) bad.computeIfAbsent(name(s) + " at " + xyz(p), k -> new TreeSet<>()).add(source(blocks, q, t));
                else if (id(t).equals("minecraft:lever") || id(t).equals("create:redstone_link") || t.is(Blocks.REDSTONE_WIRE))
                    maybe.computeIfAbsent(name(s) + " at " + xyz(p), k -> new TreeSet<>()).add(source(blocks, q, t));
            }
        }
        Set<String> locked = new TreeSet<>();
        locked(blocks, getter).forEach(p -> locked.add(name(blocks.get(p)) + " at " + xyz(p)));
        if (!locked.isEmpty()) notes.add("no one can open the " + String.join(", ", locked) + ": " + UNLOCK);
        bad.forEach((door, source) -> faults.add("the " + door + " opens and shuts by itself whenever the " + String.join(" or the ", source) + " changes, since a "
                + "door, trapdoor or gate follows any redstone signal beside it or in the block it stands on. Keep a cell between "
                + "them: move the control, move the door, or leave the way in open"));
        maybe.forEach((door, source) -> notes.add("the " + door + " follows the " + String.join(" and the ", source) + ": right if that is there to work it; if the "
                + "signal is for something else, move one of them a cell away, or the door opens and shuts by itself"));
    }

    /** What a player works to change that signal: for a comparator, the control it reads. */
    private static String source(Map<BlockPos, BlockState> blocks, BlockPos q, BlockState s) {
        String it = name(s) + " at " + xyz(q);
        if (!(s.getBlock() instanceof DiodeBlock)) return it;
        BlockPos behind = q.relative(s.getValue(BlockStateProperties.HORIZONTAL_FACING));
        return blocks.containsKey(behind) ? name(blocks.get(behind)) + " at " + xyz(behind) + " (through the " + it + ")" : it;
    }

    /** Whether the signal at {@code q} comes from working the vehicle rather than from something set there for a door. */
    private static boolean steers(Map<BlockPos, BlockState> blocks, BlockPos q, BlockState s) {
        String id = id(s);
        if (id.contains("throttle_lever") || id.endsWith("linked_lever") || id.endsWith("analog_lever")) return true;
        if (!(s.getBlock() instanceof DiodeBlock)) return false;
        BlockState behind = blocks.get(q.relative(s.getValue(BlockStateProperties.HORIZONTAL_FACING)));
        return behind != null && VehicleCheck.isControl(id(behind));
    }

    /** What gives the cell {@code p} a signal: beside it, or through a full block beside it. */
    private static Set<BlockPos> sources(Map<BlockPos, BlockState> blocks, BlockGetter getter, BlockPos p) {
        Set<BlockPos> out = new java.util.LinkedHashSet<>();
        for (Direction d : Direction.values()) {
            BlockPos q = p.relative(d);
            BlockState s = blocks.get(q);
            if (s == null) continue;
            if (signals(s)) {
                if (!(s.getBlock() instanceof DiodeBlock) || q.relative(s.getValue(BlockStateProperties.HORIZONTAL_FACING).getOpposite()).equals(p)) out.add(q);
            } else if (s.isRedstoneConductor(getter, q)) {
                for (Direction e : Direction.values()) {
                    BlockPos r = q.relative(e);
                    BlockState t = blocks.get(r);
                    if (t != null && !r.equals(p) && signals(t) && q.equals(strong(r, t))) out.add(r);
                }
            }
        }
        return out;
    }

    private static boolean signals(BlockState s) {
        String id = id(s);
        if (id.equals("create:redstone_link")) return s.getOptionalValue(com.simibubi.create.content.redstone.link.RedstoneLinkBlock.RECEIVER).orElse(false);
        return s.isSignalSource() || id.contains("throttle_lever");
    }

    /** The block a signal source powers right through: what a lever, a button or a link hangs on, or a comparator points into. */
    private static BlockPos strong(BlockPos p, BlockState s) {
        if (s.getBlock() instanceof DiodeBlock) return p.relative(s.getValue(BlockStateProperties.HORIZONTAL_FACING).getOpposite());
        if (s.is(Blocks.REDSTONE_WIRE)) return p.below();
        if (s.hasProperty(BlockStateProperties.ATTACH_FACE) && s.hasProperty(BlockStateProperties.HORIZONTAL_FACING))
            return switch (s.getValue(BlockStateProperties.ATTACH_FACE)) {
                case FLOOR -> p.below();
                case CEILING -> p.above();
                case WALL -> p.relative(s.getValue(BlockStateProperties.HORIZONTAL_FACING).getOpposite());
            };
        if (id(s).equals("create:redstone_link")) return p.relative(s.getValue(BlockStateProperties.FACING).getOpposite());
        return null;
    }

    private static String id(BlockState s) {
        return BuiltInRegistries.BLOCK.getKey(s.getBlock()).toString();
    }

    static String name(BlockState s) {
        return s.getBlock().getName().getString();
    }

    private static String xyz(BlockPos p) {
        return p.getX() + "," + p.getY() + "," + p.getZ();
    }
}
