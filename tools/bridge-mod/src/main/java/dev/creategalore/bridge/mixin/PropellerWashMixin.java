package dev.creategalore.bridge.mixin;

import dev.creategalore.bridge.grid.AirWashSources;
import dev.eriksonn.aeronautics.content.blocks.propeller.behaviour.PropellerActorBehaviour;
import dev.ryanhcode.sable.api.block.propeller.BlockEntityPropeller;
import java.util.List;
import net.minecraft.world.level.Level;
import org.joml.Vector3dc;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Create: Aeronautics' propellers of every kind (the bearings with their sails, the small ones, the self-levelling ones)
 * tell the shader pack's air wash how they blow (see {@link AirWashSources}): the mod's own airflow, the one that pushes
 * players and mobs about.
 */
@Mixin(value = PropellerActorBehaviour.class, remap = false)
public abstract class PropellerWashMixin {
    @Shadow @Final protected BlockEntityPropeller propeller;
    @Shadow protected List<PropellerActorBehaviour.PropellerLayer> propellerLayers;
    @Shadow private Vector3dc thrustDirection;
    @Shadow public double radius;

    @Inject(method = "tick()V", at = @At("TAIL"))
    private void create_galore_bridge$wash(CallbackInfo ci) {
        Level level = propeller.getLevel();
        if (level == null || !level.isClientSide || thrustDirection == null || propellerLayers.isEmpty() || !propeller.isActive()
                || propeller.getThrust() == 0.0) { // one of a big screw's blocks: the one in its middle speaks for all
            return;
        }
        double airflow = propeller.getAirflow();
        double way = airflow < 0.0 ? -1.0 : 1.0;
        double offset = 0.0, outer = 0.0;
        for (int i = 0; i < propellerLayers.size(); i++) {
            offset += propellerLayers.get(i).offset();
            outer = Math.max(outer, propellerLayers.get(i).outerRadius());
        }
        offset /= propellerLayers.size();
        AirWashSources.blows(this, level, propeller.getBlockPos(), thrustDirection.x() * way, thrustDirection.y() * way,
                thrustDirection.z() * way, offset * way, outer, Math.min(Math.abs(airflow), 80.0), 48.0);
    }
}
