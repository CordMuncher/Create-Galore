package dev.creategalore.bridge;

import com.simibubi.create.api.schematic.requirement.SchematicRequirementRegistries;
import com.simibubi.create.content.schematics.requirement.ItemRequirement;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.FlowerPotBlock;

/**
 * Items for blocks the Schematicannon can't place: Create leaves out every block that has no item of its own, without a
 * word, so a print came out with its potted plants gone and its tall funnels one block high. A potted plant takes a
 * Flower Pot and the plant; the upper blocks of a Steam 'n' Rails smokestack take one more of that smokestack, as they
 * do when a player stacks them by hand.
 */
final class SchematicPrintItems {
    private static final String EXTENSION = "_extension";

    private SchematicPrintItems() {
    }

    /** As a fallback, so a mod that names the items for its own blocks (Supplementaries does for its pots) is still asked first. */
    static void register() {
        SchematicRequirementRegistries.BLOCKS.registerProvider(SchematicPrintItems::requirement);
    }

    private static SchematicRequirementRegistries.BlockRequirement requirement(Block block) {
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(block);
        if (block instanceof FlowerPotBlock pot) {
            ItemStack plant = new ItemStack(pot.getPotted());
            return plant.isEmpty() ? null : of(new ItemStack(Items.FLOWER_POT), plant);
        }
        if (id.getNamespace().equals("railways") && id.getPath().startsWith("smokestack_") && id.getPath().endsWith(EXTENSION)) {
            String base = id.getPath().substring(0, id.getPath().length() - EXTENSION.length());
            ItemStack stack = new ItemStack(BuiltInRegistries.BLOCK.get(id.withPath(base)));
            return stack.isEmpty() ? null : of(stack);
        }
        return null;
    }

    private static SchematicRequirementRegistries.BlockRequirement of(ItemStack... items) {
        ItemRequirement needs = new ItemRequirement(ItemRequirement.ItemUseType.CONSUME, List.of(items));
        return (state, be) -> needs;
    }
}
