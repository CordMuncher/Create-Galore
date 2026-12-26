package dev.creategalore.bridge.client;

import dev.eecler.smog.client.ClientPollution;
import net.neoforged.fml.ModList;

/**
 * How thick the smog is round the player, 0..1, for shader packs (their uniform cg_smog). Create: Smog itself only draws
 * Minecraft's fog nearer, which a pack that makes its own air never shows, nor does Distant Horizons.
 *
 * <p>The mod's own figure for it (ClientPollution.smog, 0..1) stays 0 whenever it leaves the pollution to Pollution of
 * the Realms, as this modpack has it. How bad the air is then only comes as one of five grades, once a second, so the
 * thickness is the grade's, and runs slowly from one to the next.
 *
 * <p>Worked out once a frame, when a program first asks for it; for a pack that doesn't use it, never.
 */
public final class SmogHaze {
    /** How long it takes to follow a change (seconds). */
    private static final double EASE = 4.0;
    /** The thickness by grade (clean, light, moderate, heavy, toxic): the share of toxic at which the grade starts. */
    private static final float[] GRADES = {0.0f, 0.1f, 0.3f, 0.6f, 1.0f};

    private static final boolean LOADED = ModList.get().isLoaded("smog");
    private static boolean stale = true;
    private static long last;
    private static float thick;

    private SmogHaze() {
    }

    public static void newFrame() {
        stale = true;
    }

    public static float thickness() {
        if (stale) {
            stale = false;
            long now = System.nanoTime();
            float target = LOADED ? Mod.smog() : 0.0f;
            double seconds = (now - last) * 1.0e-9;
            // The first look, or the first after a while away: there is nothing to ease from.
            thick = last == 0L || seconds > 60.0 ? target : thick + (target - thick) * (float) (1.0 - Math.exp(-seconds / EASE));
            last = now;
        }
        return thick;
    }

    /** The mod's class, only touched when it is there. */
    private static final class Mod {
        static float smog() {
            float smog = ClientPollution.smog();
            if (smog <= 0.0f) {
                smog = GRADES[Math.clamp(ClientPollution.tier(), 0, GRADES.length - 1)];
            }
            return Math.min(smog, 1.0f);
        }
    }
}
