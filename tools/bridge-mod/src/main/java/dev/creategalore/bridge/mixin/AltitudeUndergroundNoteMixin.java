package dev.creategalore.bridge.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.sprocketgames.coldsweataltitude.temperature.AltitudeBand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * "The underground air is calm" came up for anyone below y 63, also swimming in the sea under an open sky. The two bands
 * below sea level now speak up only where there is ground overhead, and "You return to the surface" only after one of them
 * did (or when coming down from a height).
 */
@Mixin(targets = "net.sprocketgames.coldsweataltitude.temperature.AltitudeTemperatureManager", remap = false)
public abstract class AltitudeUndergroundNoteMixin {
    private static final int SEA = 62;
    /** Players who went below sea level without being told. */
    @Unique
    private static final Set<UUID> create_galore_bridge$SWIMMERS = new HashSet<>();

    @WrapOperation(method = "sendWarnings", at = @At(value = "INVOKE",
            target = "Lnet/sprocketgames/coldsweataltitude/network/AltitudeNetwork;sendAltitudeActionBar(Lnet/minecraft/server/level/ServerPlayer;Ljava/lang/String;DI)V"))
    private void create_galore_bridge$onlyUnderground(ServerPlayer player, String message, double modifier, int ticks, Operation<Void> send,
            @Local(argsOnly = true) AltitudeBand band) {
        Level level = player.level();
        boolean below = band.maxY() != null && band.maxY() <= SEA;
        if (below && (player.isInWater() || level.canSeeSkyFromBelowWater(player.blockPosition()))) {
            create_galore_bridge$SWIMMERS.add(player.getUUID());
            return;
        }
        if (create_galore_bridge$SWIMMERS.remove(player.getUUID()) && band.minY() == SEA + 1) return;
        send.call(player, message, modifier, ticks);
    }
}
