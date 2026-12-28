package dev.creategalore.bridge.mixin;

import dev.propulsionteam.propulsionsimulated.content.heat.HeatBuffer;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Create Propulsion's burners read how much heat they can hold from their saved data, and a burner a Schematicannon (or
 * the Book's test world) prints gets data without it: room for 0 heat. It then burns its fuel, stays cold for good and
 * the Stirling Engine on it never turns. A burner keeps the room it was made with unless the data names a real one,
 * which also mends burners already printed that way the next time their chunk loads.
 */
@Mixin(HeatBuffer.class)
public abstract class BurnerHeatCapacityMixin {
    @Shadow(remap = false)
    protected float capacity;

    @Unique
    private float create_galore_bridge$made;

    @Inject(method = "deserializeNBT(Lnet/minecraft/core/HolderLookup$Provider;Lnet/minecraft/nbt/CompoundTag;)V", at = @At("HEAD"), remap = false)
    private void create_galore_bridge$remember(HolderLookup.Provider registries, CompoundTag nbt, CallbackInfo ci) {
        create_galore_bridge$made = capacity;
    }

    @Inject(method = "deserializeNBT(Lnet/minecraft/core/HolderLookup$Provider;Lnet/minecraft/nbt/CompoundTag;)V", at = @At("RETURN"), remap = false)
    private void create_galore_bridge$keep(HolderLookup.Provider registries, CompoundTag nbt, CallbackInfo ci) {
        if (capacity <= 0) capacity = create_galore_bridge$made;
    }
}
