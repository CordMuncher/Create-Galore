package dev.creategalore.bridge.grid;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3dc;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

/**
 * Finds what {@link AirWash} hands on and follows it from frame to frame. Machines that blow report themselves each game
 * tick (see the *WashMixin classes); ships, trains and bodies are looked for among the level's own.
 */
public final class AirWashSources {
    /** How far from the camera things that push air count, and bodies. */
    private static final double AIR_REACH = 110.0, BODY_REACH = 28.0;
    /** A craft slower than this (blocks a second) hardly stirs the air. */
    private static final double CRAFT_SPEED = 2.0;
    /** How far over a screw's blades the water's surface may be for it to show (blocks). */
    private static final double SCREW_DEPTH = 2.5;
    /** How long a machine that says nothing more still counts (nanoseconds). */
    private static final long SILENT = 300_000_000L;
    /** How often it is looked up what a jet hits (nanoseconds). */
    private static final long HIT_EVERY = 100_000_000L;
    private static final double TAU = Math.PI * 2.0;

    private static final IdentityHashMap<Object, AirWashSource> known = new IdentityHashMap<>();
    private static final AirWashSource[] bestAir = new AirWashSource[AirWash.AIR];
    private static final AirWashSource[] bestBodies = new AirWashSource[AirWash.BODIES];

    private static final Vector3d at = new Vector3d(), way = new Vector3d();
    private static final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

    private AirWashSources() {
    }

    static void clear() {
        known.clear();
        java.util.Arrays.fill(bestAir, null); // the last look's, which would hold on to their world as well
        java.util.Arrays.fill(bestBodies, null);
    }

    /**
     * A machine that blows, each tick it does, on the client: key, the machine; in, its level; block, its block; the way
     * the air goes (in the machine's own level: a ship's own when it is on one); offset, how far along that way the
     * blades are from the block's middle; radius of the blades; speed of the air (blocks a second, 0 or more); farthest,
     * how far it gets at most (blocks).
     */
    public static void blows(Object key, Level in, BlockPos block, double wayX, double wayY, double wayZ, double offset,
            double radius, double speed, double farthest) {
        double length = Math.sqrt(wayX * wayX + wayY * wayY + wayZ * wayZ);
        double along = length > 1.0e-4 ? offset / length : 0.0;
        blows(key, in, block, block.getX() + 0.5 + wayX * along, block.getY() + 0.5 + wayY * along,
                block.getZ() + 0.5 + wayZ * along, wayX, wayY, wayZ, radius, speed, farthest);
    }

    /** The same for one whose jet starts at a place of its own (in the block's level). */
    public static void blows(Object key, Level in, BlockPos block, double x, double y, double z, double wayX, double wayY,
            double wayZ, double radius, double speed, double farthest) {
        if (!AirWash.wanted() || !(in instanceof ClientLevel level) || level != net.minecraft.client.Minecraft.getInstance().level) {
            return;
        }
        double length = Math.sqrt(wayX * wayX + wayY * wayY + wayZ * wayZ);
        if (!(length > 1.0e-4) || !(radius > 0.0) || !Double.isFinite(speed)) {
            return;
        }
        AirWashSource s = known.get(key);
        if (s == null) {
            if (speed < 1.0) {
                return;
            }
            s = new AirWashSource(key, AirWash.JET);
            known.put(key, s);
        }
        SubLevel on = Sable.HELPER.getContaining(level, block);
        s.ship = on instanceof ClientSubLevel ship ? ship : null;
        s.wayX = wayX / length;
        s.wayY = wayY / length;
        s.wayZ = wayZ / length;
        s.x = x;
        s.y = y;
        s.z = z;
        s.radius = radius;
        s.speed = speed;
        s.farthest = farthest;
        s.seen = System.nanoTime();
    }

    /** How far a jet carries: until it is down to a slow breeze, but no further than looks right. */
    private static double jetReach(double radius, double speed, double farthest) {
        double slows = (speed / 1.5 - 1.0) * radius / 0.2;
        double carries = 6.0 + 7.0 * radius + 0.35 * Math.max(speed - 25.0, 0.0); // a narrow, hard one (a rocket's) far
        return Math.max(Math.min(Math.min(slows, carries), Math.min(farthest, 48.0)), 1.0);
    }

    /** How far from its hull a craft stirs the air (blocks): further for a big one and a fast one. */
    static double craftBand(double halfLength, double halfWidth, double fast) {
        return 3.0 + 0.5 * Math.min(Math.min(halfLength, halfWidth), 8.0) + 0.08 * Math.min(fast, 30.0);
    }

    /** 20 times a second: which things count, and a place for each that comes in. */
    static void look(ClientLevel level, Vec3 camera, long now, AirWashSource[] slots) {
        java.util.Arrays.fill(bestAir, null);
        java.util.Arrays.fill(bestBodies, null);

        // Ships under way.
        List<ClientSubLevel> ships = SubLevelContainer.getContainer(level).getAllSubLevels();
        for (int i = 0; i < ships.size(); i++) {
            ClientSubLevel ship = ships.get(i);
            if (ship.isRemoved()) {
                continue;
            }
            BoundingBox3dc box = ship.boundingBox();
            double x = (box.minX() + box.maxX()) * 0.5, z = (box.minZ() + box.maxZ()) * 0.5;
            double across = Math.hypot(Mth.clamp(camera.x, box.minX(), box.maxX()) - camera.x,
                    Mth.clamp(camera.z, box.minZ(), box.maxZ()) - camera.z);
            if (across > AIR_REACH) {
                continue;
            }
            AirWashSource s = source(ship, AirWash.CRAFT);
            s.ship = ship;
            s.seen = now;
            double fast = speed(s, ship.logicalPose().position().x(), ship.logicalPose().position().z(), now);
            if (fast < CRAFT_SPEED || box.minY() > ground(level, x, z) + 1.0
                    + craftBand((box.maxX() - box.minX()) * 0.5, (box.maxZ() - box.minZ()) * 0.5, fast)) {
                continue; // too slow or too high
            }
            consider(s, across, bestAir);
        }

        // Trains and other machines on the move, and bodies.
        for (Entity e : level.entitiesForRendering()) {
            double across = Math.hypot(e.getX() - camera.x, e.getZ() - camera.z);
            if (across > AIR_REACH) {
                continue;
            }
            if (e instanceof AbstractContraptionEntity train) {
                if (train.getContraption() == null || train.getContraption().bounds == null || e.getVehicle() != null) {
                    continue;
                }
                AirWashSource s = source(e, AirWash.CRAFT);
                s.seen = now;
                if (speed(s, e.getX(), e.getZ(), now) >= CRAFT_SPEED) {
                    consider(s, across, bestAir);
                }
            } else if (across < BODY_REACH && Math.abs(e.getY() - camera.y) < BODY_REACH
                    && (e instanceof LivingEntity && !(e instanceof ArmorStand) || e instanceof Boat || e instanceof AbstractMinecart)
                    && e.getBbWidth() >= 0.4F && !e.isSpectator() && e.getVehicle() == null && !e.isUnderWater()) {
                AirWashSource s = source(e, AirWash.BODY);
                s.seen = now;
                consider(s, across - e.getBbWidth(), bestBodies);
            }
        }

        // What blows, unless it is up too high for any of it to reach what is below.
        for (Iterator<AirWashSource> all = known.values().iterator(); all.hasNext();) {
            AirWashSource s = all.next();
            boolean silent = now - s.seen > SILENT;
            s.wanted = false;
            if (silent && s.slot < 0) {
                all.remove();
            } else if (!silent && s.kind == AirWash.JET && s.speed >= 1.0) {
                place(s, 1.0F);
                double across = Math.hypot(at.x - camera.x, at.z - camera.z);
                if (across > AIR_REACH) {
                    continue;
                }
                // Under water it is a screw, which stirs the water above it. One that comes out of the water or goes in goes
                // out as the one and comes in as the other.
                pos.set(at.x, at.y + (s.wet ? -0.3 : 0.3), at.z);
                boolean wet = !level.getFluidState(pos).isEmpty();
                if (wet != s.wet) {
                    if (s.slot >= 0) {
                        continue;
                    }
                    s.wet = wet;
                }
                if (wet) {
                    if (depth(level) < s.radius + SCREW_DEPTH) {
                        consider(s, across / Math.sqrt(s.radius), bestAir);
                    }
                    continue;
                }
                double reach = jetReach(s.radius, s.speed, s.farthest);
                double endX = at.x + way.x * reach, endY = at.y + way.y * reach, endZ = at.z + way.z * reach;
                if (at.y - 2.0 * s.radius > ground(level, at.x, at.z) + 1.0
                        && endY - 1.9 * (s.radius + 0.2 * reach) > ground(level, endX, endZ) + 1.0) {
                    continue;
                }
                consider(s, across / Math.sqrt(s.radius), bestAir);
            }
        }

        settle(bestAir, slots, 0);
        settle(bestBodies, slots, AirWash.AIR);
    }

    /** How fast a craft goes over the ground (blocks a second), from where it was at the looks before, evened out. */
    private static double speed(AirWashSource s, double x, double z, long now) {
        double dt = (now - s.looked) * 1.0e-9;
        if (s.looked == 0L || dt > 5.0) {
            s.fast = 0.0;
        } else {
            double fast = Math.hypot(x - s.lookX, z - s.lookZ) / dt;
            s.fast += ((fast > 100.0 ? 0.0 : fast) - s.fast) * (1.0 - Math.exp(-dt / 0.3));
        }
        s.lookX = x;
        s.lookZ = z;
        s.looked = now;
        return s.fast;
    }

    private static AirWashSource source(Object key, int kind) {
        AirWashSource s = known.get(key);
        if (s == null) {
            s = new AirWashSource(key, kind);
            known.put(key, s);
        }
        return s;
    }

    /** Puts a thing among the best if it is one of them, nearest first (those in already count as a little nearer). */
    private static void consider(AirWashSource s, double distance, AirWashSource[] best) {
        s.score = Math.max(distance, 0.0) * (s.slot >= 0 ? 0.8 : 1.0);
        int i = best.length - 1;
        if (best[i] != null && best[i].score <= s.score) {
            return;
        }
        while (i > 0 && (best[i - 1] == null || best[i - 1].score > s.score)) {
            best[i] = best[i - 1];
            i--;
        }
        best[i] = s;
    }

    private static void settle(AirWashSource[] best, AirWashSource[] slots, int first) {
        for (AirWashSource s : best) {
            if (s == null) {
                break;
            }
            s.wanted = true;
            // A thing that waits for a place gets one when another has gone out.
            for (int i = first; s.slot < 0 && i < first + best.length; i++) {
                if (slots[i] == null) {
                    slots[i] = s;
                    s.slot = i;
                    s.fresh = true;
                    s.ease = 0.0;
                    s.hitLooked = 0L;
                }
            }
        }
    }

    /** How deep under the water's surface {@link #at} is (10 at most). */
    private static double depth(ClientLevel level) {
        int y = Mth.floor(at.y);
        for (int up = 0; up < 10; up++) {
            FluidState fluid = level.getFluidState(pos.set(at.x, y + up, at.z));
            if (fluid.isEmpty()) {
                return y + up - at.y;
            }
            if (level.getFluidState(pos.set(at.x, y + up + 1, at.z)).isEmpty()) {
                return y + up + fluid.getOwnHeight() - at.y;
            }
        }
        return 10.0;
    }

    /** The height of the ground (or the water, or a treetop) at a place. */
    private static double ground(ClientLevel level, double x, double z) {
        return level.getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(x), Mth.floor(z));
    }

    /** Where a jet starts and which way it goes, in the world, into {@link #at} and {@link #way}. */
    private static void place(AirWashSource s, float partial) {
        at.set(s.x, s.y, s.z);
        way.set(s.wayX, s.wayY, s.wayZ);
        if (s.ship != null) {
            Pose3dc pose = s.ship.renderPose(partial);
            pose.transformPosition(at);
            pose.transformNormal(way);
            way.normalize();
        }
    }

    /** A thing's state this frame, from last frame's. */
    static void follow(ClientLevel level, AirWashSource s, float partial, double dt, long now) {
        double[] v = s.now, was = s.was;
        double soft = s.ease * s.ease * (3.0 - 2.0 * s.ease);
        v[AirWashSource.STRENGTH] = soft;
        // How much of the way to a new value a frame goes, for what comes in steps.
        double quick = s.fresh ? 1.0 : 1.0 - Math.exp(-dt / 0.08), slow = s.fresh ? 1.0 : 1.0 - Math.exp(-dt / 0.2);
        switch (s.kind) {
            case AirWash.JET -> jet(level, s, v, was, partial, dt, now, quick, slow);
            case AirWash.CRAFT -> {
                if (s.key instanceof ClientSubLevel ship) {
                    craft(ship, v, was, partial, dt, slow);
                } else {
                    train((AbstractContraptionEntity) s.key, v, was, partial, dt, slow);
                }
            }
            default -> body((Entity) s.key, v, was, partial, dt, quick);
        }
    }

    private static void jet(ClientLevel level, AirWashSource s, double[] v, double[] was, float partial, double dt,
            long now, double quick, double slow) {
        if (s.ship != null && s.ship.isRemoved()) {
            System.arraycopy(was, 0, v, 0, AirWashSource.SIZE);
            v[AirWashSource.STRENGTH] = s.ease * s.ease * (3.0 - 2.0 * s.ease);
            return;
        }
        place(s, partial);
        v[0] = at.x;
        v[1] = at.y;
        v[2] = at.z;
        v[AirWashSource.WAY_X] = Mth.lerp(quick, was[AirWashSource.WAY_X], way.x);
        v[AirWashSource.WAY_Y] = Mth.lerp(quick, was[AirWashSource.WAY_Y], way.y);
        v[AirWashSource.WAY_Z] = Mth.lerp(quick, was[AirWashSource.WAY_Z], way.z);
        way.set(v[AirWashSource.WAY_X], v[AirWashSource.WAY_Y], v[AirWashSource.WAY_Z]);
        if (way.lengthSquared() < 1.0e-4) {
            way.set(0.0, 1.0, 0.0); // turned right round within a frame or two
        }
        way.normalize();
        v[AirWashSource.WAY_X] = way.x;
        v[AirWashSource.WAY_Y] = way.y;
        v[AirWashSource.WAY_Z] = way.z;
        double radius = v[AirWashSource.RADIUS] = Mth.lerp(quick, was[AirWashSource.RADIUS], s.radius);
        double speed = v[AirWashSource.SPEED] = Mth.lerp(quick, was[AirWashSource.SPEED], s.speed);
        double reach = v[AirWashSource.REACH] = jetReach(radius, speed, s.farthest);
        if (s.hitLooked == 0L || now - s.hitLooked >= HIT_EVERY) {
            s.hitLooked = now;
            if (s.wet) {
                s.hit = reach;
                s.ground = depth(level);
            } else {
                lookAhead(level, s, reach);
            }
        }
        double hit = v[AirWashSource.HIT] = Mth.lerp(slow, was[AirWashSource.HIT], s.hit);
        v[AirWashSource.GROUND] = Mth.lerp(slow, was[AirWashSource.GROUND], s.ground);
        if (s.wet) {
            // How far astern its stream has run: with the water it drives, and by the screw going on without it.
            double left = (was[0] - v[0]) * way.x + (was[1] - v[1]) * way.y + (was[2] - v[2]) * way.z;
            double ran = s.fresh || Math.abs(left) > 20.0 ? 0.0 : was[AirWashSource.PHASE] + 0.35 * Math.min(speed, 12.0) * dt + left;
            v[AirWashSource.PHASE] = ran - 8.0 * Math.floor(ran / 8.0);
            return;
        }
        // How far the rings over the ground have run: a third as fast as the air there, over a ring's width.
        double wide = radius + 0.2 * hit;
        double run = Mth.clamp(0.35 * speed * radius / wide, 2.5, 9.0) / (1.6 * wide + 2.0);
        v[AirWashSource.PHASE] = s.fresh ? 0.0 : (was[AirWashSource.PHASE] + TAU * run * dt) % TAU;
    }

    /**
     * How far the jet from {@link #at} along {@link #way} gets, and whether it ends on the ground: four lines, off its
     * middle (where a mast or the machine itself stands), of which the second longest counts.
     */
    private static void lookAhead(ClientLevel level, AirWashSource s, double reach) {
        double sideX, sideY = 0.0, sideZ;
        double flat = Math.hypot(way.x, way.z);
        if (flat > 1.0e-3) {
            sideX = -way.z / flat;
            sideZ = way.x / flat;
        } else {
            sideX = 1.0;
            sideZ = 0.0;
        }
        double upX = way.y * sideZ - way.z * sideY, upY = way.z * sideX - way.x * sideZ, upZ = way.x * sideY - way.y * sideX;
        double off = Math.max(0.7 * s.radius, 0.6);
        double limit = reach * 1.1 + 1.0;
        double longest = -1.0, second = -1.0;
        boolean longestTop = false, secondTop = false;
        for (int i = 0; i < 4; i++) {
            double a = (i & 1) == 0 ? off : -off, b = (i & 2) == 0 ? off : -off;
            double d = line(level, at.x + (sideX * a + upX * b) * 0.7071, at.y + (sideY * a + upY * b) * 0.7071,
                    at.z + (sideZ * a + upZ * b) * 0.7071, limit);
            if (d > longest) {
                second = longest;
                secondTop = longestTop;
                longest = d;
                longestTop = onTop;
            } else if (d > second) {
                second = d;
                secondTop = onTop;
            }
        }
        s.hit = second;
        s.ground = second >= limit || secondTop ? 1.0 : 0.0;
    }

    /** Whether the last {@link #line} ended on a block's top. */
    private static boolean onTop;

    /** How far a line from a place along {@link #way} gets through the world's own blocks before one stops it. */
    private static double line(ClientLevel level, double x, double y, double z, double limit) {
        int bx = Mth.floor(x), by = Mth.floor(y), bz = Mth.floor(z);
        int stepX = way.x > 0.0 ? 1 : -1, stepY = way.y > 0.0 ? 1 : -1, stepZ = way.z > 0.0 ? 1 : -1;
        double perX = Math.abs(way.x) > 1.0e-9 ? 1.0 / Math.abs(way.x) : 1.0e30;
        double perY = Math.abs(way.y) > 1.0e-9 ? 1.0 / Math.abs(way.y) : 1.0e30;
        double perZ = Math.abs(way.z) > 1.0e-9 ? 1.0 / Math.abs(way.z) : 1.0e30;
        double nextX = (stepX > 0 ? bx + 1 - x : x - bx) * perX;
        double nextY = (stepY > 0 ? by + 1 - y : y - by) * perY;
        double nextZ = (stepZ > 0 ? bz + 1 - z : z - bz) * perZ;
        double t = 0.0;
        onTop = false;
        while (t < limit) {
            pos.set(bx, by, bz);
            BlockState state = level.getBlockState(pos);
            if (!state.isAir() && (state.blocksMotion() || !state.getFluidState().isEmpty())) {
                return t;
            }
            onTop = false;
            if (nextX < nextY && nextX < nextZ) {
                t = nextX;
                nextX += perX;
                bx += stepX;
            } else if (nextY < nextZ) {
                t = nextY;
                nextY += perY;
                by += stepY;
                onTop = stepY < 0;
            } else {
                t = nextZ;
                nextZ += perZ;
                bz += stepZ;
            }
        }
        onTop = false;
        return limit;
    }

    private static void craft(ClientSubLevel ship, double[] v, double[] was, float partial, double dt, double soft) {
        BoundingBox3ic plot = ship.isRemoved() ? null : ship.getPlot().getBoundingBox();
        if (plot == null) {
            double strength = v[AirWashSource.STRENGTH];
            System.arraycopy(was, 0, v, 0, AirWashSource.SIZE);
            v[AirWashSource.STRENGTH] = strength;
            return;
        }
        Pose3dc pose = ship.renderPose(partial);
        at.set((plot.minX() + plot.maxX() + 1) * 0.5, (plot.minY() + plot.maxY() + 1) * 0.5, (plot.minZ() + plot.maxZ() + 1) * 0.5);
        pose.transformPosition(at);
        way.set(1.0, 0.0, 0.0);
        pose.transformNormal(way);
        double flat = Math.hypot(way.x, way.z);
        v[AirWashSource.WAY_X] = flat > 0.05 ? way.x / flat : 1.0;
        v[AirWashSource.WAY_Z] = flat > 0.05 ? way.z / flat : 0.0;
        v[AirWashSource.HALF_LENGTH] = (plot.maxX() + 1 - plot.minX()) * 0.5;
        v[AirWashSource.HALF_WIDTH] = (plot.maxZ() + 1 - plot.minZ()) * 0.5;
        v[AirWashSource.HALF_HEIGHT] = (plot.maxY() + 1 - plot.minY()) * 0.5;
        moves(v, was, at.x, at.y, at.z, dt, soft);
    }

    private static void train(AbstractContraptionEntity e, double[] v, double[] was, float partial, double dt, double soft) {
        AABB box = e.getContraption() == null ? null : e.getContraption().bounds;
        double strength = v[AirWashSource.STRENGTH];
        if (box == null || e.isRemoved()) {
            System.arraycopy(was, 0, v, 0, AirWashSource.SIZE);
            v[AirWashSource.STRENGTH] = strength;
            return;
        }
        // It goes along its longer side.
        double x = Mth.lerp(partial, e.xo, e.getX()), y = Mth.lerp(partial, e.yo, e.getY()), z = Mth.lerp(partial, e.zo, e.getZ());
        moves(v, was, x, y + (box.minY + box.maxY) * 0.5, z, dt, soft);
        double fast = Math.hypot(v[AirWashSource.MOVES_X], v[AirWashSource.MOVES_Z]);
        boolean turned = fast > 0.5;
        v[AirWashSource.WAY_X] = turned ? v[AirWashSource.MOVES_X] / fast : was[AirWashSource.WAY_X];
        v[AirWashSource.WAY_Z] = turned ? v[AirWashSource.MOVES_Z] / fast : was[AirWashSource.WAY_Z];
        v[AirWashSource.HALF_LENGTH] = Math.max(box.getXsize(), box.getZsize()) * 0.5;
        v[AirWashSource.HALF_WIDTH] = Math.min(box.getXsize(), box.getZsize()) * 0.5;
        v[AirWashSource.HALF_HEIGHT] = box.getYsize() * 0.5;
    }

    private static void body(Entity e, double[] v, double[] was, float partial, double dt, double quick) {
        moves(v, was, Mth.lerp(partial, e.xo, e.getX()), Mth.lerp(partial, e.yo, e.getY()), Mth.lerp(partial, e.zo, e.getZ()), dt, quick);
        v[AirWashSource.RADIUS] = e.getBbWidth() * 0.5;
        v[AirWashSource.HALF_HEIGHT] = e.getBbHeight() * 0.5;
    }

    /** Puts a thing at a place, with its speed from where it was last frame, smoothed a little. */
    private static void moves(double[] v, double[] was, double x, double y, double z, double dt, double soft) {
        double vx = was[AirWashSource.MOVES_X], vz = was[AirWashSource.MOVES_Z];
        boolean first = was[0] == 0.0 && was[1] == 0.0 && was[2] == 0.0;
        if (dt > 1.0e-5 && !first) {
            double toX = (x - was[0]) / dt, toZ = (z - was[2]) / dt;
            if (toX * toX + toZ * toZ > 100.0 * 100.0) {
                toX = toZ = 0.0; // a teleport, not a dash
            }
            vx += (toX - vx) * soft;
            vz += (toZ - vz) * soft;
        }
        v[0] = x;
        v[1] = y;
        v[2] = z;
        v[AirWashSource.MOVES_X] = vx;
        v[AirWashSource.MOVES_Z] = vz;
    }
}
