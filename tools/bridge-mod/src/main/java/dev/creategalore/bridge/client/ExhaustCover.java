package dev.creategalore.bridge.client;

import com.mojang.blaze3d.systems.RenderSystem;
import java.util.Arrays;
import net.minecraft.client.Camera;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Keeps the exhaust of Create: Propulsion's thrusters affordable from close by. Its puffs grow to more than four blocks
 * across and hang one behind the other, so near a thruster each fills the screen: with four of them, 40 to 60 screens of
 * smoke a frame, of which all but the front few are hidden. A shader pack lights every one of those pixels in full, and
 * most of the frame goes into smoke nobody sees.
 *
 * <p>So all puffs together may cover {@link #SCREENS} screens a frame. While they cover less, all are drawn. Beyond that
 * the biggest on the screen are thinned out, and only as far as needed: a puff that covers more than {@link #most} is
 * drawn with the chance most / its cover, which brings the sum to the budget. Small ones, flames and distant smoke are
 * always drawn. A puff keeps its rank for life, so the same ones stay in from frame to frame, and the ranks of puffs that
 * follow each other are spread evenly, so no holes open in the smoke.
 */
public final class ExhaustCover {
    /** How many screens all puffs together may cover. */
    static final float SCREENS = 6.0F;
    /** How fast the smoke fills in again once there is room for it (seconds). */
    private static final double FILLS_IN = 0.3;

    private static float[] covers = new float[256];
    private static int count;
    /** The cover (1: the whole screen) up to which a puff is always drawn, from the frame before. */
    private static float most = 1.0F;
    private static long last;
    private static int ranks;

    private ExhaustCover() {
    }

    /** A new puff's rank, 0 to 1: any run of them is spread evenly (steps of the golden ratio). */
    public static float rank() {
        double at = ++ranks * 0.6180339887498949;
        return (float) (at - Math.floor(at));
    }

    static void init() {
        if (ModList.get().isLoaded("createpropulsion")) {
            NeoForge.EVENT_BUS.addListener((RenderFrameEvent.Pre event) -> beginFrame());
        }
    }

    /** At the start of each frame: what the last one's puffs covered decides which are drawn in this one. */
    private static void beginFrame() {
        long now = System.nanoTime();
        double dt = Math.min((now - last) * 1.0e-9, 1.0);
        last = now;
        float fits = fitting(covers, count, SCREENS);
        count = 0;
        most = fits <= most ? fits : (float) (most + (fits - most) * (1.0 - Math.exp(-dt / FILLS_IN)));
    }

    /** Whether to draw a puff (its middle in the world, half its width), and counts what it would cover. */
    public static boolean draws(Camera camera, double x, double y, double z, float half, float rank) {
        float cover = cover(camera, x, y, z, half);
        if (cover <= 0.0F) {
            return true; // off the screen: costs nothing
        }
        if (count == covers.length) {
            covers = Arrays.copyOf(covers, count * 2);
        }
        covers[count++] = cover;
        return cover * rank < most;
    }

    /** How much of the screen a square that faces the camera covers, 0 to 1. */
    private static float cover(Camera camera, double x, double y, double z, float half) {
        Vec3 eye = camera.getPosition();
        float dx = (float) (x - eye.x), dy = (float) (y - eye.y), dz = (float) (z - eye.z);
        Vector3f look = camera.getLookVector(), up = camera.getUpVector(), left = camera.getLeftVector();
        float ahead = dx * look.x + dy * look.y + dz * look.z;
        if (ahead < 0.05F) {
            return 0.0F;
        }
        Matrix4f projection = RenderSystem.getProjectionMatrix();
        float wide = projection.m00() / ahead, high = projection.m11() / ahead;
        return side((dx * left.x + dy * left.y + dz * left.z) * wide, half * wide)
                * side((dx * up.x + dy * up.y + dz * up.z) * high, half * high);
    }

    /** The share of the screen's side (-1 to 1) between middle - half and middle + half. */
    private static float side(float middle, float half) {
        return Math.max(Math.min(middle + half, 1.0F) - Math.max(middle - half, -1.0F), 0.0F) * 0.5F;
    }

    /** The largest m up to 1 for which min(cover, m) over all covers comes to the budget at most. */
    static float fitting(float[] covers, int count, float budget) {
        if (count <= budget) {
            return 1.0F; // none covers more than the whole screen
        }
        float low = 0.0F, high = 1.0F;
        if (sum(covers, count, high) <= budget) {
            return high;
        }
        for (int i = 0; i < 12; i++) {
            float middle = 0.5F * (low + high);
            if (sum(covers, count, middle) <= budget) {
                low = middle;
            } else {
                high = middle;
            }
        }
        return high;
    }

    private static float sum(float[] covers, int count, float most) {
        float sum = 0.0F;
        for (int i = 0; i < count; i++) {
            sum += Math.min(covers[i], most);
        }
        return sum;
    }
}
