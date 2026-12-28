package dev.creategalore.bridge.mixin;

import dev.creategalore.bridge.trial.TrialBody;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Whenever the game saves a player who is in the test world, it saves the real one: where they closed their eyes, with
 * everything they had. So a crash, a lost connection or a stopped server in there is the same as one at home.
 */
@Mixin(value = Entity.class, priority = 500)
public abstract class EntityTrialSaveMixin {
    @Inject(method = "saveWithoutId", at = @At("HEAD"), cancellable = true)
    private void create_galore_bridge$realPlayer(CompoundTag tag, CallbackInfoReturnable<CompoundTag> cir) {
        if ((Object) this instanceof TrialBody body && body.create_galore_bridge$home() != null)
            cir.setReturnValue(tag.merge(body.create_galore_bridge$home()));
    }
}
