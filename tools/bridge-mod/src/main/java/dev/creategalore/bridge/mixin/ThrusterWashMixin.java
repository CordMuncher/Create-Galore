package dev.creategalore.bridge.mixin;

import dev.creategalore.bridge.grid.AirWashSources;
import dev.propulsionteam.propulsionsimulated.content.thruster.AbstractThrusterBlockEntity;
import net.minecraft.world.level.Level;
import org.joml.Vector3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Create: Propulsion's rocket thrusters tell the shader pack's air wash how their exhaust blows (see
 * {@link AirWashSources}): against their push, harder with the throttle. At every return of its tick, not only the last:
 * on the player's side the tick ends early (Create: Propulsion 1.1.5), and the last one is the server's.
 */
@Pseudo
@Mixin(value = AbstractThrusterBlockEntity.class, remap = false)
public abstract class ThrusterWashMixin {
    @Inject(method = "tick()V", at = @At("RETURN"))
    private void create_galore_bridge$wash(CallbackInfo ci) {
        AbstractThrusterBlockEntity thruster = (AbstractThrusterBlockEntity) (Object) this;
        Level level = thruster.getLevel();
        if (level == null || !level.isClientSide || thruster.isRemoved() || !thruster.isController() || !thruster.isVisuallyActive()) {
            return;
        }
        Vector3d push = thruster.getThrustDirectionLocal();
        double wide = Math.max(thruster.width, 1);
        // A wide one's blocks go on from its controller to one side: its middle is not worth a look-up here.
        AirWashSources.blows(this, level, thruster.getBlockPos(), -push.x, -push.y, -push.z, 0.5, 0.45 * wide,
                15.0 + 35.0 * Math.min(thruster.getEffectiveThrottle(), 1.0F), 24.0);
    }
}
