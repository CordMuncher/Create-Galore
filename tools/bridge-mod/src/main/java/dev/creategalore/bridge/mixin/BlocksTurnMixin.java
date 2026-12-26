package dev.creategalore.bridge.mixin;

import dev.creategalore.bridge.BlockTurns;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Turns modded blocks that have a direction but never say how they turn, see {@link BlockTurns}. */
@Mixin(BlockBehaviour.class)
public abstract class BlocksTurnMixin {
    @Inject(method = "rotate", at = @At("HEAD"), cancellable = true)
    private void createGalore$turn(BlockState state, Rotation rotation, CallbackInfoReturnable<BlockState> cir) {
        if (rotation != Rotation.NONE && BlockTurns.untold(this.getClass())) cir.setReturnValue(BlockTurns.turn(state, rotation));
    }
}
