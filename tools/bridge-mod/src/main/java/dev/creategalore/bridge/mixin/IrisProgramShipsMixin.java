package dev.creategalore.bridge.mixin;

import dev.creategalore.bridge.dlss.ObjectMotion;
import net.irisshaders.iris.gl.program.Program;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** DLAA: the pass that hands DLSS its motion vectors gets how every ship moved since last frame (see {@link ObjectMotion#upload}). */
@Mixin(value = Program.class, remap = false)
public abstract class IrisProgramShipsMixin {
    @Inject(method = "use", at = @At("TAIL"))
    private void create_galore_bridge$ships(CallbackInfo ci) {
        ObjectMotion.upload(((Program) (Object) this).getProgramId());
    }
}
