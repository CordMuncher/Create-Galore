package dev.creategalore.bridge.client;

import java.lang.ref.WeakReference;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;

/** The biome of the last place that was asked for, good for one tick (see SubtleEffectsBiomeMixin). Client thread only. */
public final class LastBiome {
    private static WeakReference<Level> level = new WeakReference<>(null);
    private static long place;
    private static long tick;
    private static Holder<Biome> biome;

    private LastBiome() {}

    public static Holder<Biome> get(Level in, BlockPos pos) {
        return biome != null && place == pos.asLong() && tick == in.getGameTime() && level.refersTo(in) ? biome : null;
    }

    public static void keep(Level in, BlockPos pos, Holder<Biome> answer) {
        if (!level.refersTo(in)) {
            level = new WeakReference<>(in);
        }
        place = pos.asLong();
        tick = in.getGameTime();
        biome = answer;
    }
}
