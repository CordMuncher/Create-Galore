package dev.creategalore.bridge;

import com.copycatsplus.copycats.foundation.copycat.multistate.IMultiStateCopycatBlock;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.fml.ModList;

/**
 * What a copycat block wears, as its block entity saves it: Create's and most Copycats+ blocks keep one material, a
 * Copycats+ slab, step or other block of several parts keeps one for each part.
 */
public final class CopycatSkins {
    private static final String PARTS = "material_data";

    private CopycatSkins() {
    }

    /** Whether a block can wear another one. */
    public static boolean wears(BlockState state) {
        return state != null && state.getBlock() instanceof net.minecraft.world.level.block.EntityBlock
                && BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath().contains("copycat");
    }

    /** The data of {@code copycat} wearing {@code skin} all over. */
    public static CompoundTag data(BlockState copycat, BlockState skin) {
        CompoundTag tag = new CompoundTag();
        if (ModList.get().isLoaded("copycats") && Parts.of(copycat)) tag.put(PARTS, Parts.data(copycat, skin));
        else {
            tag.put("Material", NbtUtils.writeBlockState(skin));
            tag.put("Item", item(skin));
            tag.putBoolean("EnableCT", true);
        }
        return tag;
    }

    /** The block a copycat with this data wears (the first one, for a block of several parts); null for a bare one. */
    public static BlockState skin(CompoundTag data) {
        if (data == null) return null;
        CompoundTag material = data.getCompound("Material");
        if (data.contains(PARTS, Tag.TAG_COMPOUND)) {
            CompoundTag parts = data.getCompound(PARTS);
            for (String k : new java.util.TreeSet<>(parts.getAllKeys())) {
                CompoundTag m = parts.getCompound(k).getCompound("material");
                if (material.isEmpty() || material.getString("Name").endsWith("copycat_base")) material = m;
            }
        }
        if (!material.contains("Name", Tag.TAG_STRING)) return null;
        BlockState state = NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), material);
        return state.isAir() || BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath().equals("copycat_base") ? null : state;
    }

    /** Whether the data says nothing but what a copycat wears, the same block on each of its parts. */
    public static boolean only(CompoundTag data) {
        if (!data.getAllKeys().stream().allMatch(k -> k.equals("Material") || k.equals("Item") || k.equals("EnableCT") || k.equals("id") || k.equals(PARTS)))
            return false;
        CompoundTag parts = data.getCompound(PARTS);
        java.util.Set<net.minecraft.nbt.Tag> worn = new java.util.HashSet<>();
        for (String k : parts.getAllKeys()) {
            CompoundTag m = parts.getCompound(k).getCompound("material");
            if (!m.isEmpty() && !m.getString("Name").endsWith("copycat_base")) worn.add(m);
        }
        return worn.size() <= 1;
    }

    private static CompoundTag item(BlockState skin) {
        CompoundTag item = new CompoundTag();
        item.putString("id", BuiltInRegistries.ITEM.getKey(skin.getBlock().asItem()).toString());
        item.putInt("count", 1);
        return item;
    }

    /** Loaded only with Copycats+. */
    private static final class Parts {
        static boolean of(BlockState copycat) {
            return copycat.getBlock() instanceof IMultiStateCopycatBlock;
        }

        static CompoundTag data(BlockState copycat, BlockState skin) {
            IMultiStateCopycatBlock block = (IMultiStateCopycatBlock) copycat.getBlock();
            CompoundTag parts = new CompoundTag();
            for (String part : block.storageProperties()) {
                if (!block.partExists(copycat, part)) continue;
                CompoundTag one = new CompoundTag();
                one.put("material", NbtUtils.writeBlockState(skin));
                one.put("consumedItem", item(skin));
                one.putBoolean("enableCT", true);
                parts.put(part, one);
            }
            return parts;
        }
    }
}
