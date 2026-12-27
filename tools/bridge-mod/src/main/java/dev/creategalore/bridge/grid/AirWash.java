package dev.creategalore.bridge.grid;

import static org.lwjgl.opengl.GL11C.GL_TEXTURE_HEIGHT;
import static org.lwjgl.opengl.GL11C.GL_TEXTURE_WIDTH;
import static org.lwjgl.opengl.GL11C.GL_UNPACK_ALIGNMENT;
import static org.lwjgl.opengl.GL11C.GL_UNPACK_ROW_LENGTH;
import static org.lwjgl.opengl.GL11C.GL_UNPACK_SKIP_PIXELS;
import static org.lwjgl.opengl.GL11C.GL_UNPACK_SKIP_ROWS;
import static org.lwjgl.opengl.GL11C.GL_UNSIGNED_INT;
import static org.lwjgl.opengl.GL11C.glGetInteger;
import static org.lwjgl.opengl.GL11C.glPixelStorei;
import static org.lwjgl.opengl.GL15C.glBindBuffer;
import static org.lwjgl.opengl.GL21C.GL_PIXEL_UNPACK_BUFFER;
import static org.lwjgl.opengl.GL21C.GL_PIXEL_UNPACK_BUFFER_BINDING;
import static org.lwjgl.opengl.GL30C.GL_RED_INTEGER;
import static org.lwjgl.opengl.GL45C.glGetTextureLevelParameteri;
import static org.lwjgl.opengl.GL45C.glTextureSubImage2D;

import java.nio.IntBuffer;
import java.util.function.ToIntFunction;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.system.MemoryUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * What pushes the air near the camera, and who stands in the grass, for a shader pack whose plants and water move with
 * it: turning propellers and rotors (a ship's screws too), rocket thrusters and jets, fans (on ships or standing still), craft and trains that go
 * by low and fast, and players and animals. A pack whose palette image (cg_palette_img, see {@link WorldGrid}) is two
 * rows taller than the weather's row ({@link WeatherMap}) gets them in those rows; for any other pack nothing here runs.
 *
 * <p>At most {@link #AIR} things that push air and {@link #BODIES} bodies, the nearest (a bigger propeller counts as
 * nearer), each in a place of its own for as long as it is in, eased in and out so nothing pops. Which ones they are is
 * looked at 20 times a second; where they are and how hard they push, every frame. Nothing is allocated once a thing has
 * been seen, and with nothing about nothing is sent.
 *
 * <p>The rows (the pack's lib/wash.glsl reads them, and works out the push from the same reaches as {@link #mark}):
 * <ul>
 * <li>row {@link #ROW}: word 0 {@link #MARK}, 1..3 the block the places count from; from word 16 on the 32 entries as
 * they are now, 8 words each, then the same as they were last frame (what moves takes true motion vectors). Words 0..2 of
 * an entry are its place (floats, blocks), the rest pairs of halves by its kind (see {@link #write});</li>
 * <li>row {@link #ROW} + 1: a bit for each entry (0..15 air, 16..31 bodies) that reaches a column of 4 x 4 blocks, for 64
 * x 64 columns round the camera, each in the slot of its number modulo 64 (z * 64 + x).</li>
 * </ul>
 */
public final class AirWash {
    private static final Logger LOG = LoggerFactory.getLogger("create_galore_bridge");

    static final int ROW = WeatherMap.ROW + 1;
    static final int MARK = 0x43475731;
    static final int AIR = 16;
    static final int BODIES = 16;
    private static final int ENTRIES = AIR + BODIES;
    private static final int WORDS = 8;
    private static final int NOW = 16;
    private static final int LAST = NOW + ENTRIES * WORDS;
    private static final int HEAD = LAST + ENTRIES * WORDS;
    /** The columns' window: this many a side, 4 blocks each. */
    private static final int COLUMNS = 64;

    /** The kinds, as the pack knows them. */
    static final int JET = 1, CRAFT = 2, BODY = 3, SCREW = 4; // a screw is a jet under water

    /** How long a thing takes to come in or go out (seconds). */
    private static final double EASE = 0.4;
    /** How often it is looked at which things count (nanoseconds). */
    private static final long LOOK_EVERY = 50_000_000L;
    /** No frame for this long (nanoseconds): the pack no longer runs. */
    private static final long GONE = 5_000_000_000L;

    /** The pack's constants (lib/wash.glsl). */
    private static final double WIDENS = 0.2;

    private static final AirWashSource[] slots = new AirWashSource[ENTRIES];
    private static final int[] head = new int[HEAD];
    private static final int[] columns = new int[COLUMNS * COLUMNS];
    private static final int[] sentColumns = new int[COLUMNS * COLUMNS];

    private static int paletteTex;
    /** The Iris pipeline whose image that is (a reload makes a new one, whose images start with anything in them). */
    private static java.lang.ref.WeakReference<Object> owner = new java.lang.ref.WeakReference<>(null);
    private static boolean fits;
    private static boolean broken;
    private static ClientLevel level;
    private static long lastFrame, lastLook;
    private static boolean empty = true;
    private static IntBuffer upload;

    private AirWash() {
    }

    /** Whether the pack in use takes any of this: what reports itself ({@link AirWashSources}) needn't bother if not. */
    public static boolean wanted() {
        if (!fits || broken) {
            return false;
        }
        if (System.nanoTime() - lastFrame < GONE) {
            return true;
        }
        // Shaders were switched off: no frame comes by any more to let go of the machines that have gone.
        if (level != null) {
            forget();
        }
        return false;
    }

    /** The world the player was in is left: nothing here may hold on to it, whether a pack is running or not. */
    public static void leave() {
        forget();
    }

    /** At the start of each frame (see {@link WeatherMap#beginFrame}). */
    public static void beginFrame(Object pipeline, ToIntFunction<String> images) {
        if (broken) {
            return;
        }
        try {
            Minecraft mc = Minecraft.getInstance();
            int pal = images.applyAsInt(WorldGrid.PALETTE_IMAGE);
            if (pal == 0 || mc.level == null) {
                paletteTex = 0;
                fits = false;
                forget();
                return;
            }
            if (pal != paletteTex || owner.get() != pipeline) {
                paletteTex = pal;
                owner = new java.lang.ref.WeakReference<>(pipeline);
                fits = glGetTextureLevelParameteri(pal, 0, GL_TEXTURE_WIDTH) == BlockPalette.ROW
                        && glGetTextureLevelParameteri(pal, 0, GL_TEXTURE_HEIGHT) >= ROW + 2;
                forget();
                if (fits) {
                    java.util.Arrays.fill(columns, 0);
                    java.util.Arrays.fill(head, 0);
                    head[0] = MARK;
                    send(ROW, head, 0, HEAD);
                    send(ROW + 1, columns, 0, columns.length);
                    java.util.Arrays.fill(sentColumns, 0);
                    LOG.info("Air wash for the shader pack: {} things that push air, {} bodies", AIR, BODIES);
                }
            }
            if (!fits) {
                return;
            }
            if (mc.level != level) {
                forget();
                level = mc.level;
            }
            frame(mc);
        } catch (RuntimeException | LinkageError e) {
            // Another version of a mod, say, fails every time: not tried again. What was there last is taken out.
            broken = true;
            LOG.error("The air wash for the shader pack failed; it is off", e);
            if (paletteTex != 0) {
                java.util.Arrays.fill(columns, 0);
                send(ROW + 1, columns, 0, columns.length);
            }
        }
    }

    private static void forget() {
        AirWashSources.clear();
        java.util.Arrays.fill(slots, null);
        level = null;
    }

    private static void frame(Minecraft mc) {
        long now = System.nanoTime();
        double dt = Mth.clamp((now - lastFrame) * 1.0e-9, 0.0, 5.0);
        lastFrame = now;
        Vec3 camera = mc.gameRenderer.getMainCamera().getPosition();
        float partial = mc.getTimer().getGameTimeDeltaPartialTick(true);
        boolean paused = mc.isPaused();
        if (!paused && now - lastLook >= LOOK_EVERY) {
            lastLook = now;
            AirWashSources.look(level, camera, now, slots);
        }

        int bx = Mth.floor(camera.x), by = Mth.floor(camera.y), bz = Mth.floor(camera.z);
        boolean any = false;
        java.util.Arrays.fill(columns, 0);
        java.util.Arrays.fill(head, NOW, HEAD, 0);
        for (int i = 0; i < ENTRIES; i++) {
            AirWashSource s = slots[i];
            if (s == null) {
                continue;
            }
            if (s.ease <= 0.0 && !s.wanted && !s.fresh) {
                slots[i] = null; // out, and last frame already had nothing of it
                s.slot = -1;
                continue;
            }
            any = true;
            if (s.fresh) {
                java.util.Arrays.fill(s.now, 0.0); // whatever is left from the last time it was in
            }
            double[] swap = s.was;
            s.was = s.now;
            s.now = swap;
            if (paused) {
                System.arraycopy(s.was, 0, s.now, 0, s.now.length);
            } else {
                s.ease = Mth.clamp(s.ease + (s.wanted ? 1.0 : -1.0) * Math.min(dt, 0.25) / EASE, 0.0, 1.0);
                AirWashSources.follow(level, s, partial, dt, now);
            }
            if (s.fresh) {
                // It wasn't there last frame: as it is now, but without strength.
                System.arraycopy(s.now, 0, s.was, 0, s.now.length);
                s.was[AirWashSource.STRENGTH] = 0.0;
                s.fresh = false;
            }
            write(s, s.now, NOW + i * WORDS, bx, by, bz);
            write(s, s.was, LAST + i * WORDS, bx, by, bz);
            mark(s, s.now, 1 << i, bx, bz);
            mark(s, s.was, 1 << i, bx, bz);
        }
        if (!any && empty) {
            return;
        }
        empty = !any;
        head[1] = bx;
        head[2] = by;
        head[3] = bz;
        if (any) {
            send(ROW, head, 0, HEAD);
        }
        // Only the columns' rows that changed.
        int first = java.util.Arrays.mismatch(columns, sentColumns);
        if (first >= 0) {
            int last = columns.length - 1;
            while (columns[last] == sentColumns[last]) {
                last--;
            }
            send(ROW + 1, columns, first, last + 1 - first);
            System.arraycopy(columns, first, sentColumns, first, last + 1 - first);
        }
    }

    private static int halves(double a, double b) {
        return Float.floatToFloat16((float) a) & 0xffff | Float.floatToFloat16((float) b) << 16;
    }

    /** An entry's words from its state (see {@link AirWashSource}), its place counted from a block. */
    private static void write(AirWashSource s, double[] v, int at, int bx, int by, int bz) {
        double strength = v[AirWashSource.STRENGTH];
        head[at] = Float.floatToRawIntBits((float) (v[0] - bx));
        head[at + 1] = Float.floatToRawIntBits((float) (v[1] - by));
        head[at + 2] = Float.floatToRawIntBits((float) (v[2] - bz));
        switch (s.kind) {
            case JET -> {
                head[at + 3] = halves(v[AirWashSource.WAY_X], v[AirWashSource.WAY_Y]);
                head[at + 4] = halves(v[AirWashSource.WAY_Z], v[AirWashSource.RADIUS]);
                head[at + 5] = halves(v[AirWashSource.SPEED] * strength, v[AirWashSource.HIT]);
                head[at + 6] = halves(v[AirWashSource.REACH], v[AirWashSource.PHASE]);
                head[at + 7] = halves(v[AirWashSource.GROUND], s.wet ? SCREW : JET);
            }
            case CRAFT -> {
                head[at + 3] = halves(v[AirWashSource.WAY_X], v[AirWashSource.WAY_Z]);
                head[at + 4] = halves(v[AirWashSource.HALF_LENGTH], v[AirWashSource.HALF_WIDTH]);
                head[at + 5] = halves(v[AirWashSource.HALF_HEIGHT], 0.0);
                head[at + 6] = halves(v[AirWashSource.MOVES_X] * strength, v[AirWashSource.MOVES_Z] * strength);
                head[at + 7] = halves(0.0, CRAFT);
            }
            default -> {
                head[at + 3] = halves(v[AirWashSource.RADIUS], v[AirWashSource.HALF_HEIGHT] * 2.0);
                head[at + 4] = halves(strength, 0.0);
                head[at + 5] = halves(v[AirWashSource.MOVES_X], v[AirWashSource.MOVES_Z]);
                head[at + 7] = halves(0.0, BODY);
            }
        }
    }

    /** Marks the columns an entry reaches (never fewer than the pack's own reaches give it). */
    private static void mark(AirWashSource s, double[] v, int bit, int bx, int bz) {
        double strength = v[AirWashSource.STRENGTH];
        if (strength <= 0.0) {
            return;
        }
        double x = v[0], z = v[2];
        switch (s.kind) {
            case JET -> {
                double radius = v[AirWashSource.RADIUS], hit = v[AirWashSource.HIT];
                double end = Math.min(v[AirWashSource.REACH], hit + 1.0);
                double wx = v[AirWashSource.WAY_X], wz = v[AirWashSource.WAY_Z];
                double back = 1.5 * radius;
                capsule(x - wx * back, z - wz * back, x + wx * end, z + wz * end, 1.9 * (radius + WIDENS * end), bit, bx, bz);
                if (!s.wet && v[AirWashSource.GROUND] > 0.0 && v[AirWashSource.WAY_Y] < 0.0 && hit < v[AirWashSource.REACH]) {
                    double ring = Math.min(5.0 * (radius + WIDENS * hit) + 3.0, 26.0);
                    capsule(x + wx * hit, z + wz * hit, x + wx * hit, z + wz * hit, ring, bit, bx, bz);
                }
            }
            case CRAFT -> {
                double fast = Math.hypot(v[AirWashSource.MOVES_X], v[AirWashSource.MOVES_Z]) * strength;
                if (fast < 0.05) {
                    return;
                }
                double band = AirWashSources.craftBand(v[AirWashSource.HALF_LENGTH], v[AirWashSource.HALF_WIDTH], fast);
                double trail = Math.min(0.8 * fast, 20.0);
                double length = v[AirWashSource.HALF_LENGTH], width = v[AirWashSource.HALF_WIDTH];
                double hx = v[AirWashSource.WAY_X] * length, hz = v[AirWashSource.WAY_Z] * length;
                double tx = -v[AirWashSource.MOVES_X] * strength / fast * trail, tz = -v[AirWashSource.MOVES_Z] * strength / fast * trail;
                // The hull, then its trail from either end (whichever is the stern the way it goes).
                capsule(x - hx, z - hz, x + hx, z + hz, width + band, bit, bx, bz);
                double stern = hx * tx + hz * tz >= 0.0 ? 1.0 : -1.0;
                capsule(x + hx * stern, z + hz * stern, x + hx * stern + tx, z + hz * stern + tz, width + band, bit, bx, bz);
                capsule(x - hx * stern, z - hz * stern, x - hx * stern + tx, z - hz * stern + tz, width + band, bit, bx, bz);
            }
            default -> capsule(x, z, x, z, v[AirWashSource.RADIUS] + 1.2, bit, bx, bz);
        }
    }

    /** Marks the columns within a distance of a line on the map. */
    private static void capsule(double ax, double az, double cx, double cz, double reach, int bit, int bx, int bz) {
        int low = COLUMNS / 2 - 1;
        int middleX = bx >> 2, middleZ = bz >> 2;
        int x0 = Math.max(Mth.floor((Math.min(ax, cx) - reach) / 4.0), middleX - low);
        int x1 = Math.min(Mth.floor((Math.max(ax, cx) + reach) / 4.0), middleX + low);
        int z0 = Math.max(Mth.floor((Math.min(az, cz) - reach) / 4.0), middleZ - low);
        int z1 = Math.min(Mth.floor((Math.max(az, cz) + reach) / 4.0), middleZ + low);
        double dx = cx - ax, dz = cz - az, length2 = dx * dx + dz * dz;
        double near = reach + 2.8285; // to a column's middle: half its diagonal more
        for (int cellZ = z0; cellZ <= z1; cellZ++) {
            double pz = cellZ * 4.0 + 2.0 - az;
            for (int cellX = x0; cellX <= x1; cellX++) {
                double px = cellX * 4.0 + 2.0 - ax;
                double t = length2 > 1.0e-9 ? Mth.clamp((px * dx + pz * dz) / length2, 0.0, 1.0) : 0.0;
                double ox = px - dx * t, oz = pz - dz * t;
                if (ox * ox + oz * oz <= near * near) {
                    columns[(cellZ & COLUMNS - 1) * COLUMNS + (cellX & COLUMNS - 1)] |= bit;
                }
            }
        }
    }

    private static void send(int row, int[] words, int from, int count) {
        if (upload == null) {
            upload = MemoryUtil.memAllocInt(COLUMNS * COLUMNS);
        }
        int unpackBuffer = glGetInteger(GL_PIXEL_UNPACK_BUFFER_BINDING);
        int rowLength = glGetInteger(GL_UNPACK_ROW_LENGTH), skipPixels = glGetInteger(GL_UNPACK_SKIP_PIXELS);
        int skipRows = glGetInteger(GL_UNPACK_SKIP_ROWS), alignment = glGetInteger(GL_UNPACK_ALIGNMENT);
        try {
            glBindBuffer(GL_PIXEL_UNPACK_BUFFER, 0);
            glPixelStorei(GL_UNPACK_ROW_LENGTH, 0);
            glPixelStorei(GL_UNPACK_SKIP_PIXELS, 0);
            glPixelStorei(GL_UNPACK_SKIP_ROWS, 0);
            glPixelStorei(GL_UNPACK_ALIGNMENT, 4);
            upload.clear();
            upload.put(words, from, count);
            upload.flip();
            glTextureSubImage2D(paletteTex, 0, from, row, count, 1, GL_RED_INTEGER, GL_UNSIGNED_INT, upload);
        } finally {
            glPixelStorei(GL_UNPACK_ROW_LENGTH, rowLength);
            glPixelStorei(GL_UNPACK_SKIP_PIXELS, skipPixels);
            glPixelStorei(GL_UNPACK_SKIP_ROWS, skipRows);
            glPixelStorei(GL_UNPACK_ALIGNMENT, alignment);
            glBindBuffer(GL_PIXEL_UNPACK_BUFFER, unpackBuffer);
        }
    }
}
