package dev.creategalore.rigctl.mixin;

import dev.creategalore.rigctl.RigCounts;
import dev.creategalore.rigctl.RigDraws;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hears each mark of the Bridge's cost meter (RigCounts, RigDraws). */
@Pseudo
@Mixin(targets = "dev.creategalore.bridge.client.CostMeter", remap = false)
public abstract class CostMeterMixin {
    @Inject(method = "stamp", at = @At("HEAD"), require = 0)
    private static void create_galore_rigctl$part(String part, CallbackInfo ci) {
        RigCounts.part(part);
        RigDraws.part(part);
    }
}
