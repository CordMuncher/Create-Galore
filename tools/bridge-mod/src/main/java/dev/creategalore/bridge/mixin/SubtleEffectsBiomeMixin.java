package dev.creategalore.bridge.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.creategalore.bridge.client.LastBiome;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Minecraft picks 1,334 places around the player every tick for small effects, and Subtle Effects asks at each of them
 * for the biome: once for the fireflies and once for each of its biome particles, up to four times for the same place in
 * a row. Which biome a place has is one of the slower questions (it weighs eight neighbours), so the answer for the last
 * place is kept until another place or another tick.
 */
@Pseudo
@Mixin(targets = {"einstein.subtle_effects.ticking.FireflyManager", "einstein.subtle_effects.ticking.BiomeEffectsManager"}, remap = false)
public abstract class SubtleEffectsBiomeMixin {
    @WrapOperation(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;getBiome(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/core/Holder;"), remap = false)
    private static Holder<Biome> create_galore_bridge$askOnce(Level level, BlockPos pos, Operation<Holder<Biome>> original) {
        Holder<Biome> kept = LastBiome.get(level, pos);
        if (kept == null) {
            kept = original.call(level, pos);
            LastBiome.keep(level, pos, kept);
        }
        return kept;
    }
}
