package dev.creategalore.bridge.mixin;

import dev.creategalore.bridge.trial.TrialBody;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.server.PlayerAdvancements;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Nothing done in the test world earns an advancement. */
@Mixin(PlayerAdvancements.class)
public abstract class PlayerAdvancementsTrialMixin {
    @Shadow
    private ServerPlayer player;

    @Inject(method = "award", at = @At("HEAD"), cancellable = true)
    private void create_galore_bridge$onlyAtHome(AdvancementHolder advancement, String criterion, CallbackInfoReturnable<Boolean> cir) {
        if (((TrialBody) player).create_galore_bridge$home() != null) cir.setReturnValue(false);
    }
}
