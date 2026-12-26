package dev.creategalore.rigctl.mixin;

import dev.creategalore.rigctl.RigClock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Iris' frame times by the rig's clock. */
@Pseudo
@Mixin(targets = "net.irisshaders.iris.uniforms.SystemTimeUniforms$Timer", remap = false)
public abstract class IrisTimeMixin {
    @ModifyVariable(method = "beginFrame(J)V", at = @At("HEAD"), argsOnly = true)
    private long create_galore_rigctl$time(long real) {
        return RigClock.nanos();
    }
}
