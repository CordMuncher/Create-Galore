package dev.creategalore.bridge.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Subtle Effects looks for places for fireflies at 1,334 spots a tick, and asks the slow questions first (season, biome,
 * lists from its settings). Most spots then fail on a plain one: inside a solid block, under water, in daylight, by a
 * lamp. Those are its own last conditions, word for word, asked first here. Nothing it does before them has any effect,
 * so fireflies appear exactly where and as often as before.
 */
@Pseudo
@Mixin(targets = "einstein.subtle_effects.ticking.FireflyManager", remap = false)
public abstract class FireflyEarlyOutMixin {
    @Inject(method = "tick", at = @At("HEAD"), cancellable = true, remap = false)
    private static void create_galore_bridge$plainQuestionsFirst(Level level, BlockPos pos, BlockState state, RandomSource random, CallbackInfo ci) {
        if (state.isCollisionShapeFullBlock(level, pos)) {
            ci.cancel();
            return;
        }
        float time = (float) level.getDayTime() % 24000.0F;
        boolean night = time > 13000.0F && time < 23000.0F;
        if (!night && level.getBrightness(LightLayer.SKY, pos) != 0
                || level.getBrightness(LightLayer.BLOCK, pos) > 5
                || !level.getFluidState(pos).isEmpty()) {
            ci.cancel();
        }
    }
}
