package dev.creategalore.bridge.grid;

import dev.ryanhcode.sable.sublevel.ClientSubLevel;

/** One thing that pushes the air or parts the grass (see {@link AirWash}): what it last said of itself, and its state this
 * frame and last. */
final class AirWashSource {
    /** What the numbers of a state are (0..2: where, in the world: a propeller's or a craft's middle, a body's feet). */
    static final int WAY_X = 3, WAY_Y = 4, WAY_Z = 5; // the way a jet blows; a craft's heading
    static final int STRENGTH = 6; // 0..1, for coming in and going out
    static final int RADIUS = 7;
    static final int SPEED = 8, HIT = 9, REACH = 10, PHASE = 11, GROUND = 12; // a jet's (GROUND: a screw's depth)
    static final int HALF_LENGTH = 8, HALF_WIDTH = 9; // a craft's
    static final int HALF_HEIGHT = 13, MOVES_X = 14, MOVES_Z = 15; // a craft's or a body's
    static final int SIZE = 16;

    final Object key;
    final int kind;
    double[] now = new double[SIZE], was = new double[SIZE];

    /** Its place among the entries, or -1. */
    int slot = -1;
    double ease;
    boolean wanted;
    /** Just given a place: it has no last frame. */
    boolean fresh;
    double score;
    /** When it last said something of itself (nanoseconds). */
    long seen;

    // Where a craft was at the last look, when that was, and how fast it goes over the ground.
    double lookX, lookZ, fast;
    long looked;

    // A jet, as its machine told it: in the blocks of its own level (a ship's own, when it is on one).
    ClientSubLevel ship;
    double x, y, z, wayX, wayY, wayZ, radius, speed, farthest;
    // What a jet hits, looked up every so often, and how it is followed.
    long hitLooked;
    double hit, ground;
    /** Whether it turns under water (then ground is how deep under its surface): a ship's screw. */
    boolean wet;

    AirWashSource(Object key, int kind) {
        this.key = key;
        this.kind = kind;
    }
}
