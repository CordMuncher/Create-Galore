package dev.creategalore.rigctl.mixin;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import dev.creategalore.rigctl.RigModels;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Hands over each finished buffer of vertices (RigModels). */
@Mixin(BufferBuilder.class)
public abstract class BuiltVerticesMixin {
    @Inject(method = "build", at = @At("RETURN"))
    private void create_galore_rigctl$built(CallbackInfoReturnable<MeshData> cir) {
        RigModels.built(cir.getReturnValue());
    }
}
