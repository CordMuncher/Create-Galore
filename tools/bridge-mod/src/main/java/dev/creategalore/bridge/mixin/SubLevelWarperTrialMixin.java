package dev.creategalore.bridge.mixin;

import dev.creategalore.bridge.trial.Trials;
import dev.egg.SubLevelWarper;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.world.level.Level;
import org.joml.Vector3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** No ship leaves the test world for a real one, or the other way round: it moves without the event players and items have. */
@Mixin(value = SubLevelWarper.class, remap = false)
public abstract class SubLevelWarperTrialMixin {
    @Inject(method = "WarpSubLevel(Ldev/ryanhcode/sable/sublevel/ServerSubLevel;Lnet/minecraft/world/level/Level;Lorg/joml/Vector3d;Z)I",
            at = @At("HEAD"), cancellable = true)
    private static void create_galore_bridge$stay(ServerSubLevel ship, Level to, Vector3d position, boolean connected,
                                                  CallbackInfoReturnable<Integer> cir) {
        if (Trials.isTrial(ship.getLevel()) || Trials.isTrial(to)) cir.setReturnValue(0);
    }
}
