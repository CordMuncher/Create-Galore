package dev.creategalore.bridge.mixin;

import com.maxenonyme.highseas.block.BoatEngineBlock;
import com.maxenonyme.highseas.block.entity.BoatEngineBlockEntity;
import dev.creategalore.bridge.grid.AirWashSources;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Create: High Seas' boat engines tell the shader pack's air wash how their screw drives the water (see
 * {@link AirWashSources}), from where the mod has its screw, against the way it pushes the boat.
 */
@Pseudo
@Mixin(value = BoatEngineBlockEntity.class, remap = false)
public abstract class BoatEngineWashMixin {
    @Inject(method = "clientTick(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lcom/maxenonyme/highseas/block/entity/BoatEngineBlockEntity;)V",
            at = @At("TAIL"))
    private static void create_galore_bridge$wash(Level level, BlockPos pos, BlockState state, BoatEngineBlockEntity engine, CallbackInfo ci) {
        float throttle = engine.getThrottle();
        if (Math.abs(throttle) < 0.05F || !state.getValue(BoatEngineBlock.POWERED)) {
            return;
        }
        Direction facing = state.getValue(BoatEngineBlock.FACING);
        double way = throttle > 0.0F ? -1.0 : 1.0;
        AirWashSources.blows(engine, level, pos, pos.getX() + 0.5 - 0.40625 * facing.getStepX(), pos.getY() + 0.5 - 1.15625,
                pos.getZ() + 0.5 - 0.40625 * facing.getStepZ(), way * facing.getStepX(), 0.0, way * facing.getStepZ(), 0.4,
                12.0 * Math.min(Math.abs(throttle), 1.0F), 24.0);
    }
}
