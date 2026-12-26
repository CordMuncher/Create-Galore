package dev.creategalore.bridge.mixin;

import ace.flight.block.SmartVectorThrusterBlock;
import ace.flight.block.SmartVectorThrusterBlockEntity;
import ace.flight.platform.PlatformHooks;
import dev.creategalore.bridge.grid.AirWashSources;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Create: Flight Control's jet engines tell the shader pack's air wash how their exhaust blows (see
 * {@link AirWashSources}), each client tick: the way its flame goes (as the mod's own renderer works it out), harder
 * with the throttle.
 */
@Pseudo
@Mixin(value = PlatformHooks.class, remap = false)
public abstract class FlightThrusterWashMixin {
    @Inject(method = "tickSmartVectorThrusterClient(Lace/flight/block/SmartVectorThrusterBlockEntity;)V", at = @At("TAIL"))
    private static void create_galore_bridge$wash(SmartVectorThrusterBlockEntity jet, CallbackInfo ci) {
        Level level = jet.getLevel();
        double[] force = jet.allocatedForce;
        if (level == null || !level.isClientSide || !jet.active || !jet.hasNozzle || force == null || force.length < 3
                || jet.isClusterMember() || !jet.getBlockState().hasProperty(SmartVectorThrusterBlock.FACING)) {
            return;
        }
        double push = Math.sqrt(force[0] * force[0] + force[1] * force[1] + force[2] * force[2]);
        if (!(push > 1.0e-3)) {
            return;
        }
        double[] to = jet.targetExhaustDirection;
        double x = -force[0], y = -force[1], z = -force[2];
        if (to != null && to.length >= 3 && to[0] * to[0] + to[1] * to[1] + to[2] * to[2] > 1.0e-6) {
            x = to[0];
            y = to[1];
            z = to[2];
        }
        Direction facing = jet.getBlockState().getValue(SmartVectorThrusterBlock.FACING);
        float[] from = SmartVectorThrusterBlockEntity.rotateOffsetByFacing(jet.getLocalConeFlameSpawnOffset(), facing);
        double throttle = Math.min(push / Math.max(jet.getEffectiveMaxThrustForComputer(), 1.0F), 1.0);
        BlockPos at = jet.getBlockPos();
        // Wider than its nozzle: the exhaust drags the air round it along.
        AirWashSources.blows(jet, level, at, at.getX() + 0.5 + from[0], at.getY() + 0.5 + from[1], at.getZ() + 0.5 + from[2],
                x, y, z, 0.8 * jet.getConeFlameRadiusScale(), 25.0 + 50.0 * throttle, 32.0);
    }
}
