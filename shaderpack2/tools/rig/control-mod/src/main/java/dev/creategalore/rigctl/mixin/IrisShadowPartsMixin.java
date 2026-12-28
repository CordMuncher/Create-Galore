package dev.creategalore.rigctl.mixin;

import dev.creategalore.rigctl.RigDraws;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Tells the shadow pass's mobs, block entities and chunks apart (RigDraws). */
@Pseudo
@Mixin(targets = "net.irisshaders.iris.shadows.ShadowRenderer", remap = false)
public abstract class IrisShadowPartsMixin {
    @Inject(method = "renderEntities", at = @At("HEAD"), require = 0)
    private void create_galore_rigctl$mobs(CallbackInfoReturnable<Integer> cir) {
        RigDraws.within("shadow:mobs");
    }

    @Inject(method = "renderEntities", at = @At("RETURN"), require = 0)
    private void create_galore_rigctl$mobsDone(CallbackInfoReturnable<Integer> cir) {
        RigDraws.note("many:shadow_mobs", cir.getReturnValue());
        RigDraws.within("shadow:between");
    }

    @Inject(method = "renderBlockEntities", at = @At("HEAD"), require = 0)
    private void create_galore_rigctl$blocks(CallbackInfoReturnable<Integer> cir) {
        RigDraws.within("shadow:block_entities");
    }

    @Inject(method = "renderBlockEntities", at = @At("RETURN"), require = 0)
    private void create_galore_rigctl$blocksDone(CallbackInfoReturnable<Integer> cir) {
        RigDraws.note("many:shadow_block_entities", cir.getReturnValue());
        RigDraws.within("shadow:their_draws");
    }

    @Inject(method = "copyPreTranslucentDepth", at = @At("HEAD"), require = 0)
    private void create_galore_rigctl$water(CallbackInfo ci) {
        RigDraws.within("shadow:see_through");
    }
}
