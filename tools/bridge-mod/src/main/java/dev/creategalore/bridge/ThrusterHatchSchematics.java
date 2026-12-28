package dev.creategalore.bridge;

import com.simibubi.create.api.schematic.nbt.PartialSafeNBT;
import com.simibubi.create.api.schematic.nbt.SafeNbtWriterRegistry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;

/**
 * A Solid Fuel Thruster prints from a schematic with its hatch as it was saved. The thruster holds one fuel item, and only
 * with its hatch open (a right-click with a Wrench) takes the next one from the container at its intake; Create Propulsion
 * doesn't mark the hatch safe to copy, so every printed thruster came out shut and burned out beside a full barrel. Only
 * the hatch is copied, never the fuel inside.
 */
public final class ThrusterHatchSchematics {
    public static final ResourceLocation THRUSTER = ResourceLocation.fromNamespaceAndPath("createpropulsion", "solid_fuel_thruster");
    /** Its block entity's type, which has a name of its own. */
    private static final ResourceLocation TYPE = ResourceLocation.fromNamespaceAndPath("createpropulsion", "solid_fuel_thruster_block_entity");
    /** Where the thruster keeps whether its hatch is open. */
    public static final String HATCH = "HatchOpen";

    private ThrusterHatchSchematics() {
    }

    static void register(IEventBus modBus) {
        modBus.addListener((FMLCommonSetupEvent event) -> event.enqueueWork(ThrusterHatchSchematics::install));
    }

    private static void install() {
        BuiltInRegistries.BLOCK_ENTITY_TYPE.getOptional(TYPE).ifPresent(type -> {
            if (SafeNbtWriterRegistry.REGISTRY.get(type) == null)
                SafeNbtWriterRegistry.REGISTRY.register(type, (be, tag, registries) -> {
                    if (be instanceof PartialSafeNBT safe) safe.writeSafe(tag, registries);
                    if (be.saveWithoutMetadata(registries).getBoolean(HATCH)) tag.putBoolean(HATCH, true);
                });
        });
    }
}
