package dev.creategalore.bridge.mixin;

import dev.creategalore.bridge.trial.TrialBody;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Carries the real player while they are in the test world, where nothing counts towards their statistics. */
@Mixin(ServerPlayer.class)
public abstract class ServerPlayerTrialMixin implements TrialBody {
    @Unique
    private CompoundTag create_galore_bridge$home;

    @Override
    public CompoundTag create_galore_bridge$home() {
        return create_galore_bridge$home;
    }

    @Override
    public void create_galore_bridge$home(CompoundTag home) {
        create_galore_bridge$home = home;
    }

    /** Whatever makes the game replace this body (a respawn), the real player goes along. */
    @Inject(method = "restoreFrom", at = @At("TAIL"))
    private void create_galore_bridge$keepHome(ServerPlayer old, boolean keepEverything, CallbackInfo ci) {
        create_galore_bridge$home = ((TrialBody) old).create_galore_bridge$home();
    }

    @Inject(method = "awardStat", at = @At("HEAD"), cancellable = true)
    private void create_galore_bridge$noStats(Stat<?> stat, int amount, CallbackInfo ci) {
        if (create_galore_bridge$home != null) ci.cancel();
    }

    @Inject(method = "resetStat", at = @At("HEAD"), cancellable = true)
    private void create_galore_bridge$keepStats(Stat<?> stat, CallbackInfo ci) {
        if (create_galore_bridge$home != null) ci.cancel();
    }
}
