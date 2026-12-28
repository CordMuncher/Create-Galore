package dev.creategalore.bridge.mixin;

import dev.creategalore.bridge.trial.Trials;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** The air in the test world is as cold up high as the overworld's, so the thermometer tells whether a build needs a cabin. */
@Mixin(targets = "net.sprocketgames.coldsweataltitude.temperature.AltitudeBand", remap = false)
public abstract class AltitudeBandTrialMixin {
    @ModifyVariable(method = "matches", at = @At("HEAD"), argsOnly = true)
    private ResourceLocation create_galore_bridge$likeTheOverworld(ResourceLocation dimension) {
        return Trials.isTrial(dimension) ? Level.OVERWORLD.location() : dimension;
    }
}
