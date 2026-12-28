package dev.creategalore.bridge.guideai;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour;
import com.simibubi.create.foundation.utility.BlockHelper;
import dev.creategalore.bridge.CopycatSkins;
import dev.creategalore.bridge.ThrusterHatchSchematics;
import dev.creategalore.bridge.WheelMountSchematics;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import net.createmod.catnip.levelWrappers.SchematicLevel;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CollectionTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NumericTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * What a player set a block to, besides its state: a Wheel Mount's Tire and suspension, an engine's speed, a link's
 * frequency, a filter, what a copycat wears. It is read by the rule Create's Schematicannon copies by, and of that only
 * the settings named here: some blocks also hand the cannon what they contain (a tank's fluid, a shell's tracer) or were
 * doing, and a copy of a build must not.
 */
final class BuildSettings {
    private static final int MAX_KINDS = 30, MAX_CELLS = 8, MAX_TEXT = 240;
    private static final String THROTTLE = "throttle_lever", MOUNT = "offroad:wheel_mount",
            FLIGHT = "create_flight_control:";
    /** Value panels, link frequencies, filters, lever positions, gearshift steps, arm targets, control layouts, sensor ranges, signs. */
    private static final Set<String> SETTINGS = Set.of("ScrollValue", "ScrollValue1", "ScrollValue2", "ScrollValueTowards", "DualRowValue",
            "FrequencyFirst", "FrequencyLast", "Filter", "FilterAmount", "UpTo", "Filters", "Mode", "Instructions", "InteractionPoints",
            "Modules", "ControllerData", "low_signal", "high_signal", "MinRange", "MaxRange", "LaserColor", "Rainbow", "front_text", "back_text",
            "is_waxed", "patterns", ThrusterHatchSchematics.HATCH);

    private BuildSettings() {
    }

    /** How this block is set, as its schematic carries it; null when it is set to nothing. */
    static CompoundTag of(Level level, BlockState state, BlockEntity be) {
        if (be == null) return null;
        CompoundTag t;
        try {
            t = BlockHelper.prepareBlockEntityData(level, state, be);
        } catch (RuntimeException | LinkageError e) {
            return null; // a block whose own code can't write it
        }
        if (t == null) return null;
        t = t.copy();
        String id = id(state);
        for (String k : List.copyOf(t.getAllKeys())) {
            Tag v = t.get(k);
            if (!setting(id, state, k, v) || v instanceof CompoundTag c && c.isEmpty() || v instanceof CollectionTag<?> l && l.isEmpty()) t.remove(k);
        }
        return t.isEmpty() ? null : t;
    }

    private static boolean setting(String id, BlockState state, String key, Tag value) {
        // Copycats and Flight Control blocks write only how they look and are set, and what they are charged with.
        if (BlockData.copycat(state) || id.startsWith(FLIGHT)) return !key.toLowerCase(Locale.ROOT).contains("energy");
        return SETTINGS.contains(key) || key.equals("State") && (id.endsWith("lever") || id.endsWith("switch"))
                || key.equals("CurrentStack") && id.equals(MOUNT) && value instanceof CompoundTag c && WheelMountSchematics.tire(c) != null;
    }

    /** The settings of a block standing in the world, as a model's wiring entry at {@code cell}; null for none. */
    static JsonObject standing(Level level, BlockPos at, BlockState state, BlockPos cell) {
        CompoundTag t = of(level, state, level.getBlockEntity(at));
        if (t == null) return null;
        // Where the throttle happens to stand isn't a setting: a printed craft waits for its driver.
        if (id(state).endsWith(THROTTLE)) t.remove("State");
        return Wiring.data(cell, t);
    }

    /**
     * The settings in a block written as commands do, {@code id[state]{data}}, as a wiring entry at cell 0 0 0; null
     * without data, or when it can't be set (then {@code problems} says what can).
     */
    static JsonObject written(String raw, BlockState state, Level level, String where, List<String> problems) {
        CompoundTag asked;
        try {
            asked = BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(), raw.strip(), true).nbt();
        } catch (CommandSyntaxException e) {
            return null; // told where the state is read
        }
        if (asked == null || asked.isEmpty()) return null;
        if (level == null) {
            problems.add(where + ": data in braces can't be read here");
            return null;
        }
        CompoundTag fresh = null, set = null;
        try {
            BlockEntity be = blockEntity(state, level);
            fresh = of(level, state, be);
            be = be == null ? null : blockEntity(state, level);
            if (be != null) {
                be.loadWithComponents(asked, level.registryAccess());
                // As far as its value panel goes, like a player's own setting.
                if (be instanceof SmartBlockEntity s && s.getBehaviour(ScrollValueBehaviour.TYPE) instanceof ScrollValueBehaviour v) v.setValue(v.getValue());
                set = of(level, state, be);
            }
        } catch (RuntimeException | LinkageError e) {
            problems.add(where + ": " + id(state) + " can't take " + asked);
            return null;
        }
        CompoundTag kept = new CompoundTag();
        for (String k : asked.getAllKeys()) {
            Tag now = set == null ? null : set.get(k);
            if (now == null) {
                problems.add(where + ": " + k + " isn't a setting a schematic carries on " + id(state) + ", or not with that value"
                        + (fresh == null ? "" : " (it has " + String.join(", ", new java.util.TreeSet<>(fresh.getAllKeys())) + ")"));
                return null;
            }
            if (now instanceof NumericTag n && asked.get(k) instanceof NumericTag a && n.getAsDouble() != a.getAsDouble()) {
                problems.add(where + ": " + id(state) + " can't be set to " + k + ":" + a + " (the nearest is " + n + ")");
                return null;
            }
            kept.put(k, now);
        }
        return Wiring.data(BlockPos.ZERO, kept);
    }

    private static BlockEntity blockEntity(BlockState state, Level level) {
        SchematicLevel world = new SchematicLevel(level);
        world.setBlock(BlockPos.ZERO, state, 0);
        return world.getBlockEntity(BlockPos.ZERO);
    }

    /** For each block that is still the one that stood there but is set otherwise: what changes ("ScrollValue 10 to 5"). */
    static Map<BlockPos, String> changed(Map<BlockPos, CompoundTag> had, Map<BlockPos, BlockState> base, Map<BlockPos, CompoundTag> has,
                                         Map<BlockPos, BlockState> cells) {
        Map<BlockPos, String> out = new HashMap<>();
        has.forEach((p, now) -> {
            BlockState was = base.get(p), is = cells.get(p);
            if (was == null || is == null || was.getBlock() != is.getBlock()) return;
            CompoundTag before = had.getOrDefault(p, new CompoundTag());
            BlockState worn = BlockData.copycat(is) ? CopycatSkins.skin(now) : null;
            if (worn != null) {
                if (!worn.equals(CopycatSkins.skin(before))) out.put(p, "to wear " + BlockStateParser.serialize(worn));
                return;
            }
            List<String> set = new ArrayList<>();
            for (String k : new java.util.TreeSet<>(now.getAllKeys())) {
                if (now.get(k).equals(before.get(k)) || k.equals("State") && id(is).endsWith(THROTTLE)) continue;
                set.add(k + (before.contains(k) ? " " + cut(before.get(k)) : "") + " to " + cut(now.get(k)));
            }
            if (!set.isEmpty()) out.put(p, String.join(", ", set));
        });
        return out;
    }

    private static String cut(Tag t) {
        String s = t.toString();
        return s.length() > MAX_TEXT ? s.substring(0, MAX_TEXT) + "..." : s;
    }

    /** What the copied blocks are set to, for the book: like settings together, each with the cells it is on; null for none. */
    static String report(JsonArray wiring, Map<BlockPos, BlockState> cells) {
        Map<String, List<BlockPos>> kinds = new TreeMap<>();
        int skins = 0, signs = 0;
        for (JsonElement e : wiring) {
            JsonObject o = e.getAsJsonObject();
            BlockState state = cells.get(Wiring.at(o));
            if (state == null) continue;
            if (o.has("skin")) {
                skins++;
                continue;
            }
            // Written text is the player's to read, not a setting.
            String id = id(state);
            if (id.startsWith("minecraft:") || id.equals("create:clipboard")) {
                signs++;
                continue;
            }
            CompoundTag t = Wiring.nbt(o, state);
            if (t == null) continue;
            kinds.computeIfAbsent(id + cut(t), k -> new ArrayList<>()).add(Wiring.at(o));
        }
        if (kinds.isEmpty() && skins + signs == 0) return null;
        List<String> out = new ArrayList<>();
        for (Map.Entry<String, List<BlockPos>> k : kinds.entrySet()) {
            if (out.size() >= MAX_KINDS) {
                out.add((kinds.size() - MAX_KINDS) + " more kinds");
                break;
            }
            List<String> at = new ArrayList<>();
            for (BlockPos p : k.getValue().subList(0, Math.min(MAX_CELLS, k.getValue().size()))) at.add(p.getX() + "," + p.getY() + "," + p.getZ());
            if (k.getValue().size() > MAX_CELLS) at.add("and " + (k.getValue().size() - MAX_CELLS) + " more");
            out.add(k.getKey() + " at " + String.join(" ", at));
        }
        if (skins > 0) out.add("what " + skins + (skins == 1 ? " copycat wears" : " copycats wear"));
        if (signs > 0) out.add("the text or pattern of " + signs + (signs == 1 ? " block" : " blocks"));
        return "How the player set these blocks came along, into this model and its schematic (what they contain didn't), by cell: "
                + String.join("; ", out) + ". To change one, write the block again with the new data in braces, as in a command: "
                + "offroad:wheel_mount[facing=west]{ScrollValue:5}; what you leave out stays as they set it.";
    }

    private static String id(BlockState s) {
        return BuiltInRegistries.BLOCK.getKey(s.getBlock()).toString();
    }
}
