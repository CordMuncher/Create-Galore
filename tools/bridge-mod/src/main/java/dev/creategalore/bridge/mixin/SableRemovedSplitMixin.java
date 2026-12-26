package dev.creategalore.bridge.mixin;

import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.plot.heat.SubLevelHeatMapManager;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Sable looks for pieces that came loose from a ship over several ticks. A ship that was emptied and marked removed in
 * the middle of that search still split off its last blocks and crashed the server ("Sub-level assembly attempted
 * inside plot of already removed sub-level"). A removed ship has nothing left to split.
 */
@Mixin(value = SubLevelHeatMapManager.class, remap = false)
public abstract class SableRemovedSplitMixin {
    @Shadow
    @Final
    private ServerSubLevel subLevel;

    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void create_galore_bridge$skipRemoved(CallbackInfo ci) {
        if (subLevel.isRemoved()) ci.cancel();
    }
}
