package dev.creategalore.rigctl;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import static org.lwjgl.opengl.GL15C.GL_QUERY_RESULT;
import static org.lwjgl.opengl.GL15C.GL_SAMPLES_PASSED;
import static org.lwjgl.opengl.GL15C.glBeginQuery;
import static org.lwjgl.opengl.GL15C.glDeleteQueries;
import static org.lwjgl.opengl.GL15C.glEndQuery;
import static org.lwjgl.opengl.GL15C.glGenQueries;
import static org.lwjgl.opengl.GL33C.glGetQueryObjecti64;

/**
 * How much work a frame is, whatever draws it: the vertices, triangles, pixels and compute threads of each part the
 * Bridge's cost meter tells apart (its marks are taken over by {@code CostMeterMixin}, so the meter has to be on). They are
 * the same on a graphics card, which times in software are not.
 */
public final class RigCounts {
    /** What is counted, all of it at once, for each part (ARB_pipeline_statistics_query's numbers). */
    private static final int[] TARGETS = {
            0x82EE, // vertices submitted
            0x82F0, // vertex program runs
            0x82EF, // triangles submitted
            0x82F7, // triangles left after clipping (and only those facing the eye)
            0x82F4, // fragment program runs (in software: in blocks of 4 x 4 at the edges, so a little high)
            GL_SAMPLES_PASSED, // pixels that passed the depth test and were written
            0x82F5, // compute threads
    };

    private record Span(String part, int[] queries) {
    }

    private static final List<Span> spans = new ArrayList<>();
    private static Span open;
    private static int left;
    private static int whole;
    private static Consumer<String> teller;

    private RigCounts() {
    }

    /** Counts over the next frames, then tells the average of one, a line a part. */
    public static void ask(int frames, Consumer<String> tell) {
        left = frames + 1; // the one in hand has begun already
        whole = 0;
        teller = tell;
    }

    public static boolean busy() {
        return left > 0;
    }

    /** The meter goes on to another part (null: the frame is over). */
    public static void part(String name) {
        if (open != null) {
            for (int target : TARGETS) {
                glEndQuery(target);
            }
            spans.add(open);
            open = null;
        }
        if (left > 0 && whole > 0 && name != null) {
            open = new Span(name, new int[TARGETS.length]);
            glGenQueries(open.queries);
            for (int i = 0; i < TARGETS.length; i++) {
                glBeginQuery(TARGETS[i], open.queries[i]);
            }
        }
        if (name == null && left > 0) {
            whole++;
            if (--left == 0) {
                tell();
            }
        }
    }

    private static void tell() {
        Map<String, long[]> sums = new LinkedHashMap<>();
        for (Span span : spans) {
            long[] sum = sums.computeIfAbsent(span.part, k -> new long[TARGETS.length]);
            for (int i = 0; i < TARGETS.length; i++) {
                sum[i] += glGetQueryObjecti64(span.queries[i], GL_QUERY_RESULT);
            }
            glDeleteQueries(span.queries);
        }
        spans.clear();
        int frames = Math.max(whole - 1, 1);
        sums.forEach((part, sum) -> {
            StringBuilder line = new StringBuilder("count ").append(part.replace(' ', '_'));
            for (long value : sum) {
                line.append(' ').append(value / frames);
            }
            teller.accept(line.toString());
        });
    }
}
