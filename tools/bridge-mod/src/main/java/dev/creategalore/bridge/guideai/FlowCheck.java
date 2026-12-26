package dev.creategalore.bridge.guideai;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import com.simibubi.create.content.kinetics.belt.BeltBlock;
import com.simibubi.create.content.kinetics.belt.BeltPart;
import com.simibubi.create.content.kinetics.belt.BeltSlope;
import com.simibubi.create.content.kinetics.belt.behaviour.DirectBeltInputBehaviour;
import com.simibubi.create.content.kinetics.belt.behaviour.TransportedItemStackHandlerBehaviour;
import com.simibubi.create.content.kinetics.crusher.CrushingWheelBlock;
import com.simibubi.create.content.kinetics.fan.AirCurrent;
import com.simibubi.create.content.kinetics.fan.EncasedFanBlock;
import com.simibubi.create.content.kinetics.fan.processing.AllFanProcessingTypes;
import com.simibubi.create.content.kinetics.fan.processing.FanProcessingType;
import com.simibubi.create.content.logistics.chute.AbstractChuteBlock;
import com.simibubi.create.content.logistics.funnel.BeltFunnelBlock;
import com.simibubi.create.content.logistics.funnel.FunnelBlock;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.simibubi.create.infrastructure.config.AllConfigs;
import com.endertech.minecraft.mods.adpother.pollution.IFilterFrame;
import dev.creategalore.bridge.Exhaust;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import net.createmod.catnip.levelWrappers.SchematicLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

/**
 * Follows the items through a model by Create's own rules: which way each belt runs, whether each funnel puts items onto
 * its belt or takes them off, which way each fan blows and what its air does to the belt under it, and where every item
 * that leaves a store ends up. It finds the mistakes a rotation check can't see: a funnel the wrong way round, a funnel
 * beside a belt instead of over it, a belt running back to where it came from, a fan sucking, a belt end that spills.
 *
 * <p>Which way a line turns is known from an engine or motor; behind a water wheel or a windmill it isn't, so there the
 * model is tried both ways round and the way that works is told to the player.
 */
final class FlowCheck {
    private static final Logger LOG = LogUtils.getLogger();
    private static final int MAX_RIDE = 256;
    /** Belt items move rpm/480 blocks a tick. */
    private static final float BELT_DIVISOR = 480f;

    /** One belt: its segments from start to end, and which way items ride (forward: start to end); rpm 0 when it stands. */
    private record Belt(List<BlockPos> segments, Direction facing, float rpm, boolean forward, boolean carries) {
        BlockPos beyond() {
            BlockPos last = forward ? segments.get(segments.size() - 1) : segments.get(0);
            return last.relative(forward ? facing : facing.getOpposite());
        }

        Direction way() {
            return forward ? facing : facing.getOpposite();
        }
    }

    /** Something that puts items onto a spot. */
    private record Feed(BlockPos from, BlockPos by, String how, BlockPos onto) {
    }

    private record Air(BlockPos fan, FanProcessingType type) {
    }

    /** Where one ride ended: stored (fine), or lost with the reason. */
    private static final class Ride {
        final List<String> steps = new ArrayList<>();
        final Set<BlockPos> taken = new LinkedHashSet<>();
        /** How many items arrive as one batch (0: not known), and what sends them. */
        int batch;
        String feeder;
        /** Whether something other than a store fed the lava air: what it leaves that can't smelt burns. */
        boolean worked;
        /** What the feeder's filter lets through, null when the model sets none. */
        String takes;
        String lost;
        boolean stored;
    }

    private final Map<BlockPos, BlockState> cells;
    /** The model's funnel filters and amounts ({@link Wiring#filter}). */
    private final Map<BlockPos, JsonObject> filters;
    private final SchematicLevel world;
    private final Map<BlockPos, Float> rpm;
    private final Map<BlockPos, Belt> beltAt = new LinkedHashMap<>();
    private final List<Belt> belts = new ArrayList<>();
    private final List<Feed> feeds = new ArrayList<>();
    private final Map<BlockPos, List<Air>> air = new HashMap<>();
    private final List<String> faults = new ArrayList<>(), notes = new ArrayList<>();
    private final Set<BlockPos> gives = new LinkedHashSet<>(), gets = new LinkedHashSet<>();

    private int top;
    /** Belt blocks where items can come out done, with the air that does it: their smoke starts there. */
    private final Map<BlockPos, FanProcessingType> finish = new LinkedHashMap<>();
    /** The most items a second that come out done at each of them. */
    private final Map<BlockPos, Float> flow = new HashMap<>();

    private FlowCheck(Map<BlockPos, BlockState> cells, ServerLevel level, Map<BlockPos, Float> rpm, Map<BlockPos, JsonObject> filters, int way) {
        this.filters = filters;
        this.cells = new TreeMap<>(Comparator.<BlockPos>comparingInt(BlockPos::getY).thenComparingInt(BlockPos::getZ).thenComparingInt(BlockPos::getX));
        this.cells.putAll(cells);
        this.rpm = new HashMap<>();
        rpm.forEach((p, v) -> this.rpm.put(p, v * way));
        world = new SchematicLevel(level);
        cells.forEach((p, s) -> {
            world.setBlock(p, s, 0);
            top = Math.max(top, p.getY());
        });
    }

    /** Null when nothing in the model moves items. {@code sure}: the line's way round is known, not the water's or wind's. */
    static BuildCheck.Report check(Map<BlockPos, BlockState> cells, ServerLevel level, Map<BlockPos, Float> rpm, boolean sure, JsonArray wiring) {
        try {
            Map<BlockPos, JsonObject> filters = Wiring.filters(wiring, cells);
            FlowCheck as = new FlowCheck(cells, level, rpm, filters, 1);
            if (!as.run()) return null;
            boolean turned = false;
            if (!sure && !as.faults.isEmpty()) {
                FlowCheck other = new FlowCheck(cells, level, rpm, filters, -1);
                if (other.run() && other.faults.size() < as.faults.size()) {
                    as = other;
                    turned = true;
                }
            }
            StringBuilder out = new StringBuilder("Where the items go" + BuildCheck.FOR_YOU + ":\n");
            if (!sure) as.notes.add((turned ? "this works with the source turning the other way round than worked out above" : "this "
                    + "works with the source turning the way worked out above") + "; which way a water wheel or windmill turns depends "
                    + "on the water or wind, so if items run backwards, put a gearshift or one more cogwheel in the line");
            for (String n : as.notes) out.append("- ").append(n).append(".\n");
            for (String f : as.faults) out.append("- PROBLEM: ").append(f).append(".\n");
            return new BuildCheck.Report(out.toString().trim(), as.faults);
        } catch (RuntimeException | LinkageError e) {
            LOG.error("The item check failed", e);
            return new BuildCheck.Report("(The item check couldn't run on this model: " + e.getClass().getSimpleName() + ".)", List.of());
        }
    }

    private boolean run() {
        belts();
        boolean movers = !belts.isEmpty();
        for (Map.Entry<BlockPos, BlockState> e : cells.entrySet()) {
            BlockState s = e.getValue();
            if (FunnelBlock.isFunnel(s) || AbstractChuteBlock.isChute(s)) movers = true;
        }
        if (!movers) return false;
        cells.forEach((p, s) -> {
            if (s.getBlock() instanceof BeltFunnelBlock) beltFunnel(p, s);
            else if (s.getBlock() instanceof FunnelBlock) funnel(p, s);
            else if (AbstractChuteBlock.isChute(s)) chute(p, s);
            else if (s.getBlock() instanceof HopperBlock) hopper(p, s);
        });
        machines();
        cells.forEach((p, s) -> {
            if (s.getBlock() instanceof EncasedFanBlock) fan(p, s);
        });
        unblown();
        rides();
        smoke();
        idleBelts();
        stores();
        return true;
    }

    // ---------- belts ----------

    private void belts() {
        Set<BlockPos> seen = new HashSet<>();
        for (Map.Entry<BlockPos, BlockState> e : cells.entrySet()) {
            BlockState s = e.getValue();
            if (!(s.getBlock() instanceof BeltBlock) || seen.contains(e.getKey())) continue;
            BlockPos at = e.getKey();
            for (int i = 0; i < MAX_RIDE; i++) {
                BlockPos back = BeltBlock.nextSegmentPosition(world.getBlockState(at), at, false);
                if (back == null || !(world.getBlockState(back).getBlock() instanceof BeltBlock)) break;
                at = back;
            }
            List<BlockPos> line = new ArrayList<>();
            for (BlockPos p = at; p != null && world.getBlockState(p).getBlock() instanceof BeltBlock && line.size() < MAX_RIDE;
                 p = BeltBlock.nextSegmentPosition(world.getBlockState(p), p, true)) {
                if (!seen.add(p)) break;
                line.add(p);
            }
            BlockState first = world.getBlockState(line.get(0)), last = world.getBlockState(line.get(line.size() - 1));
            boolean whole = line.size() >= 2 && first.getValue(BeltBlock.PART) == BeltPart.START && last.getValue(BeltBlock.PART) == BeltPart.END;
            for (BlockPos p : line) whole &= world.getBlockState(p).getValue(BeltBlock.HORIZONTAL_FACING) == first.getValue(BeltBlock.HORIZONTAL_FACING)
                    && world.getBlockState(p).getValue(BeltBlock.SLOPE) == first.getValue(BeltBlock.SLOPE);
            if (!whole) {
                faults.add("the belt through " + xyz(e.getKey()) + " isn't one whole belt: it needs part=start at one end, part=end at the "
                        + "other, middle (or pulley, over a shaft) between, all with the same facing and slope, the facing pointing from start to end");
            }
            Direction facing = first.getValue(BeltBlock.HORIZONTAL_FACING);
            float speed = 0;
            for (BlockPos p : line) speed = rpm.getOrDefault(p, 0f) != 0 ? rpm.get(p) : speed;
            boolean negative = speed < 0 ^ facing.getAxis() == Direction.Axis.X;
            Direction way = Direction.fromAxisAndDirection(facing.getAxis(), negative ? Direction.AxisDirection.NEGATIVE : Direction.AxisDirection.POSITIVE);
            BeltSlope slope = first.getValue(BeltBlock.SLOPE);
            if (speed == 0 && whole && rpm.values().stream().anyMatch(v -> v != 0)) {
                faults.add("nothing turns the belt from " + xyz(line.get(0)) + " to " + xyz(line.get(line.size() - 1)) + ": it needs its own shaft "
                        + "through the side of its first or last block, or of a pulley block between, joined to what turns the rest");
            }
            Belt belt = new Belt(line, facing, speed, way == facing, slope != BeltSlope.VERTICAL && slope != BeltSlope.SIDEWAYS);
            belts.add(belt);
            for (BlockPos p : line) beltAt.put(p, belt);
        }
    }

    // ---------- what puts items where ----------

    private void beltFunnel(BlockPos p, BlockState s) {
        Direction facing = s.getValue(BeltFunnelBlock.HORIZONTAL_FACING);
        BlockPos behind = p.relative(facing.getOpposite());
        boolean pushes = pushes(p, s);
        if (!OutputCheck.holdsItems(world, behind)) {
            faults.add(what(p) + " has " + what(behind) + " behind it (on its " + facing.getOpposite().getName() + " side), which holds no items: "
                    + "a funnel's back has to touch the chest or machine it works for, and it faces away from it");
            return;
        }
        if (!pushes) return; // it takes off the belt: met on the ride
        Belt belt = beltAt.get(p.below());
        if (belt != null && belt.rpm() != 0 && belt.way() == facing.getOpposite()) {
            faults.add(what(p) + " can't put items onto the belt under it, because that belt runs " + way(belt) + ", straight at it");
            return;
        }
        feeds.add(new Feed(behind, p, what(p), p.below()));
    }

    /** Whether the belt funnel puts items onto the belt under it (else it takes them off). */
    private boolean pushes(BlockPos p, BlockState s) {
        BeltFunnelBlock.Shape shape = s.getValue(BeltFunnelBlock.SHAPE);
        if (shape == BeltFunnelBlock.Shape.PUSHING) return true;
        if (shape == BeltFunnelBlock.Shape.PULLING) return false;
        Belt belt = beltAt.get(p.below());
        return belt != null && belt.way() == s.getValue(BeltFunnelBlock.HORIZONTAL_FACING);
    }

    private void funnel(BlockPos p, BlockState s) {
        Direction facing = FunnelBlock.getFunnelFacing(s);
        BlockPos behind = p.relative(facing.getOpposite());
        boolean takes = s.getValue(FunnelBlock.EXTRACTING);
        if (beltAt.containsKey(behind)) { // a belt's blocks hold items too
            notes.add(what(p) + (takes ? " takes items (those its filter lets through) off the belt at " + xyz(behind) + " and drops them in front of it"
                    : " puts items that lie or fall in front of it onto the belt at " + xyz(behind)));
            return;
        }
        if (!OutputCheck.holdsItems(world, behind)) {
            faults.add(what(p) + " has " + what(behind) + " behind it (on its " + side(facing.getOpposite()) + " side), which holds no items: "
                    + "a funnel's back has to touch the chest or machine it works for, and it faces away from it");
            return;
        }
        if (!takes) {
            // A belt can't run into the side of a funnel; it takes only what lies or falls in front of it.
            if (facing.getAxis().isHorizontal()) {
                for (Belt b : belts) {
                    if (b.rpm() == 0 || !b.beyond().equals(p)) continue;
                    faults.add("the belt from " + xyz(b.segments().get(0)) + " runs into " + what(p) + ", and a funnel level with a belt takes "
                            + "nothing from it: put the funnel on top of the belt's last block with its back to the store (a belt funnel, "
                            + "shape=pulling, or shape=retracted when the belt runs straight at the store), with the store one block higher "
                            + "than the belt");
                    return;
                }
            }
            notes.add(what(p) + " takes in items that lie or fall in front of it, into " + what(behind));
            gets.add(store(behind));
            return;
        }
        BlockPos lands = facing == Direction.UP ? p.above() : facing == Direction.DOWN ? below(p) : p;
        if (facing.getAxis().isHorizontal()) {
            // It drops them in its own block: they lie on whatever is under it.
            Direction side = null;
            for (Direction d : Direction.Plane.HORIZONTAL) if (beltAt.containsKey(p.relative(d)) && d != facing.getOpposite()) side = d;
            BlockState under = world.getBlockState(p.below());
            if (under.isAir() && beltAt.containsKey(below(p))) {
                feeds.add(new Feed(behind, p, what(p), below(p)));
                return;
            }
            faults.add(what(p) + " takes items out of " + what(behind) + " and drops them on the ground in front of it"
                    + (side != null ? "; the belt beside it at " + xyz(p.relative(side)) + " gets nothing, because it is level with the funnel" : "")
                    + ". A funnel feeds a belt only from on top of it: put the belt one block lower, under the funnel (then it is a belt "
                    + "funnel, shape=pushing), or raise the store");
            return;
        }
        if (beltAt.containsKey(lands) || takesDrops(lands)) feeds.add(new Feed(behind, p, what(p), lands));
        else faults.add(what(p) + " drops items out of " + what(behind) + " with nothing under it to catch them");
    }

    /** The first cell under {@code p} with something in it, or the cell right under it. */
    private BlockPos below(BlockPos p) {
        BlockPos q = p.below();
        for (int i = 0; i < 12 && world.getBlockState(q).isAir(); i++) {
            if (q.getY() <= 0) return p.below();
            q = q.below();
        }
        return q;
    }

    private void chute(BlockPos p, BlockState s) {
        BlockPos above = p.above();
        if (AbstractChuteBlock.isChute(world.getBlockState(above))) return; // told from the top of the stack
        BlockPos bottom = p;
        while (AbstractChuteBlock.isChute(world.getBlockState(bottom.below())) && AbstractChuteBlock.getChuteFacing(world.getBlockState(bottom)) == Direction.DOWN)
            bottom = bottom.below();
        Direction out = AbstractChuteBlock.getChuteFacing(world.getBlockState(bottom));
        BlockPos to = out == null || out == Direction.DOWN ? below(bottom) : bottom.relative(out).below();
        boolean from = OutputCheck.holdsItems(world, above);
        if (from) feeds.add(new Feed(above, p, what(p), to));
        else feeds.add(new Feed(null, p, "what falls into " + what(p), to));
    }

    private void hopper(BlockPos p, BlockState s) {
        BlockPos to = p.relative(s.getValue(HopperBlock.FACING)), above = p.above();
        // It empties what stands on it.
        BlockPos from = OutputCheck.holdsItems(world, above) && !(world.getBlockState(above).getBlock() instanceof HopperBlock) ? above : p;
        if (beltAt.containsKey(to) || OutputCheck.holdsItems(world, to)) feeds.add(new Feed(from, p, what(p), to));
    }

    /** Machines that push what they make onto a belt or into a store by themselves. */
    private void machines() {
        for (Map.Entry<BlockPos, BlockState> e : cells.entrySet()) {
            BlockPos p = e.getKey();
            BlockState s = e.getValue();
            String id = id(s);
            switch (id) {
                case "create:basin" -> {
                    Direction out = OutputCheck.output(world, p);
                    if (out != null && beltAt.containsKey(p.relative(out).below())) feeds.add(new Feed(null, p, what(p), p.relative(out).below()));
                }
                case "create:crushing_wheel" -> {
                    for (Direction d : new Direction[] {Direction.EAST, Direction.SOUTH, Direction.UP}) {
                        BlockPos gap = p.relative(d);
                        if (crush(gap) == null || belts.stream().anyMatch(b -> b.rpm() != 0 && b.beyond().equals(gap))) continue;
                        // Fed from above, by a hopper, a chute or by hand.
                        BlockPos out = crushed(gap);
                        if (beltAt.containsKey(out)) feeds.add(new Feed(null, p, "the crushing wheels at " + xyz(p) + " and " + xyz(p.relative(d, 2)), out));
                        else notes.add("the crushing wheels at " + xyz(p) + " and " + xyz(p.relative(d, 2)) + " push what they crush out "
                                + crush(gap).getName() + ", toward " + what(out));
                    }
                }
                case "create:mechanical_saw", "create:mechanical_crafter", "create:mechanical_drill", "create:mechanical_arm" -> {
                    for (BlockPos q : BlockPos.betweenClosed(p.offset(-1, -1, -1), p.offset(1, 1, 1)))
                        if (id.endsWith("_arm") ? beltAt.containsKey(q) : q.distManhattan(p) == 1 && beltAt.containsKey(q))
                            feeds.add(new Feed(null, p, what(p), q.immutable()));
                    if (id.endsWith("_arm")) arms.add(p);
                }
                default -> {
                }
            }
        }
    }

    /** Which way two crushing wheels with this gap between them push what they crush, or null when they don't. */
    private Direction crush(BlockPos gap) {
        for (Direction d : new Direction[] {Direction.EAST, Direction.SOUTH, Direction.UP}) {
            BlockState low = world.getBlockState(gap.relative(d.getOpposite())), high = world.getBlockState(gap.relative(d));
            if (!(low.getBlock() instanceof CrushingWheelBlock) || !(high.getBlock() instanceof CrushingWheelBlock)) continue;
            Direction.Axis axis = low.getValue(CrushingWheelBlock.AXIS);
            if (axis != high.getValue(CrushingWheelBlock.AXIS) || axis == d.getAxis()) continue;
            float a = rpm.getOrDefault(gap.relative(d.getOpposite()), 0f), b = rpm.getOrDefault(gap.relative(d), 0f);
            if (a == 0 || b == 0 || a > 0 == b > 0) return null;
            // Create's own rule: axle across the line between the wheels, by the way the lower one turns.
            Vec3 across = Vec3.atLowerCornerOf(Direction.fromAxisAndDirection(axis, Direction.AxisDirection.POSITIVE).getNormal())
                    .cross(Vec3.atLowerCornerOf(d.getNormal())).scale(Math.signum(a));
            return Direction.getNearest(across.x, across.y, across.z);
        }
        return null;
    }

    private boolean wheels(BlockPos gap) {
        for (Direction d : new Direction[] {Direction.EAST, Direction.SOUTH, Direction.UP})
            if (world.getBlockState(gap.relative(d)).getBlock() instanceof CrushingWheelBlock
                    && world.getBlockState(gap.relative(d.getOpposite())).getBlock() instanceof CrushingWheelBlock) return true;
        return false;
    }

    /** Where crushed items go: down through the gap, or one block on and one lower when the wheels stand on each other. */
    private BlockPos crushed(BlockPos gap) {
        Direction way = crush(gap);
        BlockPos out = way.getAxis().isVertical() ? gap.below() : gap.below().relative(way);
        return beltAt.containsKey(out) || !world.getBlockState(out).isAir() ? out : below(out);
    }

    private final List<BlockPos> arms = new ArrayList<>();

    private boolean armNear(BlockPos p) {
        for (BlockPos a : arms) if (a.closerThan(p, 5.5)) return true;
        return false;
    }

    // ---------- fans ----------

    private void fan(BlockPos p, BlockState s) {
        Float speed = rpm.get(p);
        if (speed == null || speed == 0) return; // the rotation check says so
        Direction facing = s.getValue(BlockStateProperties.FACING);
        boolean pushing = speed > 0 == (facing.getAxisDirection() == Direction.AxisDirection.POSITIVE);
        var config = AllConfigs.server().kinetics;
        float factor = Math.min(Math.abs(speed) / config.fanRotationArgmax.get(), 1f);
        // Create measures the reach by the sign of the speed, not by push or pull.
        float reach = 3 + factor * ((speed > 0 ? config.fanPushDistance.get() : config.fanPullDistance.get()) - 3);
        float open = AirCurrent.getFlowLimit(world, p, reach, facing);
        int limit = (int) Math.ceil(open);
        Map<BlockPos, FanProcessingType> hit = hits(p, facing, limit, pushing), other = hits(p, facing, limit, !pushing);
        boolean any = hit.values().stream().anyMatch(t -> t != null);
        hit.forEach((q, t) -> {
            if (t != null) air.computeIfAbsent(q, k -> new ArrayList<>()).add(new Air(p, t));
        });
        String way = pushing ? "blows " + facing.getName() : "sucks air in from the " + facing.getName();
        FanProcessingType there = null;
        for (int i = 1; i <= limit; i++) if (there == null) there = FanProcessingType.getAt(world, p.relative(facing, i));
        if (any) {
            Map<String, Integer> kinds = new LinkedHashMap<>();
            hit.values().forEach(t -> {
                if (t != null) kinds.merge(type(t), 1, Integer::sum);
            });
            List<String> says = new ArrayList<>();
            kinds.forEach((k, n) -> says.add(k + " on " + n + " belt or depot block" + (n == 1 ? "" : "s")));
            notes.add(what(p) + " " + way + ", " + String.join(" and ", says));
        } else if (!hit.isEmpty() && other.values().stream().anyMatch(t -> t != null)) {
            faults.add(what(p) + " turns so that it " + way + ", so the items in front of it get plain air: the " + type(there)
                    + " source has to be upwind of them. Turn its drive the other way round (a fan facing south, east or up blows at a "
                    + "positive speed, one facing north, west or down at a negative one)");
        } else if (!hit.isEmpty() && there == null && pushing) {
            faults.add(what(p) + " " + way + " with plain air, which does nothing to items on a belt or depot: there is no lava (smelts), "
                    + "fire (cooks), water (washes) or soul fire (haunts) between it and them");
        } else if (!hit.isEmpty()) {
            notes.add(what(p) + " " + way + ", plain air on " + hit.size() + " belt or depot blocks");
        } else if (there != null && pushing) {
            notes.add(what(p) + " " + way + " through the " + type(there) + " source, but its air reaches no belt or depot within "
                    + String.format(Locale.ROOT, "%.0f", open) + " blocks; items lying loose there are still worked on");
        } else if (limit == 0) faults.add(what(p) + " is blocked: " + what(p.relative(facing)) + " right in front of it stops all its air");
    }

    /** The belts and depots a fan's air reaches (level with it or one lower), with what the air there does to items. */
    private Map<BlockPos, FanProcessingType> hits(BlockPos p, Direction facing, int limit, boolean pushing) {
        FanProcessingType[] types = new FanProcessingType[limit + 1];
        FanProcessingType now = null;
        for (int i = pushing ? 1 : limit; pushing ? i <= limit : i >= 1; i += pushing ? 1 : -1) {
            FanProcessingType here = FanProcessingType.getAt(world, p.relative(facing, i));
            if (here != null) now = here;
            types[i] = now;
        }
        Map<BlockPos, FanProcessingType> out = new LinkedHashMap<>();
        for (int i = 1; i <= limit; i++)
            for (int low = 0; low <= (facing.getAxis().isVertical() ? 0 : 1); low++) {
                BlockPos q = p.relative(facing, i).below(low);
                if (BlockEntityBehaviour.get(world, q, TransportedItemStackHandlerBehaviour.TYPE) == null && !beltAt.containsKey(q)) continue;
                FanProcessingType own = FanProcessingType.getAt(world, q);
                out.put(q, own != null ? own : types[i]);
            }
        return out;
    }

    // ---------- following items ----------

    private void rides() {
        Set<String> said = new LinkedHashSet<>();
        for (Feed f : feeds) {
            if (f.from() != null) gives.add(store(f.from()));
            Ride r = new Ride();
            r.batch = batch(f.by());
            r.feeder = f.how();
            r.takes = takes(f.by());
            follow(f.onto(), f.how(), r);
            String start = (f.from() != null ? "from " + what(f.from()) + ", " + f.how() : f.how()) + " puts " + (r.takes == null ? "items" : r.takes)
                    + (filters.containsKey(f.by()) && r.batch > 0 ? ", " + r.batch + " at a time, " : " ")
                    + (beltAt.containsKey(f.onto()) ? "on the belt at " + xyz(f.onto()) : "into " + what(f.onto()));
            if (r.lost != null) faults.add(start + (r.steps.isEmpty() ? "" : ", they pass " + String.join(", then ", r.steps)) + ", and " + r.lost);
            else said.add(start + (r.steps.isEmpty() ? "" : ": they pass " + String.join(", then ", r.steps)));
        }
        said.forEach(notes::add);
    }

    private void follow(BlockPos p, String by, Ride r) {
        Belt belt = beltAt.get(p);
        if (belt == null) {
            if (OutputCheck.holdsItems(world, p)) {
                gets.add(store(p));
                r.stored = true;
            } else if (!takesDrops(p)) r.lost = "nothing at " + xyz(p) + " takes them in (" + what(p) + ")";
            return;
        }
        Set<BlockPos> seen = new HashSet<>();
        Map<FanProcessingType, float[]> time = new LinkedHashMap<>();
        FanProcessingType now = null;
        float ticks = 0;
        BlockPos at = p;
        for (int n = 0; n < MAX_RIDE; n++) {
            if (!seen.add(at)) {
                r.steps.add("round the loop again");
                r.stored = true;
                break;
            }
            Belt b = beltAt.get(at);
            if (b.rpm() == 0) {
                r.lost = "that belt doesn't turn";
                return;
            }
            if (!b.carries()) {
                r.lost = "the belt at " + xyz(at) + " runs on its side or straight up, which carries no items";
                return;
            }
            // The air over this stretch.
            Set<FanProcessingType> kinds = new LinkedHashSet<>();
            int fans = 0;
            for (Air a : air.getOrDefault(at, List.of())) {
                kinds.add(a.type());
                fans++;
            }
            if (kinds.size() > 1) {
                faults.add("two kinds of air (" + String.join(" and ", kinds.stream().map(FlowCheck::type).toList()) + ") reach the belt at "
                        + xyz(at) + " and start each other over every tick, so nothing gets done there: put a wall between them");
            } else if (kinds.size() == 1) {
                FanProcessingType t = kinds.iterator().next();
                if (t != now) {
                    done(now, ticks, b, r);
                    now = t;
                    ticks = 0;
                }
                ticks += fans * BELT_DIVISOR / Math.abs(b.rpm());
                if (ticks >= AllConfigs.server().kinetics.fanProcessingTime.get()) {
                    finish.put(at, t);
                    // One batch to a block of belt, and a funnel sends one every 8 ticks at most.
                    int each = r.batch == 0 ? 16 : Math.min(r.batch, 16);
                    flow.merge(at, Math.min(each * Math.abs(b.rpm()) / 24, each / 0.4f), Float::sum);
                }
            }
            String machine = over(at);
            if (machine != null) {
                String last = r.steps.isEmpty() ? "" : r.steps.get(r.steps.size() - 1);
                if (machine.startsWith("create:mechanical_press") && last.startsWith("create:mechanical_press") && !r.steps.toString().contains("create:deployer"))
                    notes.add(machine + " has nothing to do on this belt: the belt waits under " + last + " until its whole batch is pressed, so a second "
                            + "press in a row makes it no faster. Leave it out and turn the first one faster, or give it a belt of its own");
                r.steps.add(machine);
            }
            // A funnel over the belt that takes items off it.
            BlockPos top = at.above();
            BlockState f = world.getBlockState(top);
            if (f.getBlock() instanceof BeltFunnelBlock && !pushes(top, f)) {
                BlockPos into = top.relative(f.getValue(BeltFunnelBlock.HORIZONTAL_FACING).getOpposite());
                boolean brass = id(f).contains("brass");
                if (OutputCheck.holdsItems(world, into)) {
                    done(now, ticks, b, r);
                    if (!brass) {
                        now = null;
                        ticks = 0;
                    }
                    gets.add(store(into));
                    r.stored = true;
                    r.taken.add(top);
                    r.steps.add(what(top) + ", which takes " + (!brass ? "all of it" : takes(top) != null ? takes(top) : "what its filter lets through (all of it without a filter)") + " into " + what(into));
                    if (!brass) return;
                    now = null;
                    ticks = 0;
                }
            }
            if (id(f).endsWith("_tunnel")) r.steps.add(what(top));
            int i = b.segments().indexOf(at) + (b.forward() ? 1 : -1);
            if (i >= 0 && i < b.segments().size()) {
                at = b.segments().get(i);
                continue;
            }
            BlockPos next = b.beyond();
            Belt on = beltAt.get(next);
            if (on == null && world.getBlockState(next).isAir() && beltAt.containsKey(next.below())) {
                next = next.below();
                on = beltAt.get(next);
            }
            if (on != null) {
                if (on.rpm() != 0 && on.way() == b.way().getOpposite()) {
                    done(now, ticks, b, r);
                    r.lost = "at " + xyz(at) + " that belt runs head-on into the belt at " + xyz(next) + ", which runs " + way(on) + ", so they stop there";
                    return;
                }
                at = next;
                continue;
            }
            done(now, ticks, b, r);
            now = null;
            ticks = 0;
            if (wheels(next)) {
                Direction way = crush(next);
                if (way == null) {
                    r.lost = "they stop at the crushing wheels past " + xyz(at) + ", which don't work: the two have to turn at one speed "
                            + "in opposite directions";
                    return;
                }
                if (way != Direction.DOWN && way != b.way()) {
                    r.lost = "they stop at the crushing wheels past " + xyz(at) + ", which push " + way.getName() + " as they turn, against "
                            + "the belt: turn both wheels the other way round, each still against the other";
                    return;
                }
                BlockPos out = crushed(next);
                r.steps.add("the crushing wheels past " + xyz(at) + ", which push them " + way.getName());
                r.worked = true;
                r.batch = 0;
                gets.add(next);
                if (beltAt.containsKey(out)) {
                    at = out;
                    continue;
                }
                follow(out, by, r);
                return;
            }
            end(b, at, next, r);
            return;
        }
        if (now != null && r.stored) done(now, ticks, belt, r);
    }

    /** The end of a line with no belt after it: a machine or store that takes from belts, a stop, or a spill. */
    private void end(Belt b, BlockPos at, BlockPos next, Ride r) {
        BlockState s = world.getBlockState(next);
        DirectBeltInputBehaviour input = BlockEntityBehaviour.get(world, next, DirectBeltInputBehaviour.TYPE);
        if (input != null && !FunnelBlock.isFunnel(s) || AbstractChuteBlock.isChute(s)) {
            r.steps.add("into " + what(next));
            gets.add(store(next));
            r.stored = true;
            return;
        }
        if (id(s).equals("create:crushing_wheel") || id(s).endsWith("mechanical_crafter")) {
            r.steps.add("into " + what(next));
            r.stored = true;
            return;
        }
        boolean stops = !s.isAir() && s.isFaceSturdy(world, next, b.way().getOpposite());
        if (FunnelBlock.isFunnel(s)) stops = true;
        if (!r.taken.isEmpty()) return; // sorted off on the way; what no filter takes is told below
        if (armNear(at)) {
            r.steps.add("to the belt's end, where the Mechanical Arm picks them up");
            r.stored = true;
            return;
        }
        if (stops) {
            r.lost = "they stop at the belt's end, " + xyz(at) + ", against " + what(next) + ", with nothing to take them off"
                    + (OutputCheck.holdsItems(world, next) ? " (a belt can't push straight into a chest: put a funnel over its last block, its back to a "
                    + "store one block higher than the belt)" : "");
            return;
        }
        BlockPos falls = below(next.above());
        if (beltAt.containsKey(falls) || takesDrops(falls)) {
            r.steps.add("off the end onto " + what(falls));
            r.stored = true;
            return;
        }
        r.lost = "they fall off the belt's end past " + xyz(at) + " (it runs " + way(b) + " at " + trim(Math.abs(b.rpm())) + " RPM). If that is the "
                + "end they came from, the belt runs backwards: a belt facing east or west carries items the way it faces at a negative "
                + "speed for east and a positive one for west, one facing south at a positive speed, one facing north at a negative one; turn its drive round "
                + "(a gearshift, the other side of a cogwheel, or the opposite sign on its speed controller)";
    }

    /** A stretch of one kind of air has ended: was it long enough for what comes in one batch? */
    private void done(FanProcessingType type, float ticks, Belt b, Ride r) {
        if (type == null || ticks == 0) return;
        float need = AllConfigs.server().kinetics.fanProcessingTime.get() + 2;
        if (type == AllFanProcessingTypes.BLASTING && r.worked)
            notes.add("lava air burns up whatever it can't smelt. Iron, gold and copper nuggets, redstone, flint and gems that came out of the "
                    + "step before are lost in it: take those off the belt first (a filtered funnel), and send only ores and crushed ores on");
        else if (type == AllFanProcessingTypes.BLASTING && r.batch == 64 && r.takes == null)
            notes.add("lava air burns up whatever it can't smelt, food and nuggets too: unless only ores go in, set " + r.feeder
                    + " to take smeltable !smokable");
        r.worked = true;
        String says = type(type) + " for " + String.format(Locale.ROOT, "%.1f", ticks / 20) + " s";
        int batch = (int) Math.floor((ticks - 1) / need) * 16;
        if (batch <= 0) {
            float slow = Math.abs(b.rpm()) * ticks / need;
            faults.add("items ride through the " + type(type) + " at " + trim(Math.abs(b.rpm())) + " RPM in " + String.format(Locale.ROOT, "%.1f", ticks / 20)
                    + " s, and even one item needs " + String.format(Locale.ROOT, "%.1f", need / 20) + " s: run the belt at "
                    + trim((float) Math.max(1, Math.floor(slow))) + " RPM or slower, or let more air reach it (a faster fan along the belt, or more fans)");
            r.steps.add(says + ", too short");
        } else if (r.batch > batch) {
            r.steps.add(says + ", enough for " + batch + " at a time");
            notes.add("TELL THE PLAYER: set " + r.feeder + " to " + batch + " at a time (hold use on its filter slot). Left as placed it sends "
                    + "up to " + r.batch + " at once, and the air has time for only " + batch + ", so they come out raw. An Andesite Funnel there "
                    + "sends one at a time and needs no setting, but far fewer items a minute");
        } else r.steps.add(says + (batch >= 64 ? ", enough for full stacks" : ", enough for " + batch + " at a time"));
    }

    /** How many items a funnel sends at once as placed: brass a stack, andesite one. 0 when it isn't a funnel. */
    private int batch(BlockPos p) {
        BlockState s = world.getBlockState(p);
        int set = filters.containsKey(p) ? Diagrams.intOr(filters.get(p), "amount", 0) : 0;
        return !FunnelBlock.isFunnel(s) ? 0 : !id(s).contains("brass") ? 1 : set > 0 ? set : 64;
    }

    /** What the filter set on the funnel lets through, in the words it was set with; null without one. */
    private String takes(BlockPos p) {
        return filters.containsKey(p) ? Wiring.passes(filters.get(p)) : null;
    }

    // ---------- smoke ----------

    /**
     * Bulk blasting and smoking make smog, an item's worth each, and a space it can't leave blows open. A kiln is open to
     * the sky somewhere (a chimney), or closed with Filter Frames in its ceiling that keep up.
     */
    private void smoke() {
        Set<BlockPos> done = new HashSet<>();
        Map<BlockPos, FanProcessingType> at = new LinkedHashMap<>(finish);
        if (feeds.isEmpty()) air.forEach((p, a) -> at.put(p, a.get(0).type()));
        for (Map.Entry<BlockPos, FanProcessingType> e : at.entrySet()) {
            FanProcessingType t = e.getValue();
            boolean blast = t == AllFanProcessingTypes.BLASTING;
            BlockPos from = e.getKey().above();
            if (!blast && t != AllFanProcessingTypes.SMOKING || done.contains(from)) continue;
            Set<BlockPos> seen = new HashSet<>(), frames = new LinkedHashSet<>();
            boolean open = outdoors(from, seen, frames);
            int room = (int) seen.stream().filter(p -> Exhaust.isVolume(world.getBlockState(p))).count();
            done.addAll(seen);
            String kiln = "the " + type(t) + " around " + xyz(from);
            if (open) {
                notes.add("the smoke of " + kiln + " gets out to the open sky (" + (blast ? "1.2" : "1") + " smog an item, unfiltered)");
                continue;
            }
            if (frames.isEmpty() && room == 0) {
                faults.add("items come out done at " + xyz(e.getKey()) + ", under " + what(from) + ", and their smoke can't get out from there: it "
                        + "blows up after a few batches. Hold lava back with bars (create:andesite_bars or iron bars let air and smoke through; a copper "
                        + "grate or glass doesn't let smoke through), and keep the space beside it open to the kiln");
                continue;
            }
            if (frames.isEmpty()) {
                faults.add(kiln + " is shut in: every item done there makes smoke, it has nowhere to go, and after a few batches it blows the "
                        + "walls open. Leave a way up to the open sky (a hollow chimney over it), or put Filter Frames in its ceiling with open "
                        + "sky above them");
                continue;
            }
            int rate = 0;
            for (BlockPos f : frames) {
                BlockPos q = f;
                int stack = 0;
                for (; world.getBlockState(q).getBlock() instanceof IFilterFrame; q = q.above()) stack += id(world.getBlockState(q)).contains("diamond") ? 8 : id(world.getBlockState(q)).contains("gold") ? 4 : 2;
                rate += Math.min(8, stack);
                while (Exhaust.isFlue(world.getBlockState(q))) q = q.above();
                BlockPos lid = q;
                while (lid.getY() <= top && Exhaust.passable(world, lid, world.getBlockState(lid), Direction.UP)) lid = lid.above();
                if (lid.getY() > top || !lid.equals(q) && outdoors(q, new HashSet<>(), new HashSet<>())) continue;
                faults.add("the Filter Frames at " + xyz(f) + " are closed off above by " + what(lid) + ", so nothing gets out through them and "
                        + kiln + " blows open: keep the cells over them clear up to the open sky");
            }
            float each = blast ? 1.2f : 1f, come = flow.getOrDefault(e.getKey(), 0f);
            String keeps = "its Filter Frames take " + rate + " smog a second, the smoke of " + Math.round(rate / each * 60) + " items a minute";
            if (come * each > rate) faults.add(kiln + " is sealed and " + keeps + ", but the belt can bring " + Math.round(come * 60)
                    + ": it fills up and blows open. Stack more frames (iron 2 a second, gold 4, diamond 8, at most 8 for each frame in the "
                    + "ceiling, so use two side by side), or feed it slower with an Andesite Funnel");
            else notes.add(kiln + " is sealed; " + keeps + (come > 0 ? ", and the belt brings " + Math.round(come * 60) + " at most" : ""));
            if (room < 12) faults.add(kiln + " is sealed with only " + room + " blocks of room: a batch of 16 items gives " + (blast ? 19 : 16)
                    + " smog at once, 3 to a block, so it blows open. Make the space over the belt taller, 12 blocks of room or more");
        }
    }

    /**
     * Whether gas from this cell finds a way to the open sky. Fills {@code seen} with the cells it reaches and {@code frames}
     * with the Filter Frames over them, which end the way.
     */
    private boolean outdoors(BlockPos from, Set<BlockPos> seen, Set<BlockPos> frames) {
        ArrayDeque<BlockPos> todo = new ArrayDeque<>(List.of(from));
        seen.add(from);
        while (!todo.isEmpty()) {
            BlockPos p = todo.poll();
            if (sky(p) || seen.size() > 2048) return true;
            for (Direction d : Direction.values()) {
                BlockPos q = p.relative(d);
                if (seen.contains(q) || q.getY() < 0) continue;
                BlockState s = world.getBlockState(q);
                if (s.getBlock() instanceof IFilterFrame) {
                    if (d == Direction.UP) frames.add(q);
                    continue;
                }
                if (Exhaust.passable(world, q, s, d) && seen.add(q)) todo.add(q);
            }
        }
        return false;
    }

    /** Nothing in the model above this cell. */
    private boolean sky(BlockPos p) {
        for (BlockPos q = p.above(); q.getY() <= top; q = q.above()) if (!world.getBlockState(q).isAir()) return false;
        return true;
    }

    /** A machine working on the belt at {@code p} from two blocks up. */
    private String over(BlockPos p) {
        BlockPos up = p.above(2);
        String id = id(world.getBlockState(up));
        return switch (id) {
            case "create:mechanical_press", "create:spout", "create:deployer" -> what(up);
            default -> null;
        };
    }

    /** Lava, fire or water standing over a belt with no fan to blow through it: it does nothing to what rides past. */
    private void unblown() {
        for (Map.Entry<BlockPos, BlockState> e : cells.entrySet()) {
            BlockPos p = e.getKey();
            if (!beltAt.containsKey(p.below()) || e.getValue().getBlock() instanceof BeltBlock) continue;
            FanProcessingType type = FanProcessingType.getAt(world, p);
            if (type == null || beltAt.get(p.below()).segments().stream().anyMatch(q -> air.getOrDefault(q, List.of()).stream().anyMatch(a -> a.type() == type)))
                continue;
            faults.add("no fan blows through " + what(p) + ", so the items on the belt pass it unchanged: it needs an Encased Fan behind it, "
                    + "blowing through it along or across the belt");
            return;
        }
    }

    // ---------- belts nothing feeds, stores nothing uses ----------

    private void idleBelts() {
        Set<Belt> fed = new HashSet<>();
        for (Feed f : feeds) if (beltAt.containsKey(f.onto())) fed.add(beltAt.get(f.onto()));
        for (int pass = 0; pass < belts.size(); pass++)
            for (Belt b : belts) {
                BlockPos next = b.beyond();
                Belt on = beltAt.getOrDefault(next, beltAt.get(next.below()));
                if (on == null && wheels(next) && crush(next) != null) on = beltAt.get(crushed(next));
                if (fed.contains(b) && on != null) fed.add(on);
            }
        for (Belt b : belts) {
            if (fed.contains(b) && b.carries() && unused(b, false) != null) {
                BlockPos s = unused(b, false);
                faults.add(what(s) + " stands at the belt from " + xyz(b.segments().get(0)) + ", but no funnel joins the two: nothing goes in or out of "
                        + "it. Put a funnel with its back to it on top of the belt (shape=pulling takes items off the belt, shape=pushing puts them on)");
            }
            if (fed.contains(b) || !b.carries()) continue;
            List<String> pulls = new ArrayList<>();
            for (BlockPos p : b.segments()) {
                BlockState f = world.getBlockState(p.above());
                if (f.getBlock() instanceof BeltFunnelBlock && !pushes(p.above(), f)) pulls.add(what(p.above()));
            }
            String belt = "the belt from " + xyz(b.segments().get(0)) + " to " + xyz(b.segments().get(b.segments().size() - 1))
                    + (b.rpm() == 0 ? "" : " (it runs " + way(b) + ")");
            if (pulls.size() >= 2) faults.add("nothing puts items on " + belt + ": " + String.join(" and ", pulls) + " both take items off it. "
                    + "The funnel at the store that feeds the belt has to be shape=pushing (a funnel placed normally; shape=pulling is one placed "
                    + "while sneaking)");
            else if (!pulls.isEmpty() && unused(b, true) != null) faults.add("nothing puts items on " + belt + ": " + what(unused(b, true)) + " stands at it, "
                    + "but no funnel moves its items onto it. Put a funnel with its back to that store on top of the belt (shape=pushing, or "
                    + "shape=retracted when the belt runs straight away from the store)");
            else notes.add("nothing here puts items on " + belt + "; it only carries what the player or something outside the model drops on it"
                    + (pulls.isEmpty() ? "" : " (" + pulls.get(0) + " takes items off it)"));
        }
    }

    /** A store touching the space right over this belt that nothing fills ({@code full}: it may feed other belts), or null. */
    private BlockPos unused(Belt b, boolean full) {
        for (BlockPos p : b.segments())
            for (Direction d : Direction.values()) {
                BlockPos q = p.above().relative(d);
                String id = id(world.getBlockState(q));
                if ((id.contains("chest") || id.contains("barrel") || id.endsWith("item_vault")) && OutputCheck.holdsItems(world, q)
                        && !gets.contains(store(q)) && (full || !gives.contains(store(q))) && !joined(b, store(q))) return q;
            }
        return null;
    }

    /** Whether a funnel standing on this belt already has its back to that store: then its own fault is told, not a missing one. */
    private boolean joined(Belt b, BlockPos store) {
        for (BlockPos p : b.segments()) {
            BlockState f = world.getBlockState(p.above());
            if (f.getBlock() instanceof BeltFunnelBlock && store(p.above().relative(f.getValue(BeltFunnelBlock.HORIZONTAL_FACING).getOpposite())).equals(store))
                return true;
        }
        return false;
    }

    private void stores() {
        List<String> in = new ArrayList<>(), out = new ArrayList<>(), idle = new ArrayList<>();
        Set<BlockPos> seen = new HashSet<>();
        for (Map.Entry<BlockPos, BlockState> e : cells.entrySet()) {
            String id = id(e.getValue());
            if (!(id.contains("chest") || id.contains("barrel") || id.endsWith("item_vault")) || !OutputCheck.holdsItems(world, e.getKey())) continue;
            BlockPos s = store(e.getKey());
            if (!seen.add(s)) continue;
            (gives.contains(s) ? gets.contains(s) ? out : in : gets.contains(s) ? out : idle).add(what(s));
        }
        if (!in.isEmpty()) notes.add("the player fills " + String.join(" and ", in));
        if (!out.isEmpty()) notes.add("finished items collect in " + String.join(" and ", out));
        if (!idle.isEmpty() && !(gives.isEmpty() && gets.isEmpty())) notes.add("nothing goes in or out of " + String.join(" and ", idle));
    }

    /** One position for both halves of a double chest or every block of a vault. */
    private BlockPos store(BlockPos p) {
        BlockState s = world.getBlockState(p);
        if (s.getBlock() instanceof ChestBlock && s.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
            BlockPos other = p.relative(ChestBlock.getConnectedDirection(s));
            if (world.getBlockState(other).getBlock() == s.getBlock() && other.compareTo(p) < 0) return other;
        }
        if (id(s).endsWith("item_vault")) {
            BlockPos q = p;
            for (Direction d : new Direction[] {Direction.WEST, Direction.DOWN, Direction.NORTH})
                while (id(world.getBlockState(q.relative(d))).endsWith("item_vault")) q = q.relative(d);
            return q;
        }
        return p.immutable();
    }

    /** Whether a loose item landing in this block goes somewhere: a hopper, an open chute, a depot, a funnel facing up. */
    private boolean takesDrops(BlockPos p) {
        BlockState s = world.getBlockState(p);
        if (s.getBlock() instanceof HopperBlock || AbstractChuteBlock.isChute(s)) return true;
        if (FunnelBlock.isFunnel(s) && !(s.getBlock() instanceof BeltFunnelBlock) && !s.getValue(FunnelBlock.EXTRACTING)) return true;
        String id = id(s);
        return id.equals("create:depot") || id.equals("create:basin") || id.equals("create:crushing_wheel") || id.equals("create:item_drain")
                || id.equals("create:mechanical_saw") || id.equals("create:millstone") || id.equals("minecraft:water") || id.equals("create:weighted_ejector");
    }

    // ---------- words ----------

    private String what(BlockPos p) {
        BlockState s = world.getBlockState(p);
        return (s.isAir() ? "nothing" : id(s)) + " at " + xyz(p);
    }

    private static String way(Belt b) {
        return b.way().getName();
    }

    private static String side(Direction d) {
        return d == Direction.UP ? "top" : d == Direction.DOWN ? "bottom" : d.getName();
    }

    static String type(FanProcessingType t) {
        if (t == null) return "plain air";
        var id = com.simibubi.create.api.registry.CreateBuiltInRegistries.FAN_PROCESSING_TYPE.getKey(t);
        return id == null ? "unknown air" : id.getPath().replace('_', ' ') + " air";
    }

    private static String id(BlockState s) {
        return BuiltInRegistries.BLOCK.getKey(s.getBlock()).toString();
    }

    private static String xyz(BlockPos p) {
        return p.getX() + "," + p.getY() + "," + p.getZ();
    }

    private static String trim(float v) {
        return v == Math.rint(v) ? String.valueOf((long) v) : String.format(Locale.ROOT, "%.1f", v);
    }
}
