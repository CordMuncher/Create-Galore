package dev.creategalore.rigctl;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;

import static org.lwjgl.opengl.GL11C.GL_NO_ERROR;
import static org.lwjgl.opengl.GL11C.glGetError;
import static org.lwjgl.opengl.GL11C.glGetIntegerv;

/**
 * What a frame costs the processor, whatever graphics card is behind it: for each part the Bridge's cost meter tells apart,
 * how often the driver is asked for something, and how long the game itself takes in between (gathering mobs, sorting
 * chunks). It needs glcount.c between the game and the driver (launch.sh with COUNT_GL=1), which counts the calls and
 * times them, so that software's slow drawing, which happens inside them, can be told from the game's own work.
 */
public final class RigDraws {
    private static final int ASK = 0x7AC0DE; // glcount.c's own number
    private static final int COUNTED = 12;   // draws, draws in multi draws, programs, targets, uploads, dispatches, ... (glcount.c's list)

    private static final Map<String, double[]> sums = new LinkedHashMap<>();
    private static final int[] before = new int[16];
    private static final int[] now = new int[16];
    private static long since;
    private static String part;
    private static int left;
    private static int whole;
    private static Consumer<String> teller;

    private RigDraws() {
    }

    /** Counts over the next frames, then tells the average of one, a line a part. */
    public static void ask(int frames, Consumer<String> tell) {
        now[15] = 0;
        glGetIntegerv(ASK, now);
        while (glGetError() != GL_NO_ERROR) {
            // (the driver doesn't know the question: nobody is counting)
        }
        if (now[15] != 1) {
            tell.accept("draws: nobody counts (launch.sh with COUNT_GL=1)");
            return;
        }
        left = frames + 1; // the one in hand has begun already
        whole = 0;
        part = null;
        sums.clear();
        teller = tell;
    }

    public static void idle(boolean on) {
        glGetIntegerv(on ? ASK + 1 : ASK + 2, now);
        glGetError();
    }

    public static boolean busy() {
        return left > 0;
    }

    /** A finer part than the meter's, inside the one it is in. */
    public static void within(String name) {
        if (part != null) {
            part(name);
        }
    }

    /** Something else worth knowing of a frame (how many mobs), kept beside the parts. */
    public static void note(String name, int many) {
        if (part != null) {
            sums.computeIfAbsent(name, k -> new double[COUNTED + 2])[0] += many;
        }
    }

    /** The frame goes on to another part (null: it is over). */
    public static void part(String name) {
        if (left <= 0) {
            return;
        }
        long time = System.nanoTime();
        glGetIntegerv(ASK, now);
        if (part != null) {
            double[] sum = sums.computeIfAbsent(part, k -> new double[COUNTED + 2]);
            for (int i = 0; i < COUNTED; i++) {
                sum[i] += now[i] - before[i];
            }
            double inside = Math.max(now[14] - before[14], 0) / 1000.0;
            sum[COUNTED] += (time - since) / 1.0e6 - inside;
            sum[COUNTED + 1] += inside;
        }
        System.arraycopy(now, 0, before, 0, now.length);
        since = System.nanoTime();
        part = whole > 0 ? name : null;
        if (name == null) {
            whole++;
            if (--left == 0) {
                tell();
            }
        }
    }

    private static void tell() {
        int frames = Math.max(whole - 1, 1);
        sums.forEach((name, sum) -> {
            StringBuilder line = new StringBuilder("draws ").append(name.replace(' ', '_'));
            for (double value : sum) {
                line.append(String.format(java.util.Locale.ROOT, " %.2f", value / frames));
            }
            teller.accept(line.toString());
        });
    }
}
