package dev.creategalore.bridge.mixin;

import com.endertech.minecraft.mods.adpother.blocks.Pollutant;
import dev.creategalore.bridge.Exhaust;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The gap between two Crushing Wheels counts as air, but holds the block that does the crushing. The wheels' own dust
 * settled in it now and then, which spilled the items being crushed and let the next ones fall through.
 */
@Mixin(value = Pollutant.class, remap = false)
public abstract class PotrGasSparesMachinesMixin {
    @Inject(method = "canStateBePumped", at = @At("HEAD"), cancellable = true)
    private void create_galore_bridge$spareMachines(BlockState state, CallbackInfoReturnable<Boolean> cir) {
        if (state.isAir() && !Exhaust.isFree(state)) cir.setReturnValue(false);
    }
}
