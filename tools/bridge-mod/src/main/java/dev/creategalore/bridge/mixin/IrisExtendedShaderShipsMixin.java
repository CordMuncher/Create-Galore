package dev.creategalore.bridge.mixin;

import dev.creategalore.bridge.dlss.ObjectMotion;
import net.irisshaders.iris.pipeline.programs.ExtendedShader;
import net.minecraft.client.renderer.ShaderInstance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** DLAA: the pack's block entity program gets how every ship moved since last frame (see {@link ObjectMotion#upload}). */
@Mixin(ExtendedShader.class)
public abstract class IrisExtendedShaderShipsMixin {
    @Inject(method = "apply", at = @At("TAIL"))
    private void create_galore_bridge$ships(CallbackInfo ci) {
        ObjectMotion.upload(((ShaderInstance) (Object) this).getId());
    }
}
