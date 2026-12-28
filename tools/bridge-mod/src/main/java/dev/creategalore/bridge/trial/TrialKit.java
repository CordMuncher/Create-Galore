package dev.creategalore.bridge.trial;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * What a player finds in their hands in the test world: the Field Guide, the way out, a wrench, goggles and glue, and
 * fuel for whatever the build burns. It never runs out, since a used stack is topped up a moment later, and none of it
 * ever leaves.
 */
final class TrialKit {
    /** The way out sits in the last slot of the hotbar. */
    static final int WAKE_SLOT = 8;

    private final List<ItemStack> hotbar = new ArrayList<>(), pack = new ArrayList<>();

    private TrialKit() {
    }

    static TrialKit of(Set<String> blocks) {
        TrialKit kit = new TrialKit();
        kit.hotbar.add(guide());
        kit.hotbar.add(full(Items.COAL_BLOCK));
        kit.add(kit.hotbar, "create:wrench", "create:goggles", "create:super_glue");
        kit.hotbar.add(new ItemStack(Items.WATER_BUCKET));
        // With it on them the exact warmth of the air shows beside the hotbar.
        kit.add(kit.hotbar, "cold_sweat:thermometer");
        List<ItemStack> fuel = new ArrayList<>();
        if (blocks.stream().anyMatch(TrialKit::burnsLiquid)) {
            fuel.add(new ItemStack(Items.LAVA_BUCKET));
            kit.add(fuel, "tfmg:gasoline_bucket", "tfmg:diesel_bucket", "tfmg:kerosene_bucket", "tfmg:lpg_bucket");
        }
        if (blocks.stream().anyMatch(id -> id.startsWith("tfmg:") && id.endsWith("_engine")))
            kit.add(fuel, "tfmg:lubrication_oil_bucket", "tfmg:cooling_fluid_bucket");
        if (blocks.contains("create:blaze_burner")) kit.add(fuel, "create:blaze_cake");
        if (blocks.stream().anyMatch(id -> id.startsWith("createnuclear:"))) kit.add(fuel, "createnuclear:uranium_rod", "createnuclear:graphite_rod");
        for (ItemStack s : fuel) (kit.hotbar.size() < WAKE_SLOT ? kit.hotbar : kit.pack).add(s);
        kit.pack.add(full(Items.COAL));
        kit.pack.add(full(Items.COAL_BLOCK));
        return kit;
    }

    private static boolean burnsLiquid(String id) {
        return id.contains("thruster") && !id.contains("solid_fuel") && !id.contains("ion_") || id.endsWith("fluid_tank") || id.contains("liquid_burner")
                || id.startsWith("tfmg:") && id.endsWith("_engine");
    }

    private void add(List<ItemStack> to, String... ids) {
        for (String id : ids) BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(id)).ifPresent(item -> to.add(full(item)));
    }

    private static ItemStack full(Item item) {
        ItemStack stack = new ItemStack(item);
        stack.setCount(stack.getMaxStackSize());
        return stack;
    }

    @SuppressWarnings("unchecked")
    private static ItemStack guide() {
        ItemStack book = new ItemStack(BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath("modonomicon", "modonomicon_red"))
                .orElse(Items.BOOK));
        DataComponentType<?> id = BuiltInRegistries.DATA_COMPONENT_TYPE.get(ResourceLocation.fromNamespaceAndPath("modonomicon", "book_id"));
        if (id != null) book.set((DataComponentType<ResourceLocation>) id, ResourceLocation.fromNamespaceAndPath("create_galore", "field_guide"));
        return book;
    }

    /** Empties the player's hands and hands out the kit. */
    void give(ServerPlayer player) {
        Inventory inv = player.getInventory();
        inv.clearContent();
        for (int i = 0; i < hotbar.size(); i++) inv.setItem(i, hotbar.get(i).copy());
        inv.setItem(WAKE_SLOT, new ItemStack(Trials.WAKE_UP.get()));
        for (int i = 0; i < pack.size(); i++) inv.setItem(Inventory.getSelectionSize() + i, pack.get(i).copy());
        inv.selected = 0;
        player.inventoryMenu.broadcastChanges();
    }

    /** Puts back what was used up. A stack moved elsewhere in the inventory stays where the player put it. */
    void refill(ServerPlayer player) {
        for (int i = 0; i < hotbar.size(); i++) refill(player, i, hotbar.get(i));
        refill(player, WAKE_SLOT, new ItemStack(Trials.WAKE_UP.get()));
        for (int i = 0; i < pack.size(); i++) refill(player, Inventory.getSelectionSize() + i, pack.get(i));
    }

    private void refill(ServerPlayer player, int slot, ItemStack want) {
        Inventory inv = player.getInventory();
        ItemStack there = inv.getItem(slot);
        if (ItemStack.isSameItemSameComponents(there, want)) {
            if (there.getCount() < want.getCount()) there.setCount(want.getCount());
            return;
        }
        // A bucket poured out where it stood fills again.
        if (there.is(Items.BUCKET) || there.is(want.getItem())) {
            inv.setItem(slot, want.copy());
            return;
        }
        if (!there.isEmpty()) return;
        if (player.containerMenu.getCarried().is(want.getItem())) return;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (i != slot && s.is(want.getItem()) && !(isKit(i, s))) return;
        }
        inv.setItem(slot, want.copy());
    }

    /** Whether slot i holds its own kit stack (two slots may want the same item). */
    private boolean isKit(int i, ItemStack s) {
        ItemStack own = i < hotbar.size() ? hotbar.get(i) : i >= Inventory.getSelectionSize() && i - Inventory.getSelectionSize() < pack.size()
                ? pack.get(i - Inventory.getSelectionSize()) : ItemStack.EMPTY;
        return s.is(own.getItem());
    }
}
