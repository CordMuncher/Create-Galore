package dev.creategalore.bridge.guideai;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/**
 * What the blocks being checked carry besides their states: a link's frequency, a lever's position, a mount's suspension,
 * what a copycat wears. The checks read it here, wherever it comes from (a model's wiring, a schematic's block data, the
 * block entities of a build in the world). With none set the checks only know the states, and say nothing about settings.
 */
final class BlockData {
    private static final ThreadLocal<Map<BlockPos, CompoundTag>> SET = new ThreadLocal<>();
    private static final ThreadLocal<List<BoundingBox>> GLUE = new ThreadLocal<>();

    private BlockData() {
    }

    /** Runs {@code body} with {@code data} as the checked blocks' data; null leaves it unknown. */
    static <T> T with(Map<BlockPos, CompoundTag> data, Supplier<T> body) {
        Map<BlockPos, CompoundTag> before = SET.get();
        SET.set(data);
        try {
            return body.get();
        } finally {
            if (before == null) SET.remove();
            else SET.set(before);
        }
    }

    /** As above, with the Super Glue boxes that hold the build together as well. */
    static <T> T with(Map<BlockPos, CompoundTag> data, List<BoundingBox> glue, Supplier<T> body) {
        List<BoundingBox> before = GLUE.get();
        GLUE.set(glue);
        try {
            return with(data, body);
        } finally {
            if (before == null) GLUE.remove();
            else GLUE.set(before);
        }
    }

    /** The Super Glue boxes the build comes with; empty when it has none or they aren't known. */
    static List<BoundingBox> glue() {
        List<BoundingBox> glue = GLUE.get();
        return glue == null ? List.of() : glue;
    }

    /** Whether the blocks' data is known: then a block with none has its defaults. */
    static boolean known() {
        return SET.get() != null;
    }

    /** The block's data as its block entity writes it; an empty tag when it has none or it isn't known. */
    static CompoundTag at(BlockPos p) {
        Map<BlockPos, CompoundTag> data = SET.get();
        CompoundTag t = data == null ? null : data.get(p);
        return t == null ? new CompoundTag() : t;
    }

    /** What the copycat at {@code p} wears, or {@code s}, the block itself, when it is no copycat or its skin isn't known. */
    static BlockState look(BlockPos p, BlockState s) {
        CompoundTag t = at(p);
        if (!t.contains("Material", net.minecraft.nbt.Tag.TAG_COMPOUND) || !copycat(s)) return s;
        BlockState skin = net.minecraft.nbt.NbtUtils.readBlockState(net.minecraft.core.registries.BuiltInRegistries.BLOCK.asLookup(), t.getCompound("Material"));
        return skin.isAir() ? s : skin;
    }

    /** Whether {@code s} is a copycat: a shape that looks like whatever block it is given. */
    static boolean copycat(BlockState s) {
        return net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath().startsWith("copycat_");
    }

    /** The speed each Rotation Speed Controller is set to, out of its data. */
    static Map<BlockPos, Float> speeds(Map<BlockPos, BlockState> cells, Map<BlockPos, CompoundTag> data) {
        Map<BlockPos, Float> out = new HashMap<>();
        data.forEach((p, t) -> {
            BlockState s = cells.get(p);
            if (s != null && t.contains("ScrollValue") && net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(s.getBlock())
                    .toString().equals("create:rotation_speed_controller")) out.put(p, (float) t.getInt("ScrollValue"));
        });
        return out;
    }
}
