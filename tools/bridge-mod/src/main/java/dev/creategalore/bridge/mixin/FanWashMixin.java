package dev.creategalore.bridge.mixin;

import com.simibubi.create.content.kinetics.fan.AirCurrent;
import com.simibubi.create.content.kinetics.fan.EncasedFanBlockEntity;
import dev.creategalore.bridge.grid.AirWashSources;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Encased Fans that blow out into the open tell the shader pack's air wash so (see {@link AirWashSources}). One in a
 * hall no daylight gets into has nothing growing in front of it.
 */
@Mixin(value = EncasedFanBlockEntity.class, remap = false)
public abstract class FanWashMixin {
    @Shadow public AirCurrent airCurrent;

    @Inject(method = "tick()V", at = @At("TAIL"))
    private void create_galore_bridge$wash(CallbackInfo ci) {
        EncasedFanBlockEntity fan = (EncasedFanBlockEntity) (Object) this;
        Level level = fan.getLevel();
        Direction way = airCurrent.direction;
        if (level == null || !level.isClientSide || fan.getSpeed() == 0.0F || way == null || !airCurrent.pushing
                || airCurrent.maxDistance < 1.0F
                || level.getBrightness(LightLayer.SKY, fan.getBlockPos().relative(way)) == 0) {
            return;
        }
        // At full speed (256) about as strong as a small propeller.
        AirWashSources.blows(this, level, fan.getBlockPos(), way.getStepX(), way.getStepY(), way.getStepZ(), 0.5, 0.5,
                4.0 + 12.0 * Math.min(Math.abs(fan.getSpeed()) / 256.0, 1.0), airCurrent.maxDistance);
    }
}
