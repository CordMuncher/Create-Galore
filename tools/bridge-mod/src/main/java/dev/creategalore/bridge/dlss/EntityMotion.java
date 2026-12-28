package dev.creategalore.bridge.dlss;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.WeakHashMap;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import net.irisshaders.iris.shadows.ShadowRenderingState;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaterniondc;
import org.joml.Vector3dc;
import org.joml.Vector3f;
import org.lwjgl.system.MemoryUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * DLAA motion vectors for what the game draws vertex by vertex every frame: entities (mobs, players and their armor,
 * dropped items, GeckoLib's models), block entities (chest lids, bells) and the hand. Their vertices are worked out on
 * the CPU, so no matrix in the shader knows where they were last frame; the vertices themselves carry it.
 *
 * Iris's entity vertex format gets one more attribute, cg_prev_pos at {@link #LOCATION} (see the Iris format mixin),
 * written for every vertex. While one thing draws, its vertices are counted in the order they are written: a thing
 * draws its model in the same order every frame, so its vertex n now is its vertex n last frame. w says what xyz is:
 * {@link #WORLD}, last frame's position relative to the camera now, in the same space as the vertex (entities and
 * block entities are drawn relative to the camera); {@link #HAND}, last frame's position in the vertex's own space
 * with this frame's model-view (the hand moves with the camera, its bobbing is in the model-view); 0, not known (not
 * drawn last frame, more vertices than last frame, a jump), which leaves it to the pack's reprojection. The patched
 * pack only takes exactly 2 or 3, so a vertex nobody wrote (left over memory) is never taken.
 *
 * A model's cubes (vanilla's, Sodium's and Entity Model Features') are counted each on its own within the thing that
 * draws them ({@link #cube}): a part shown or hidden (Fresh Animations' blinking eyes, a sheared sheep) changes how
 * many vertices come before the rest of the model, and counted together every vertex after it would be matched to
 * another one's place last frame, a motion of up to a block for that frame.
 *
 * A cube's vertices never change, only the pose it is drawn with. So nothing is kept for each of its vertices: the pose
 * is kept, and the way from this frame's pose back to last frame's takes all of them to where they were. A cube whose
 * pose stands still in the world (a closed chest, a sign, a mob waiting for something) needs no motion of its own: its
 * vertices say not known, and the pack's reprojection gives them the camera's, which is the same thing. A base is full of
 * those. It is asked anew every frame against the frame before, so the frame a lid starts to lift already carries its motion.
 */
public final class EntityMotion {
    public static final String ATTRIBUTE = "cg_prev_pos";
    /** The attribute's index in Iris's entity format, which is its attribute location; the patched pack declares it there. */
    public static final int LOCATION = 9;
    static final float WORLD = 2.0f;
    static final float HAND = 3.0f;
    /**
     * What a ship's block entities draw in the blocks' vertex format (steering wheels, levers and most of Create's models)
     * can't get the attribute: Iris, Sodium and Colorwheel all count on that format's size. Its mc_Entity has a second
     * number, though, which the patched pack doesn't use otherwise: it gets this plus the ship's number (see
     * {@link ObjectMotion#ship}), and only while a pack takes motion vectors. Iris itself writes -1 or a block entity's
     * id from block.properties there, which are never this large. Letters say it as the item they are part of ({@link #tag}).
     */
    static final int SHIP_TAG = 22000;
    /** Blocks between frames: a vertex further from where it was is not the same vertex. */
    private static final float MAX_JUMP = 4.0f;
    private static final Logger LOG = LoggerFactory.getLogger("create_galore_bridge");

    /** Written into vertices by the BufferBuilder mixin, which the format only takes this attribute with. */
    public interface Writer {}

    /** A model cube (the ModelPart.Cube mixin): how many vertices it draws. */
    public interface Cube {
        int create_galore_bridge$vertices();
    }

    private static VertexFormatElement element;
    private static boolean usable;
    private static boolean checked;

    private static long frame;
    private static boolean tracking;
    private static boolean cameraKnown;
    private static double camX;
    private static double camY;
    private static double camZ;
    private static float camDX;
    private static float camDY;
    private static float camDZ;

    private static final Map<Object, Track> TRACKS = new WeakHashMap<>();
    private static final Object HAND_KEY = new Object();
    private static final int MAX_DEPTH = 8;
    private static final Track[] STACK = new Track[MAX_DEPTH];
    private static final boolean[] STACK_HAND = new boolean[MAX_DEPTH];
    private static final boolean[] STACK_SHADOW_PLAYER = new boolean[MAX_DEPTH];
    private static final int[] STACK_SHIP = new int[MAX_DEPTH];
    private static int depth;
    private static Track current;
    /** The number of the moving ship whose block entity draws now, 0 for none. */
    private static int ship;
    /** How many vertices of the cube drawing now within current are still to come. */
    private static int cubeLeft;
    /** The hand's cube drawing now: the hand moves in its own space, so its cubes keep their vertices. */
    private static Track cubeTrack;
    /** The cube drawing now moved in the world, and {@link #BACK} takes its vertices to where they were. */
    private static boolean cubeMoved;
    private static final Matrix4f BACK = new Matrix4f();
    private static final Matrix4f BEFORE = new Matrix4f();
    /**
     * A cube stands still if it moved by less than this part of its distance, a few hundredths of a pixel at most: more than
     * rounding makes of a position relative to a flying camera, and less than anyone could see.
     */
    private static final float STILL = 1.0e-5f;
    private static boolean handSpace;
    /** dlaaCubeMotion (testing): false counts a model's cubes together with the rest, as before. */
    private static boolean cubes = true;
    /** The shadow pass draws the camera's own entity (counted for the hand watch). */
    private static boolean shadowPlayer;
    private static final Matrix4f HAND_VIEW = new Matrix4f();
    private static final Matrix4f HAND_VIEW_INVERSE = new Matrix4f();
    private static final Vector3f VEC = new Vector3f();

    private EntityMotion() {}

    /**
     * Iris's entity format is being built: the element to add to it, or null if this Bridge cannot fill it (then the
     * format stays as Iris has it, since a vertex missing an element stops the game).
     */
    public static VertexFormatElement element() {
        if (element == null && Writer.class.isAssignableFrom(BufferBuilder.class)) {
            int id = 0;
            while (id < 32 && VertexFormatElement.byId(id) != null) {
                id++;
            }
            if (id < 32) {
                element = VertexFormatElement.register(id, 0, VertexFormatElement.Type.FLOAT, VertexFormatElement.Usage.GENERIC, 4);
            } else {
                LOG.warn("DLAA: no vertex attribute left for entity motion, entities keep the camera's motion");
            }
        }
        return element;
    }

    /** The attribute's element once Iris's entity format has it, else null. */
    public static VertexFormatElement formatElement() {
        return element;
    }

    /** The display settings were read: whether cubes are counted on their own (dlaaCubeMotion, testing). */
    static void cubes(boolean on) {
        cubes = on;
    }

    /** Start of a level frame (see {@link Dlss#beginFrame}): tracks this frame if DLAA hands over motion of its own. */
    static void beginFrame(boolean active, Vec3 camera) {
        frame++;
        if (!checked && element != null) {
            checked = true;
            int index = net.irisshaders.iris.vertices.IrisVertexFormats.ENTITY.getElements().indexOf(element);
            usable = index == LOCATION;
            if (!usable) {
                LOG.warn("DLAA: entity motion attribute at {} instead of {}, entities keep the camera's motion", index, LOCATION);
            }
        }
        tracking = active && usable && Dlss.objectMotion();
        if (cameraKnown) {
            camDX = (float) (camX - camera.x);
            camDY = (float) (camY - camera.y);
            camDZ = (float) (camZ - camera.z);
        }
        camX = camera.x;
        camY = camera.y;
        camZ = camera.z;
        cameraKnown = true;
        depth = 0;
        current = null;
        cubeTrack = null;
        cubeLeft = 0;
        cubeMoved = false;
        shadowPlayer = false;
        ship = 0;
        HandWatch.beginFrame(camera);
    }

    /** End of the level frame: what draws after (screens, the inventory's player) is not tracked. */
    static void endFrame() {
        tracking = false;
        depth = 0;
        current = null;
        cubeTrack = null;
        cubeLeft = 0;
        cubeMoved = false;
        ship = 0;
    }

    /** An entity or block entity starts drawing (relative to the camera). Pair with {@link #end()}. */
    public static void begin(Object thing) {
        push(thing, false);
    }

    /**
     * The block entity that just started drawing ({@link #begin}) is on {@code on}, a ship at this pose (see
     * {@link ObjectMotion#beginShipDraw}): what it draws in the blocks' vertex format goes with the ship.
     */
    public static void onShip(Object on, Vector3dc position, Quaterniondc orientation, Vector3dc rotationPoint) {
        if (current != null && RenderSystem.isOnRenderThread()) {
            ship = ObjectMotion.ship(on, position, orientation, rotationPoint, camX, camY, camZ);
        }
    }

    /** Whether what draws now is on a moving ship, so that {@link #tag} has something to write. */
    public static boolean tagged() {
        return ship > 0 && RenderSystem.isOnRenderThread();
    }

    /**
     * Writes the ship's number into a vertex Iris has filled: into its mc_Entity at {@code block} if it is in the blocks'
     * format, or as the item it is part of (iris_Entity's third number, at {@code entity} + 4) if it is in the entities'
     * or the letters' and is no part of an item. The other one is negative. See {@link #SHIP_TAG}.
     */
    public static void tag(long vertex, int block, int entity) {
        if (block >= 0) {
            MemoryUtil.memPutShort(vertex + block + 2, (short) (SHIP_TAG + ship));
        } else if (entity >= 0 && MemoryUtil.memGetShort(vertex + entity + 4) <= 0) {
            MemoryUtil.memPutShort(vertex + entity + 4, (short) (SHIP_TAG + ship));
        }
    }

    /** Where {@code element} is in a vertex of this format, -1 if it has none. */
    public static int offset(VertexFormat format, VertexFormatElement element) {
        return format.contains(element) ? format.getOffset(element) : -1;
    }

    /**
     * The hand starts drawing (the solid and the translucent pass each draw all of it), with {@code light} (packed).
     * Pair with {@link #end()}.
     */
    public static void beginHand(int light) {
        push(HAND_KEY, true);
        if (current != null && handSpace) {
            HAND_VIEW.set(RenderSystem.getModelViewMatrix());
            HAND_VIEW.invert(HAND_VIEW_INVERSE);
        }
        HandWatch.handPass(light, current != null && handSpace ? current.drawnBefore : -1);
    }

    private static void push(Object key, boolean hand) {
        if (!RenderSystem.isOnRenderThread()) {
            return;
        }
        if (depth < MAX_DEPTH) {
            STACK[depth] = current;
            STACK_HAND[depth] = handSpace;
            STACK_SHADOW_PLAYER[depth] = shadowPlayer;
            STACK_SHIP[depth] = ship;
        }
        depth++;
        ship = 0;
        cubeTrack = null;
        cubeLeft = 0;
        cubeMoved = false;
        boolean shadows = ShadowRenderingState.areShadowsCurrentlyBeingRendered();
        if (shadows && HandWatch.on() && key == net.minecraft.client.Minecraft.getInstance().getCameraEntity()) {
            HandWatch.shadowPlayerDraw();
            shadowPlayer = true;
        }
        if (!tracking || depth > MAX_DEPTH || shadows) {
            current = null;
            return;
        }
        Track track = TRACKS.computeIfAbsent(key, k -> new Track());
        if (track.enter(frame) && HandWatch.on()) {
            HandWatch.countChange();
        }
        current = track;
        handSpace = hand;
    }

    public static void end() {
        if (depth == 0 || !RenderSystem.isOnRenderThread()) {
            return;
        }
        depth--;
        cubeTrack = null;
        cubeLeft = 0;
        cubeMoved = false;
        if (depth < MAX_DEPTH) {
            current = STACK[depth];
            handSpace = STACK_HAND[depth];
            shadowPlayer = STACK_SHADOW_PLAYER[depth];
            ship = STACK_SHIP[depth];
            STACK[depth] = null;
        } else {
            current = null;
            shadowPlayer = false;
            ship = 0;
        }
    }

    /**
     * A model cube starts drawing its {@code vertices} vertices with {@code pose} (the cube mixins): they are matched on
     * their own, within what draws now, to this cube last frame.
     */
    public static void cube(Object cube, int vertices, Matrix4f pose) {
        if (!cubes || current == null || !RenderSystem.isOnRenderThread()) {
            return;
        }
        cubeLeft = vertices;
        if (handSpace) {
            Track track = current.handCubes.computeIfAbsent(cube, k -> new Track());
            track.enter(frame);
            cubeTrack = track;
            return;
        }
        int before = current.poses.add(cube, pose);
        cubeMoved = before >= 0 && moved(current.poses.last, 12 * before, pose);
    }

    /**
     * Whether a cube drawn with {@code pose} now, and with the one at {@code i} of {@code last} last frame, moved in the
     * world. If so, {@link #BACK} takes a vertex relative to the camera now to where it was, relative to the camera now.
     */
    private static boolean moved(float[] last, int i, Matrix4f pose) {
        float x = last[i + 9] + camDX;
        float y = last[i + 10] + camDY;
        float z = last[i + 11] + camDZ;
        float dx = x - pose.m30();
        float dy = y - pose.m31();
        float dz = z - pose.m32();
        float turned = Math.abs(last[i] - pose.m00()) + Math.abs(last[i + 1] - pose.m01()) + Math.abs(last[i + 2] - pose.m02())
                + Math.abs(last[i + 3] - pose.m10()) + Math.abs(last[i + 4] - pose.m11()) + Math.abs(last[i + 5] - pose.m12())
                + Math.abs(last[i + 6] - pose.m20()) + Math.abs(last[i + 7] - pose.m21()) + Math.abs(last[i + 8] - pose.m22());
        float far = Math.max(0.25f, Math.abs(x) + Math.abs(y) + Math.abs(z));
        if (Math.abs(dx) + Math.abs(dy) + Math.abs(dz) + turned <= STILL * far) {
            return false;
        }
        if (dx * dx + dy * dy + dz * dz > MAX_JUMP * MAX_JUMP) {
            return false;
        }
        BEFORE.set(last[i], last[i + 1], last[i + 2], 0.0f, last[i + 3], last[i + 4], last[i + 5], 0.0f,
                last[i + 6], last[i + 7], last[i + 8], 0.0f, x, y, z, 1.0f);
        BEFORE.mulAffine(BACK.set(pose).invertAffine(), BACK);
        // A part squashed flat, or to a point, has no way back: it goes with its pivot.
        if (!(Math.abs(BACK.m00()) + Math.abs(BACK.m01()) + Math.abs(BACK.m02()) + Math.abs(BACK.m10()) + Math.abs(BACK.m11())
                + Math.abs(BACK.m12()) + Math.abs(BACK.m20()) + Math.abs(BACK.m21()) + Math.abs(BACK.m22()) < 16.0f)) {
            BACK.translation(dx, dy, dz);
        }
        return true;
    }

    /** Where a vertex at x, y, z of the cube drawing now was (see {@link #cube}). */
    private static void writeCube(long pointer, float x, float y, float z) {
        if (cubeMoved) {
            put(pointer, BACK.m00() * x + BACK.m10() * y + BACK.m20() * z + BACK.m30(),
                    BACK.m01() * x + BACK.m11() * y + BACK.m21() * z + BACK.m31(),
                    BACK.m02() * x + BACK.m12() * y + BACK.m22() * z + BACK.m32(), WORLD);
        } else {
            unknown(pointer);
        }
    }

    /** Writes the attribute at {@code pointer} for a vertex at x, y, z (as written to the buffer). */
    public static void write(long pointer, float x, float y, float z) {
        if (shadowPlayer && RenderSystem.isOnRenderThread()) {
            HandWatch.shadowPlayerVertex(x, y, z);
        }
        Track track = current;
        // Another thread building a buffer in this format (a mod baking a model) is no part of what draws now.
        if (track == null || !RenderSystem.isOnRenderThread()) {
            unknown(pointer);
            return;
        }
        track.drawn++;
        if (cubeLeft > 0) {
            cubeLeft--;
            if (!handSpace) {
                writeCube(pointer, x, y, z);
                return;
            }
            track = cubeTrack;
        }
        if (handSpace) {
            HAND_VIEW.transformPosition(x, y, z, VEC);
            int i = track.add(VEC.x, VEC.y, VEC.z);
            if (i >= track.lastCount) {
                HandWatch.handVertex(false, 0.0f);
                unknown(pointer);
                return;
            }
            if (HandWatch.on()) {
                float mx = VEC.x - track.last[3 * i];
                float my = VEC.y - track.last[3 * i + 1];
                float mz = VEC.z - track.last[3 * i + 2];
                HandWatch.handVertex(true, (float) Math.sqrt(mx * mx + my * my + mz * mz));
            }
            HAND_VIEW_INVERSE.transformPosition(track.last[3 * i], track.last[3 * i + 1], track.last[3 * i + 2], VEC);
            put(pointer, VEC.x, VEC.y, VEC.z, HAND);
            return;
        }
        int i = track.add(x, y, z);
        if (i >= track.lastCount) {
            unknown(pointer);
            return;
        }
        float px = track.last[3 * i] + camDX;
        float py = track.last[3 * i + 1] + camDY;
        float pz = track.last[3 * i + 2] + camDZ;
        float dx = px - x;
        float dy = py - y;
        float dz = pz - z;
        if (dx * dx + dy * dy + dz * dz > MAX_JUMP * MAX_JUMP) {
            unknown(pointer);
            return;
        }
        put(pointer, px, py, pz, WORLD);
    }

    /**
     * {@link #write} for {@code count} vertices in a row, from {@code vertex} on, {@code stride} bytes apart, each with
     * its position first and the attribute {@code offset} bytes in. The usual case (an entity or block entity that was
     * drawn last frame too) goes through in one loop.
     */
    public static void writeAll(long vertex, int offset, int stride, int count) {
        boolean render = RenderSystem.isOnRenderThread();
        Track thing = render ? current : null;
        if (thing == null || handSpace || shadowPlayer) {
            for (int i = 0; i < count; i++, vertex += stride) {
                if (thing == null && !(shadowPlayer && render)) {
                    unknown(vertex + offset);
                } else {
                    write(vertex + offset, MemoryUtil.memGetFloat(vertex), MemoryUtil.memGetFloat(vertex + 4), MemoryUtil.memGetFloat(vertex + 8));
                }
            }
            return;
        }
        thing.drawn += count;
        // First the cube's own vertices, then the rest as the thing's.
        for (; cubeLeft > 0 && count > 0; cubeLeft--, count--, vertex += stride) {
            writeCube(vertex + offset, MemoryUtil.memGetFloat(vertex), MemoryUtil.memGetFloat(vertex + 4), MemoryUtil.memGetFloat(vertex + 8));
        }
        if (count > 0) {
            thing.writeWorld(vertex, offset, stride, count);
        }
    }

    private static void unknown(long pointer) {
        put(pointer, 0.0f, 0.0f, 0.0f, 0.0f);
    }

    private static void put(long pointer, float x, float y, float z, float w) {
        MemoryUtil.memPutFloat(pointer, x);
        MemoryUtil.memPutFloat(pointer + 4, y);
        MemoryUtil.memPutFloat(pointer + 8, z);
        MemoryUtil.memPutFloat(pointer + 12, w);
    }

    /** One thing's (or one of the hand's cubes') vertex positions this frame and last frame, in drawing order. */
    private static final class Track {
        /** Frames between sweeps of the hand's cubes. */
        private static final long PRUNE_EVERY = 64;
        private long frame = Long.MIN_VALUE;
        private long pruned;
        float[] now = new float[3 * 64];
        int nowCount;
        float[] last = new float[3 * 64];
        int lastCount;
        /** Its cubes, each matched on its own (see {@link #cube}). */
        final Poses poses = new Poses();
        /** The same for the hand's, which keep their vertices. */
        final Map<Object, Track> handCubes = new IdentityHashMap<>(0);
        /** Vertices it drew this frame and last, cubes' included (for the hand watch). */
        int drawn;
        int drawnBefore = -1;

        /**
         * Drawn again in the same frame (the hand's two passes, a mod drawing it twice): carries on counting. True if it
         * drew a different number of vertices last frame than the frame before.
         */
        boolean enter(long current) {
            if (frame == current) {
                return false;
            }
            // Forget cubes it no longer draws. Their positions are no use after a frame away (see consecutive below), and
            // some models are built anew while the game runs, so every cube object ever drawn piled up here: on a long
            // session the tracks, their cubes and the cubes' vertices took over 6 GB and the heap ran full.
            if (current - pruned >= PRUNE_EVERY) {
                pruned = current;
                if (!handCubes.isEmpty()) {
                    handCubes.values().removeIf(t -> t.frame < current - 1);
                }
            }
            boolean consecutive = frame == current - 1;
            boolean changed = consecutive && drawnBefore >= 0 && drawn != drawnBefore;
            drawnBefore = consecutive ? drawn : -1;
            drawn = 0;
            float[] swap = last;
            last = now;
            now = swap;
            lastCount = consecutive ? nowCount : 0;
            nowCount = 0;
            poses.enter(consecutive);
            frame = current;
            return changed;
        }

        /** {@code count} vertices relative to the camera (see {@link EntityMotion#writeAll}). */
        void writeWorld(long vertex, int offset, int stride, int count) {
            int first = 3 * nowCount;
            nowCount += count;
            if (first + 3 * count > now.length) {
                now = java.util.Arrays.copyOf(now, Math.max(now.length * 2, first + 3 * count));
            }
            float[] to = now;
            float[] from = last;
            int known = 3 * lastCount;
            for (int i = first, end = first + 3 * count; i < end; i += 3, vertex += stride) {
                float x = MemoryUtil.memGetFloat(vertex);
                float y = MemoryUtil.memGetFloat(vertex + 4);
                float z = MemoryUtil.memGetFloat(vertex + 8);
                to[i] = x;
                to[i + 1] = y;
                to[i + 2] = z;
                if (i < known) {
                    float px = from[i] + camDX;
                    float py = from[i + 1] + camDY;
                    float pz = from[i + 2] + camDZ;
                    float dx = px - x;
                    float dy = py - y;
                    float dz = pz - z;
                    if (!(dx * dx + dy * dy + dz * dz > MAX_JUMP * MAX_JUMP)) {
                        put(vertex + offset, px, py, pz, WORLD);
                        continue;
                    }
                }
                unknown(vertex + offset);
            }
        }

        int add(float x, float y, float z) {
            int i = nowCount++;
            if (3 * i + 3 > now.length) {
                now = java.util.Arrays.copyOf(now, Math.max(now.length * 2, 3 * i + 3));
            }
            now[3 * i] = x;
            now[3 * i + 1] = y;
            now[3 * i + 2] = z;
            return i;
        }
    }

    /**
     * The cubes one thing draws, in drawing order, this frame and last frame, each with its pose (its first three rows,
     * column by column). A model draws the same cubes in the same order nearly every frame, so a cube is nearly always
     * the next one of last frame's, and no map is needed to find it.
     */
    private static final class Poses {
        private Object[] nowCubes = new Object[0];
        private float[] now = new float[0];
        private int nowCount;
        private Object[] lastCubes = new Object[0];
        float[] last = new float[0];
        private int lastCount;
        /** The place in last frame's order after the cube matched last. */
        private int next;

        /** A new frame; {@code consecutive} if the thing was drawn last frame too. */
        void enter(boolean consecutive) {
            // What was last frame's becomes this frame's to fill. Its cubes are let go: some models are built anew while
            // the game runs, and would be held for as long as their mob lives.
            java.util.Arrays.fill(lastCubes, 0, lastCount, null);
            Object[] cubes = lastCubes;
            lastCubes = nowCubes;
            nowCubes = cubes;
            float[] poses = last;
            last = now;
            now = poses;
            lastCount = nowCount;
            nowCount = 0;
            next = 0;
            if (!consecutive) {
                java.util.Arrays.fill(lastCubes, 0, lastCount, null);
                lastCount = 0;
            }
        }

        /** A cube draws with {@code pose}: which one of last frame's it is, -1 if it wasn't drawn then. */
        int add(Object cube, Matrix4f pose) {
            int i = nowCount++;
            if (i == nowCubes.length) {
                nowCubes = java.util.Arrays.copyOf(nowCubes, Math.max(8, 2 * i));
                now = java.util.Arrays.copyOf(now, 12 * nowCubes.length);
            }
            nowCubes[i] = cube;
            float[] to = now;
            i *= 12;
            to[i] = pose.m00();
            to[i + 1] = pose.m01();
            to[i + 2] = pose.m02();
            to[i + 3] = pose.m10();
            to[i + 4] = pose.m11();
            to[i + 5] = pose.m12();
            to[i + 6] = pose.m20();
            to[i + 7] = pose.m21();
            to[i + 8] = pose.m22();
            to[i + 9] = pose.m30();
            to[i + 10] = pose.m31();
            to[i + 11] = pose.m32();
            // Parts hidden since last frame are passed over; one shown anew isn't found and leaves the place as it is.
            int at = find(cube, next, lastCount);
            if (at < 0) {
                at = find(cube, 0, next);
            }
            if (at >= 0) {
                lastCubes[at] = null; // a cube drawn twice (an enchanted armour's shine) is matched to each in turn
                next = at + 1;
            }
            return at;
        }

        private int find(Object cube, int from, int to) {
            for (int i = from; i < to; i++) {
                if (lastCubes[i] == cube) {
                    return i;
                }
            }
            return -1;
        }
    }
}
