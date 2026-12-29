package dev.creategalore.bridge;

import com.simibubi.create.api.schematic.nbt.PartialSafeNBT;
import com.simibubi.create.api.schematic.nbt.SafeNbtWriterRegistry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;

/**
 * An Onboard Computer prints from a schematic with the depth and pump speed it was set to. Deep Seas doesn't mark them safe
 * to copy, so every printed computer came out new, and a new one is set to 20 blocks: a printed submarine filled its tanks
 * and dived by itself as soon as its engines were fuelled, with the crew still at the hatch.
 */
public final class DiveDepthSchematics {
    public static final ResourceLocation COMPUTER = ResourceLocation.fromNamespaceAndPath("create_submarine", "command_sub");
    /** Where the computer keeps the depth it holds, in blocks under the surface; 0 stays up. */
    public static final String DEPTH = "TargetDepth";
    private static final String SPEED = "SpeedMode";

    private DiveDepthSchematics() {
    }

    static void register(IEventBus modBus) {
        modBus.addListener((FMLCommonSetupEvent event) -> event.enqueueWork(DiveDepthSchematics::install));
    }

    private static void install() {
        BuiltInRegistries.BLOCK_ENTITY_TYPE.getOptional(COMPUTER).ifPresent(type -> {
            if (SafeNbtWriterRegistry.REGISTRY.get(type) == null)
                SafeNbtWriterRegistry.REGISTRY.register(type, (be, tag, registries) -> {
                    if (be instanceof PartialSafeNBT safe) safe.writeSafe(tag, registries);
                    CompoundTag full = be.saveWithoutMetadata(registries);
                    for (String k : new String[]{DEPTH, SPEED}) if (full.contains(k)) tag.put(k, full.get(k));
                });
        });
    }
}
