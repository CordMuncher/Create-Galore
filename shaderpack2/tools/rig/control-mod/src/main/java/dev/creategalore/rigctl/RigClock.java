package dev.creategalore.rigctl;

import net.minecraft.Util;

/**
 * The game's time in the rig's hands: with it on, every frame drawn is the same part of a second, however long the
 * drawing takes, for the game's ticks (the server's too), Iris' frame times and what the Bridge does by the clock. So
 * a second or two of motion can be looked at frame by frame as it would be at full speed.
 */
public final class RigClock {
    private static volatile long step; // nanoseconds a frame; 0: the real time
    private static volatile long now;
    private static volatile long behind; // how far the game's time is behind the real one

    private RigClock() {
    }

    /** This many frames a second from now on, or 0 to let the time run by itself again. */
    static void set(int framesPerSecond) {
        long at = nanos();
        now = at;
        step = framesPerSecond > 0 ? 1_000_000_000L / framesPerSecond : 0L;
        behind = System.nanoTime() - at;
        Util.timeSource = RigClock::nanos;
    }

    static void frame() {
        now += step;
    }

    public static long nanos() {
        return step > 0L ? now : System.nanoTime() - behind;
    }
}
