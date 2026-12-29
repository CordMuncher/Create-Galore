package dev.creategalore.bridge.guideai;

import dev.creategalore.bridge.DiveDepthSchematics;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.creategalore.bridge.CopycatSkins;
import dev.creategalore.bridge.SchematicannonGlue;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A model of the book's (the JSON build_model makes) as a structure file, the format Create's Schematic and Quill writes
 * and its Schematic Table reads. The client saves it for the player; the casebook writes it to print on a test server.
 */
public final class ModelSchematic {
    private final Map<BlockPos, CompoundTag> data = new HashMap<>();
    private final List<int[]> glue = new ArrayList<>();

    /** What the model's schematic carries besides its blocks; {@code cells} gives the block at a cell, or null. */
    public ModelSchematic(JsonObject model, java.util.function.Function<BlockPos, BlockState> cells) {
        if (model.has("wiring") && model.get("wiring").isJsonArray()) {
            for (JsonElement e : model.getAsJsonArray("wiring")) {
                try {
                    BlockPos p = Wiring.at(e.getAsJsonObject());
                    BlockState state = cells.apply(p);
                    CompoundTag tag = state == null ? null : Wiring.nbt(e.getAsJsonObject(), state);
                    if (tag != null) data.merge(p, tag, CompoundTag::merge);
                } catch (RuntimeException ignored) {
                    // skip the entry
                }
            }
        }
        if (model.has("skins") && model.get("skins").isJsonObject()) {
            runs(model.getAsJsonObject("skins"), (p, skin) -> {
                BlockState state = cells.apply(p);
                if (!CopycatSkins.wears(state)) return;
                data.computeIfAbsent(p, k -> new CompoundTag()).merge(CopycatSkins.data(state, skin));
            });
        }
        if (model.has("glue") && model.get("glue").isJsonArray()) {
            try {
                glue.addAll(GlueBoxes.read(model.getAsJsonArray("glue")));
            } catch (RuntimeException ignored) {
                // no glue then
            }
        }
    }

    /** What the schematic sets on the block at a cell, or null. */
    public CompoundTag data(BlockPos p) {
        return data.get(p);
    }

    /**
     * Reads the compact form (a palette of states and runs [palette index, x, y, z, x2, y2, z2]). A block this game
     * doesn't know is left out.
     */
    public static void runs(JsonObject in, java.util.function.BiConsumer<BlockPos, BlockState> to) {
        List<BlockState> states = new ArrayList<>();
        for (JsonElement e : in.getAsJsonArray("palette")) {
            BlockState state = null;
            try {
                state = BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(), e.getAsString(), false).blockState();
            } catch (com.mojang.brigadier.exceptions.CommandSyntaxException | RuntimeException ignored) {
                // not on this game
            }
            states.add(state);
        }
        int max = Models.MAX_SIZE - 1;
        for (JsonElement e : in.getAsJsonArray("blocks")) {
            try {
                JsonArray r = e.getAsJsonArray();
                BlockState state = states.get(r.get(0).getAsInt());
                if (state == null) continue;
                for (BlockPos p : BlockPos.betweenClosed(Math.max(0, r.get(1).getAsInt()), Math.max(0, r.get(2).getAsInt()), Math.max(0, r.get(3).getAsInt()),
                        Math.min(max, r.get(4).getAsInt()), Math.min(max, r.get(5).getAsInt()), Math.min(max, r.get(6).getAsInt())))
                    to.accept(p.immutable(), state);
            } catch (RuntimeException ignored) {
                // skip the run
            }
        }
    }

    /** The structure file of a whole model, or null for one with nothing in it. */
    static CompoundTag of(JsonObject model) {
        Map<BlockPos, BlockState> cells = new HashMap<>();
        runs(model, cells::put);
        JsonArray size = model.getAsJsonArray("size");
        return new ModelSchematic(model, cells::get).structure(size.get(0).getAsInt(), size.get(1).getAsInt(), size.get(2).getAsInt(), cells::get);
    }

    /**
     * A saved schematic as a layout: its blocks, their settings and skins as wiring, its Super Glue boxes, and the speed
     * of each speed controller. Signals stay as saved: Wiring.freshSignals gives a build its own.
     */
    static Airships.Layout layout(CompoundTag saved, String summary) {
        ListTag palette = saved.getList("palette", Tag.TAG_COMPOUND), blocks = saved.getList("blocks", Tag.TAG_COMPOUND);
        List<BlockState> states = new ArrayList<>();
        for (int i = 0; i < palette.size(); i++)
            states.add(dev.creategalore.bridge.DiagonalJoins.placed(NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), palette.getCompound(i))));
        Map<BlockPos, BlockState> cells = new HashMap<>();
        Map<BlockPos, Float> speeds = new HashMap<>();
        JsonArray wiring = new JsonArray();
        for (int i = 0; i < blocks.size(); i++) {
            CompoundTag b = blocks.getCompound(i);
            ListTag at = b.getList("pos", Tag.TAG_INT);
            BlockPos p = new BlockPos(at.getInt(0), at.getInt(1), at.getInt(2));
            BlockState state = states.get(b.getInt("state"));
            if (state.isAir()) continue;
            cells.put(p, state);
            if (!b.contains("nbt", Tag.TAG_COMPOUND)) continue;
            CompoundTag nbt = b.getCompound("nbt");
            if (nbt.contains("ScrollValue") && BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath().equals("rotation_speed_controller"))
                speeds.put(p, (float) nbt.getInt("ScrollValue"));
            JsonObject entry = Wiring.data(p, nbt);
            if (entry != null) wiring.add(entry);
        }
        List<int[]> glue = new ArrayList<>();
        ListTag entities = saved.getList("entities", Tag.TAG_COMPOUND);
        for (int i = 0; i < entities.size(); i++) {
            CompoundTag e = entities.getCompound(i).getCompound("nbt");
            if (!e.getString("id").equals("create:super_glue")) continue;
            ListTag at = entities.getCompound(i).getList("pos", Tag.TAG_DOUBLE), from = e.getList("From", Tag.TAG_DOUBLE), to = e.getList("To", Tag.TAG_DOUBLE);
            int[] box = new int[6];
            for (int k = 0; k < 3; k++) {
                double a = at.getDouble(k) + from.getDouble(k), z = at.getDouble(k) + to.getDouble(k);
                box[k] = (int) Math.round(Math.min(a, z));
                box[k + 3] = (int) Math.round(Math.max(a, z)) - 1;
            }
            glue.add(box);
        }
        ListTag size = saved.getList("size", Tag.TAG_INT);
        return new Airships.Layout(cells, size.getInt(0), size.getInt(1), size.getInt(2), speeds, summary, wiring, glue);
    }

    /**
     * Every block but air, so a placed schematic never asks to clear what is around it. Flowing water and lava are left
     * out: their sources make them again once placed. A build with moving parts is saved standing at its start, as it is
     * built: the motion on the model is only drawn, the cells never move. How it is wired up goes with its blocks (each
     * Redstone Link's frequency, each speed controller's speed, each Wheel Mount's suspension, what a copycat wears) and
     * its Super Glue beside them, which Create's Schematicannon copies onto what it prints. Null for no blocks.
     */
    public CompoundTag structure(int sx, int sy, int sz, java.util.function.Function<BlockPos, BlockState> cells) {
        Map<BlockState, Integer> index = new HashMap<>();
        ListTag palette = new ListTag(), blocks = new ListTag();
        for (int y = 0; y < sy; y++)
            for (int z = 0; z < sz; z++)
                for (int x = 0; x < sx; x++) {
                    BlockPos p = new BlockPos(x, y, z);
                    BlockState state = cells.apply(p);
                    if (state == null || state.isAir() || !state.getFluidState().isEmpty() && state.getRenderShape() == RenderShape.INVISIBLE
                            && !state.getFluidState().isSource()) continue;
                    Integer i = index.get(state);
                    if (i == null) {
                        i = index.size();
                        index.put(state, i);
                        palette.add(NbtUtils.writeBlockState(state));
                    }
                    CompoundTag b = new CompoundTag();
                    b.put("pos", ints(x, y, z));
                    b.putInt("state", i);
                    CompoundTag set = data.get(p);
                    if (set != null) b.put("nbt", set.copy());
                    // A new Onboard Computer is set to 20 blocks and would dive before anyone is aboard.
                    if (DiveDepthSchematics.COMPUTER.equals(BuiltInRegistries.BLOCK.getKey(state.getBlock())) && !b.getCompound("nbt").contains(DiveDepthSchematics.DEPTH)) {
                        CompoundTag up = b.getCompound("nbt");
                        up.putInt(DiveDepthSchematics.DEPTH, 0);
                        b.put("nbt", up);
                    }
                    blocks.add(b);
                }
        if (blocks.isEmpty()) return null;
        CompoundTag tag = new CompoundTag();
        tag.put("size", ints(sx, sy, sz));
        tag.put("palette", palette);
        tag.put("blocks", blocks);
        ListTag entities = new ListTag();
        for (int[] b : glue) entities.add(SchematicannonGlue.entity(b));
        tag.put("entities", entities);
        return NbtUtils.addCurrentDataVersion(tag);
    }

    private static ListTag ints(int... values) {
        ListTag list = new ListTag();
        for (int v : values) list.add(IntTag.valueOf(v));
        return list;
    }
}
