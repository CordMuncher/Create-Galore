package dev.creategalore.rigctl.mixin;

import dev.creategalore.rigctl.RigClock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** What the Bridge does by the clock for the shader pack, by the rig's clock. */
@Pseudo
@Mixin(targets = {"dev.creategalore.bridge.grid.AirWash", "dev.creategalore.bridge.grid.AirWashSources",
        "dev.creategalore.bridge.grid.WeatherMap", "dev.creategalore.bridge.client.WaterWakes",
        "dev.creategalore.bridge.client.SmogHaze"}, remap = false)
public abstract class BridgeTimeMixin {
    @Redirect(method = "*", at = @At(value = "INVOKE", target = "Ljava/lang/System;nanoTime()J"), require = 0)
    private static long create_galore_rigctl$time() {
        return RigClock.nanos();
    }
}
