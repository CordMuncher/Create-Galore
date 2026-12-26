package dev.creategalore.bridge.guideai;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.creategalore.bridge.CopycatSkins;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;

/**
 * How a model is wired up, carried into its schematic so the Schematicannon prints it set: each Redstone Link's two
 * frequency items, each Rotation Speed Controller's speed, each Wheel Mount's suspension and Tire, and a Create: Flight
 * Control block's links and settings. Create's Schematicannon keeps what a block entity marks as safe to copy: a link's
 * frequency and a block's value panel (written as {@code FrequencyFirst}/{@code FrequencyLast} and {@code ScrollValue}),
 * a mount's Tire, which the Bridge marks (WheelMountSchematics; the cannon takes a Tire from its chest for it), and
 * Flight Control's links and settings, which the Bridge marks too (FlightControlSchematics; a thruster's Nozzle is
 * charged like a block). Fuel the player adds by hand.
 *
 * <p>An entry is {@code {x, y, z, link: [first item, last item]}} or {@code {x, y, z, value: n}}, a mount's with
 * {@code tire: item} too, or {@code {x, y, z, flight: snbt}} with a Flight Control block's whole data (the server writes
 * those for the jets it lays out; the book never does), {@code {x, y, z, skin: block state}} for what a copycat wears, or
 * {@code {x, y, z, nbt: snbt}} for any other data a tested design's block was saved with (a lever's position, a Control
 * Stand's modules; the server's own designs only). One entry can hold several of them. The model JSON carries them as
 * {@code wiring}, and the skins, which are many, as runs in {@code skins}; the client turns each into the block's data in
 * the schematic it saves.
 */
public final class Wiring {
    private static final String LINK = "create:redstone_link";
    private static final String SPEED_CONTROLLER = "create:rotation_speed_controller";
    private static final String WHEEL_MOUNT = "offroad:wheel_mount";
    private static final String THROTTLE = "simulated:throttle_lever";
    /** Measured: holds 118 weight a wheel with the least drag. */
    private static final int SUSPENSION = 5;
    private static final String FLIGHT = "create_flight_control:";

    private Wiring() {
    }

    /** A link entry: the receiver or transmitter at {@code at} on the frequency of these two items. */
    static JsonObject link(BlockPos at, String first, String last) {
        JsonObject o = cell(at);
        JsonArray items = new JsonArray();
        items.add(first);
        items.add(last);
        o.add("link", items);
        return o;
    }

    /** A value-panel entry: the setting on the block at {@code at} (a speed controller's speed). */
    static JsonObject value(BlockPos at, int value) {
        JsonObject o = cell(at);
        o.addProperty("value", value);
        return o;
    }

    /** A Wheel Mount's entry: its suspension and the Tire in it. */
    static JsonObject mount(BlockPos at, int suspension, String tire) {
        JsonObject o = value(at, suspension);
        o.addProperty("tire", tire);
        return o;
    }

    /**
     * A Create: Flight Control block's entry: its data as the block writes it once linked and set ({@code set} merged
     * into a new block's), cut to what a schematic carries. Offsets in {@code set} run from this block, as Flight
     * Control stores them.
     */
    static JsonObject flight(BlockPos at, BlockState state, CompoundTag set) {
        JsonObject o = cell(at);
        o.addProperty("flight", dev.creategalore.bridge.FlightControlSchematics.data(state, set).toString());
        return o;
    }

    /** What the copycat at {@code at} wears. */
    static JsonObject skin(BlockPos at, BlockState skin) {
        JsonObject o = cell(at);
        o.addProperty("skin", net.minecraft.commands.arguments.blocks.BlockStateParser.serialize(skin));
        return o;
    }

    /** What a block was doing when it was saved, not how it is set: never carried. */
    private static final java.util.Set<String> RUNTIME = java.util.Set.of("id", "x", "y", "z", "Speed", "UUID", "Network", "Source",
            "ChangeTimer", "LastKnownPosition", "ReceivedChanged", "Receive", "GeneratedSpeed", "NeedsSpeedUpdate", "ExtraCogwheel", "SwivelCog");

    /**
     * The entry for a block of a saved schematic: its data as saved, less what it was doing at the time; a copycat's as
     * its skin. Null when nothing in it is worth carrying.
     */
    static JsonObject data(BlockPos at, CompoundTag saved) {
        CompoundTag t = saved.copy();
        RUNTIME.forEach(t::remove);
        if (t.isEmpty()) return null;
        BlockState worn = CopycatSkins.only(t) ? CopycatSkins.skin(t) : null;
        if (worn != null) return skin(at, worn);
        if (CopycatSkins.only(t)) return null;
        JsonObject o = cell(at);
        o.addProperty("nbt", t.toString());
        return o;
    }

    private static CompoundTag nbtTag(JsonObject o) {
        try {
            return o.get("nbt").isJsonPrimitive() ? net.minecraft.nbt.TagParser.parseTag(o.get("nbt").getAsString()) : null;
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException | RuntimeException e) {
            return null;
        }
    }

    /** The two entries for one cell as one: what {@code now} sets wins. */
    static JsonObject merged(JsonObject before, JsonObject now) {
        if (before == null) return now;
        JsonObject o = before.deepCopy();
        now.entrySet().forEach(e -> o.add(e.getKey(), e.getValue()));
        return o;
    }

    private static CompoundTag flightTag(JsonObject o) {
        try {
            return o.get("flight").isJsonPrimitive() ? net.minecraft.nbt.TagParser.parseTag(o.get("flight").getAsString()) : null;
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException | RuntimeException e) {
            return null;
        }
    }

    /** The Tire a Wheel Mount prints with when nothing names another: Offroad's standard one. */
    static final String TIRE = "offroad:tire";

    /**
     * Gives every Wheel Mount in {@code cells} a Tire in {@code wiring}, the standard one where its entry names none, so a
     * schematic never prints a bare mount (a mount without a Tire carries nothing), and the suspension that holds the
     * craft up best where none is set (a new mount has none, and the body lies on the ground). An inverted Throttle Lever
     * with no position set is saved at 15, which it sends as 0: a new one sends full power as soon as there is fuel.
     */
    static void fitTires(JsonArray wiring, Map<BlockPos, BlockState> cells) {
        Map<BlockPos, JsonObject> at = new java.util.HashMap<>();
        for (JsonElement e : wiring) if (e.isJsonObject()) at.putIfAbsent(at(e.getAsJsonObject()), e.getAsJsonObject());
        cells.forEach((p, st) -> {
            String id = BuiltInRegistries.BLOCK.getKey(st.getBlock()).toString();
            boolean parked = id.equals(THROTTLE) && st.getProperties().stream()
                    .anyMatch(k -> k.getName().equals("inverted") && Boolean.TRUE.equals(st.getValue(k)));
            if (!id.equals(WHEEL_MOUNT) && !parked) return;
            JsonObject o = at.get(p);
            if (o == null) {
                o = cell(p);
                wiring.add(o);
            }
            CompoundTag has = o.has("nbt") ? nbtTag(o) : null;
            if (parked) {
                if (has == null) o.addProperty("nbt", "{State:15}");
                return;
            }
            if (!o.has("tire") && (has == null || !has.contains("CurrentStack"))) o.addProperty("tire", TIRE);
            if (!o.has("value") && (has == null || !has.contains("ScrollValue"))) o.addProperty("value", SUSPENSION);
        });
    }

    private static JsonObject cell(BlockPos at) {
        JsonObject o = new JsonObject();
        o.addProperty("x", at.getX());
        o.addProperty("y", at.getY());
        o.addProperty("z", at.getZ());
        return o;
    }

    static BlockPos at(JsonObject o) {
        return new BlockPos(Diagrams.intOr(o, "x", 0), Diagrams.intOr(o, "y", 0), Diagrams.intOr(o, "z", 0));
    }

    /** The same entry moved to {@code to}. */
    static JsonObject moved(JsonObject o, BlockPos to) {
        JsonObject n = o.deepCopy();
        n.addProperty("x", to.getX());
        n.addProperty("y", to.getY());
        n.addProperty("z", to.getZ());
        return n;
    }

    /** Why the entry can't sit on {@code state} (the block at its cell, or null for air); null if it can. */
    static String problem(JsonObject o, BlockState state) {
        BlockPos p = at(o);
        String where = "cell " + p.getX() + "," + p.getY() + "," + p.getZ();
        String id = state == null ? "air" : BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
        if (o.has("link")) {
            if (!id.equals(LINK)) return "links names " + where + ", which holds " + id + ", not a Redstone Link";
            List<String> items = items(o);
            if (items == null) return "links at " + where + " needs two item ids";
            for (String item : items) {
                ResourceLocation rl = ResourceLocation.tryParse(item);
                if (rl == null || !BuiltInRegistries.ITEM.containsKey(rl) || rl.getPath().equals("air"))
                    return "links at " + where + " names " + item + ", which isn't an item";
            }
        }
        if (o.has("flight")) {
            if (!id.startsWith(FLIGHT)) return "Flight Control settings at " + where + ", which holds " + id + ", not a Flight Control block";
            if (flightTag(o) == null) return "unreadable Flight Control settings at " + where;
        }
        if (o.has("skin")) {
            if (!CopycatSkins.wears(state)) return "a skin at " + where + ", which holds " + id + " (only copycat blocks wear another block)";
            if (skinState(o) == null) return "the skin at " + where + " names " + o.get("skin") + ", which isn't a block";
        }
        if (o.has("nbt") && (state == null || nbtTag(o) == null)) return "saved settings at " + where + ", which holds " + id;
        if (o.has("tire")) {
            if (!id.equals(WHEEL_MOUNT)) return "a Tire at " + where + ", which holds " + id + ", not a Wheel Mount";
            if (!o.get("tire").isJsonPrimitive() || !dev.creategalore.bridge.WheelMountSchematics.isTire(ResourceLocation.tryParse(id(o.get("tire").getAsString()))))
                return "the Tire at " + where + " names " + o.get("tire") + ", which isn't one of Offroad's Tires";
        }
        if (o.has("value") && !id.equals(WHEEL_MOUNT) && !id.equals(SPEED_CONTROLLER))
            return "a setting at " + where + ", which holds " + id + " (only Wheel Mounts and speed controllers keep one)";
        return List.of("link", "flight", "skin", "nbt", "tire", "value").stream().anyMatch(o::has) ? null
                : "a wiring entry at " + where + " with nothing to set";
    }

    private static BlockState skinState(JsonObject o) {
        try {
            return net.minecraft.commands.arguments.blocks.BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(),
                    o.get("skin").getAsString(), false).blockState();
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException | RuntimeException e) {
            return null;
        }
    }

    /** Keeps the entries whose cells still hold a block they fit (a later version may have changed or removed it). */
    static JsonArray fitting(JsonArray wiring, Map<BlockPos, BlockState> cells) {
        JsonArray out = new JsonArray();
        for (JsonElement e : wiring)
            if (e.isJsonObject() && problem(e.getAsJsonObject(), cells.get(at(e.getAsJsonObject()))) == null) out.add(e);
        return out;
    }

    private static List<String> items(JsonObject o) {
        if (!o.get("link").isJsonArray() || o.getAsJsonArray("link").size() != 2) return null;
        JsonArray a = o.getAsJsonArray("link");
        if (!a.get(0).isJsonPrimitive() || !a.get(1).isJsonPrimitive()) return null;
        return List.of(id(a.get(0).getAsString()), id(a.get(1).getAsString()));
    }

    /** An item id with its namespace (stick: minecraft:stick). */
    static String id(String item) {
        String s = item.strip().toLowerCase(java.util.Locale.ROOT);
        return s.contains(":") ? s : "minecraft:" + s;
    }

    /**
     * The block's data the entry sets, as its block entity writes it (what a schematic's block carries as {@code nbt});
     * null if the entry sets nothing. {@code state} is the block at its cell. Used by the client when it saves a model as a
     * schematic, and by the checks.
     */
    public static CompoundTag nbt(JsonObject o, BlockState state) {
        CompoundTag tag = o.has("nbt") ? nbtTag(o) : null;
        if (tag == null) tag = new CompoundTag();
        if (o.has("flight")) {
            CompoundTag f = flightTag(o);
            if (f != null) tag.merge(f);
        }
        if (o.has("skin") && CopycatSkins.wears(state)) {
            BlockState skin = skinState(o);
            if (skin != null) tag.merge(CopycatSkins.data(state, skin));
        }
        if (o.has("link") && o.get("link").isJsonArray()) {
            List<String> items = items(o);
            if (items != null) {
                tag.put("FrequencyFirst", stack(items.get(0)));
                tag.put("FrequencyLast", stack(items.get(1)));
            }
        }
        if (o.has("value") && o.get("value").isJsonPrimitive()) tag.putInt("ScrollValue", o.get("value").getAsInt());
        if (o.has("tire") && o.get("tire").isJsonPrimitive()) {
            CompoundTag tire = new CompoundTag();
            tire.putString("id", id(o.get("tire").getAsString()));
            tire = dev.creategalore.bridge.WheelMountSchematics.tire(tire);
            if (tire != null) tag.put("CurrentStack", tire);
        }
        return tag.isEmpty() ? null : tag;
    }

    /** Each block's data as the model's schematic will carry it, for the checks. */
    static Map<BlockPos, CompoundTag> dataAt(JsonArray wiring, Map<BlockPos, BlockState> cells) {
        Map<BlockPos, CompoundTag> out = new java.util.HashMap<>();
        for (JsonElement e : wiring) {
            if (!e.isJsonObject()) continue;
            BlockPos p = at(e.getAsJsonObject());
            CompoundTag t = cells.containsKey(p) ? nbt(e.getAsJsonObject(), cells.get(p)) : null;
            if (t != null) out.merge(p, t, CompoundTag::merge);
        }
        return out;
    }

    /** What each copycat wears. */
    static Map<BlockPos, BlockState> skins(JsonArray wiring) {
        Map<BlockPos, BlockState> out = new java.util.HashMap<>();
        for (JsonElement e : wiring) {
            if (!e.isJsonObject()) continue;
            JsonObject o = e.getAsJsonObject();
            BlockState worn = o.has("skin") ? skinState(o) : o.has("nbt") ? CopycatSkins.skin(nbtTag(o)) : null;
            if (worn != null) out.put(at(o), worn);
        }
        return out;
    }

    /** The entries without their skins, which the model's JSON keeps as runs. */
    static JsonArray withoutSkins(JsonArray wiring) {
        JsonArray out = new JsonArray();
        for (JsonElement e : wiring) {
            JsonObject o = e.getAsJsonObject().deepCopy();
            o.remove("skin");
            if (o.size() > 3) out.add(o);
        }
        return out;
    }

    /** How the model being checked is wired up; empty while a live build is read. */
    private static final ThreadLocal<JsonArray> CURRENT = ThreadLocal.withInitial(JsonArray::new);

    static JsonArray current() {
        return CURRENT.get();
    }

    static void setCurrent(JsonArray wiring) {
        if (wiring == null) CURRENT.remove();
        else CURRENT.set(wiring);
    }

    /** The second item of a tested design's signals is swapped for one of these, so two builds don't work each other's parts. */
    private static final List<String> SIGNAL_ITEMS = signalItems();

    private static List<String> signalItems() {
        List<String> out = new java.util.ArrayList<>();
        for (net.minecraft.world.item.DyeColor c : net.minecraft.world.item.DyeColor.values())
            for (String kind : new String[] {"dye", "wool", "carpet", "concrete", "terracotta", "candle"}) out.add("minecraft:" + c.getName() + "_" + kind);
        for (String s : new String[] {"apple", "bread", "carrot", "potato", "beetroot", "wheat", "sugar_cane", "cactus", "pumpkin", "melon_slice",
                "egg", "feather", "string", "leather", "bone", "flint", "clay_ball", "brick", "paper", "book", "bowl", "stick", "bucket", "bamboo", "kelp",
                "ink_sac", "charcoal", "coal", "copper_ingot", "iron_nugget", "gold_nugget", "sand", "gravel", "dirt", "cobblestone", "andesite",
                "diorite", "granite", "glass", "torch", "ladder", "oak_sapling", "birch_sapling", "spruce_sapling", "poppy", "dandelion",
                "cornflower", "azure_bluet", "oxeye_daisy", "sugar", "snowball", "arrow"}) out.add("minecraft:" + s);
        return List.copyOf(out);
    }

    /**
     * Gives the signals in {@code wiring} a key of their own: every pair's second item is swapped for a fresh one,
     * the same one in the links, a Lectern Controller's keys and a Control Stand's modules, so the parts of one build
     * still find each other. Call it once for everything a build is made of, before the player's or book's own links.
     * The same {@code key} gives the same items, so a part added in a later version works with the parts already there.
     */
    static JsonArray freshSignals(JsonArray wiring, long key) {
        java.util.Set<String> used = new java.util.HashSet<>(), lasts = new java.util.TreeSet<>();
        java.util.function.BinaryOperator<String> collect = (first, last) -> {
            used.add(first);
            used.add(last);
            lasts.add(last);
            return last;
        };
        for (JsonElement e : wiring) if (e.isJsonObject()) signals(e.getAsJsonObject(), collect);
        Map<String, String> swap = new java.util.HashMap<>();
        for (String last : lasts) {
            int from = (int) Math.floorMod(new java.util.Random(key * 31 + last.hashCode()).nextLong(), (long) SIGNAL_ITEMS.size());
            for (int i = 0; i < SIGNAL_ITEMS.size() && !swap.containsKey(last); i++) {
                String item = SIGNAL_ITEMS.get((from + i) % SIGNAL_ITEMS.size());
                if (used.add(item)) swap.put(last, item);
            }
        }
        JsonArray out = new JsonArray();
        for (JsonElement e : wiring) out.add(e.isJsonObject() ? signals(e.getAsJsonObject(), (first, last) -> swap.getOrDefault(last, last)) : e);
        return out;
    }

    /** The entry with every signal pair's second item as {@code last} gives it (from the pair's first and second). */
    private static JsonObject signals(JsonObject entry, java.util.function.BinaryOperator<String> last) {
        JsonObject o = entry.deepCopy();
        List<String> items = o.has("link") && o.get("link").isJsonArray() ? items(o) : null;
        if (items != null) {
            JsonArray a = new JsonArray();
            a.add(items.get(0));
            a.add(last.apply(items.get(0), items.get(1)));
            o.add("link", a);
        }
        CompoundTag t = o.has("nbt") ? nbtTag(o) : null;
        if (t != null) {
            signals(t, last);
            o.addProperty("nbt", t.toString());
        }
        return o;
    }

    private static void signals(CompoundTag t, java.util.function.BinaryOperator<String> last) {
        if (t.contains("FrequencyFirst", net.minecraft.nbt.Tag.TAG_COMPOUND) || t.contains("FrequencyLast", net.minecraft.nbt.Tag.TAG_COMPOUND))
            pair(t.getCompound("FrequencyFirst"), t.getCompound("FrequencyLast"), last);
        // A Lectern Controller's keys: two slots a key, the pair's items in turn.
        net.minecraft.nbt.ListTag keys = t.getList("ControllerData", net.minecraft.nbt.Tag.TAG_COMPOUND);
        Map<Integer, CompoundTag> slots = new java.util.HashMap<>();
        for (int i = 0; i < keys.size(); i++) slots.put(keys.getCompound(i).getInt("slot"), keys.getCompound(i).getCompound("item"));
        slots.forEach((slot, item) -> {
            if (slot % 2 == 1) pair(slots.getOrDefault(slot - 1, new CompoundTag()), item, last);
        });
        for (String k : t.getAllKeys()) {
            net.minecraft.nbt.Tag v = t.get(k);
            if (v instanceof CompoundTag c) signals(c, last);
            else if (v instanceof net.minecraft.nbt.ListTag l && l.getElementType() == net.minecraft.nbt.Tag.TAG_COMPOUND && !k.equals("ControllerData")) {
                // A Control Stand module's channel: its pairs one after the other.
                if (k.equals("frequency_items")) for (int i = 1; i < l.size(); i += 2) pair(l.getCompound(i - 1), l.getCompound(i), last);
                else for (int i = 0; i < l.size(); i++) signals(l.getCompound(i), last);
            }
        }
    }

    private static void pair(CompoundTag first, CompoundTag second, java.util.function.BinaryOperator<String> last) {
        if (!second.contains("id", net.minecraft.nbt.Tag.TAG_STRING)) return;
        second.putString("id", last.apply(first.getString("id"), second.getString("id")));
    }

    /** One of the item, as Create writes a frequency slot's stack. */
    private static CompoundTag stack(String item) {
        CompoundTag t = new CompoundTag();
        t.putString("id", item);
        t.putInt("count", 1);
        return t;
    }

    /**
     * What the book is told about the model's wiring: what its schematic sets, and which Redstone Links it leaves blank
     * (the player sets those by hand); null for a model with neither.
     */
    static String report(JsonArray wiring, Map<BlockPos, Float> speeds, Map<BlockPos, BlockState> cells, int glue) {
        int skins = 0, settings = 0, links = 0, values = 0, tires = 0, flight = 0;
        int stands = 0;
        boolean nozzles = false;
        java.util.Set<BlockPos> linked = new java.util.HashSet<>();
        for (JsonElement e : wiring) {
            JsonObject o = e.getAsJsonObject();
            CompoundTag saved = o.has("nbt") ? nbtTag(o) : null;
            if (saved != null && saved.contains("Modules")) stands++;
            if (saved != null && saved.contains("FrequencyFirst")) linked.add(at(o));
            if (saved != null && saved.contains("CurrentStack")) tires++;
            if (o.has("link")) {
                links++;
                linked.add(at(o));
            } else if (o.has("value") && cells.get(at(o)) != null
                    && BuiltInRegistries.BLOCK.getKey(cells.get(at(o)).getBlock()).toString().equals(WHEEL_MOUNT)) values++;
            if (o.has("tire")) tires++;
            if (o.has("skin")) skins++;
            if (o.has("nbt")) settings++;
            if (o.has("flight")) {
                flight++;
                CompoundTag f = flightTag(o);
                nozzles |= f != null && f.getBoolean("hasNozzle");
            }
        }
        List<String> blank = new java.util.ArrayList<>();
        cells.forEach((p, st) -> {
            if (!linked.contains(p) && BuiltInRegistries.BLOCK.getKey(st.getBlock()).toString().equals(LINK))
                blank.add(p.getX() + "," + p.getY() + "," + p.getZ());
        });
        if (links + values + tires + flight + skins + settings + glue + speeds.size() == 0 && blank.isEmpty()) return null;
        List<String> set = new java.util.ArrayList<>();
        if (links > 0) set.add(links + " Redstone Link frequenc" + (links == 1 ? "y" : "ies"));
        if (!speeds.isEmpty()) set.add(speeds.size() + " speed controller setting" + (speeds.size() == 1 ? "" : "s"));
        if (values > 0) set.add(values + " Wheel Mount suspension" + (values == 1 ? "" : "s"));
        if (tires > 0) set.add(tires + " Tire" + (tires == 1 ? "" : "s") + " in Wheel Mounts (the Schematicannon takes each "
                + "from its chest like a block; built by hand, a Tire goes on with a right-click on the mount's front, the face "
                + "it faces, where the wheel hangs)");
        if (flight > 0) set.add("every Create: Flight Control link and setting on its " + flight + " Flight Control blocks"
                + (nozzles ? " (and each thruster's Nozzle, which the Schematicannon takes from its chest like a block)" : ""));
        if (settings > 0) set.add("the saved settings of " + settings + (settings == 1 ? " block" : " blocks") + " (levers, keys, sensors, frequencies)");
        if (skins > 0) set.add("the block each of " + skins + (skins == 1 ? " copycat" : " copycats") + " wears (one of that block each, from the cannon's chest)");
        StringBuilder s = new StringBuilder("Wiring: ");
        if (!set.isEmpty()) s.append("its schematic sets ").append(String.join(", ", set)).append(", so the Schematicannon "
                + "prints them ready (tell the player; built by hand, they set each as you say)");
        if (!blank.isEmpty()) {
            java.util.Collections.sort(blank);
            s.append(set.isEmpty() ? "" : "; ").append(blank.size()).append(" Redstone Link").append(blank.size() == 1 ? " has" : "s have")
                    .append(" no frequency in links (").append(String.join(" ", blank.subList(0, Math.min(8, blank.size()))))
                    .append(blank.size() > 8 ? " ..." : "").append("): give each its two items in links so the schematic carries them");
        }
        if (glue > 0) s.append(set.isEmpty() && blank.isEmpty() ? "" : ". ").append("Super Glue: the schematic carries ").append(glue)
                .append(glue == 1 ? " glue box" : " glue boxes").append(", one use of Super Glue each from the cannon's chest, so a printed "
                        + "craft assembles whole and what turns on a bearing stays free; built by hand, the player glues it");
        // What a schematic can't carry, for the parts this model has.
        java.util.Set<String> ids = new java.util.HashSet<>();
        cells.values().forEach(st -> ids.add(BuiltInRegistries.BLOCK.getKey(st.getBlock()).toString()));
        List<String> byHand = new java.util.ArrayList<>();
        if (stands == 0 && ids.stream().anyMatch(id -> id.startsWith("aeroworks:") && id.endsWith("control_stand")))
            byHand.add("the Control Stand's modules and their frequencies");
        long mounts = cells.values().stream().filter(st -> BuiltInRegistries.BLOCK.getKey(st.getBlock()).toString().equals(WHEEL_MOUNT)).count();
        if (mounts > tires) byHand.add("a Tire in each Wheel Mount without one in the schematic (right-click the mount's front, "
                + "the face it faces, with it)");
        if (!byHand.isEmpty()) s.append(". Not carried, so the player adds them: ").append(String.join(", ", byHand));
        return s.append('.').toString();
    }

    /** The cell an entry is at, for the client. */
    public static int[] cellOf(JsonObject o) {
        BlockPos p = at(o);
        return new int[] {p.getX(), p.getY(), p.getZ()};
    }
}
