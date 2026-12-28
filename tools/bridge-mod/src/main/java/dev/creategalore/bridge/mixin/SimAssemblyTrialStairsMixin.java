package dev.creategalore.bridge.mixin;

import dev.creategalore.bridge.trial.Trials;
import dev.simulated_team.simulated.util.assembly.SimAssemblyContraption;
import java.util.Queue;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * In the Book's test world a staircase leads up to a build's way in. Its last planks lie inside the build's glue, so the
 * Physics Assembler took them aboard. Pass over them as if they were air.
 */
@Mixin(value = SimAssemblyContraption.class, remap = false)
public abstract class SimAssemblyTrialStairsMixin {
    @Inject(method = "moveBlock(Lnet/minecraft/world/level/Level;Ljava/util/Queue;Ljava/util/Set;Ljava/util/Set;)Z", at = @At("HEAD"), cancellable = true)
    private void create_galore_bridge$leaveStairs(Level world, Queue<BlockPos> frontier, Set<BlockPos> visited, Set<BlockPos> visitedView,
                                                  CallbackInfoReturnable<Boolean> cir) {
        BlockPos pos = frontier.peek();
        if (pos == null || !Trials.staysBehind(world, pos)) return;
        frontier.poll();
        visited.add(pos);
        cir.setReturnValue(true);
    }
}
