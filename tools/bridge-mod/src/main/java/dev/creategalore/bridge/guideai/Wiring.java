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
 * charged like a block); a funnel's filter and how many items it moves at a time ({@code Filter}, {@code FilterAmount}; the
 * cannon takes a List or Attribute Filter from its chest for it). Fuel the player adds by hand.
 *
 * <p>An entry is {@code {x, y, z, link: [first item, last item]}} or {@code {x, y, z, value: n}}, a mount's with
 * {@code tire: item} too, or {@code {x, y, z, flight: snbt}} with a Flight Control block's whole data (the server writes
 * those for the jets it lays out; the book never does), {@code {x, y, z, skin: block state}} for what a copycat wears,
 * {@code {x, y, z, takes: [...], amount: n}} for a filter, or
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

    /**
     * A filter slot's entry (a Brass Funnel, a Smart Chute, a belt's Brass Tunnel): what it lets through and how many at a
     * time (0 leaves that alone). {@code takes} holds words that name items: an item id, {@code #tag}, or what can be done
     * with an item (smeltable, smokable, washable, crushable, furnace_fuel ...), several in one string or apart; an item
     * passes if it fits any of them. A word with ! in front must not fit, and then every word has to hold.
     */
    static JsonObject filter(BlockPos at, List<String> takes, int amount) {
        JsonObject o = cell(at);
        JsonArray a = new JsonArray();
        takes.forEach(a::add);
        o.add("takes", a);
        o.addProperty("amount", amount);
        return o;
    }

    /** build_model's filters: the funnels the book sets itself. */
    static JsonObject filtersDefinition() {
        JsonObject o = new JsonObject(), p = new JsonObject(), takes = new JsonObject(), text = new JsonObject(), a = new JsonObject();
        o.addProperty("type", "object");
        for (String k : List.of("x", "y", "z", "amount")) {
            JsonObject number = new JsonObject();
            number.addProperty("type", "integer");
            p.add(k, number);
        }
        text.addProperty("type", "string");
        takes.addProperty("type", "array");
        takes.add("items", text);
        p.add("takes", takes);
        o.add("properties", p);
        JsonArray req = new JsonArray();
        p.keySet().forEach(req::add);
        o.add("required", req);
        o.addProperty("additionalProperties", false);
        a.addProperty("type", "array");
        a.addProperty("description", "Brass Funnel filters.");
        a.add("items", o);
        return a;
    }

    private static List<String> words(List<String> takes) {
        List<String> out = new java.util.ArrayList<>();
        for (String t : takes) for (String w : t.strip().toLowerCase(java.util.Locale.ROOT).split("[\\s,]+")) if (!w.isEmpty()) out.add(w);
        return out;
    }

    private static List<String> takes(JsonObject o) {
        List<String> out = new java.util.ArrayList<>();
        if (o.get("takes").isJsonArray()) for (JsonElement e : o.getAsJsonArray("takes")) if (e.isJsonPrimitive()) out.add(e.getAsString());
        return words(out);
    }

    /** The filters of the funnels among {@code cells}, as entries: what the wiring sets and what the blocks were saved with. */
    static Map<BlockPos, JsonObject> filters(JsonArray wiring, Map<BlockPos, BlockState> cells) {
        Map<BlockPos, BlockState> slots = new java.util.HashMap<>();
        cells.forEach((p, s) -> {
            if (filters(BuiltInRegistries.BLOCK.getKey(s.getBlock()).toString())) slots.put(p, s);
        });
        Map<BlockPos, CompoundTag> data = dataAt(wiring, slots);
        Map<BlockPos, JsonObject> out = new java.util.HashMap<>();
        for (BlockPos p : slots.keySet()) {
            CompoundTag t = data.getOrDefault(p, BlockData.at(p));
            if (t.contains("Filter") || t.contains("FilterAmount")) out.put(p, filter(p, filterWords(t.getCompound("Filter")), t.getInt("FilterAmount")));
        }
        return out;
    }

    /** A filter item in the words {@link #filter} takes; the other way round from {@link #filterItem}. */
    private static List<String> filterWords(CompoundTag item) {
        List<String> out = new java.util.ArrayList<>();
        String id = item.getString("id");
        CompoundTag parts = item.getCompound("components");
        if (id.equals("create:filter")) {
            String no = parts.getBoolean("create:filter_items_blacklist") ? "!" : "";
            for (net.minecraft.nbt.Tag t : parts.getList("create:filter_items", net.minecraft.nbt.Tag.TAG_COMPOUND))
                out.add(no + ((CompoundTag) t).getCompound("item").getString("id"));
        } else if (id.equals("create:attribute_filter")) {
            boolean none = parts.getString("create:attribute_filter_whitelist_mode").equals("blacklist");
            for (net.minecraft.nbt.Tag t : parts.getList("create:attribute_filter_matched_attributes", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
                CompoundTag a = ((CompoundTag) t).getCompound("attribute");
                String type = a.getString("type");
                out.add((((CompoundTag) t).getBoolean("inverted") != none ? "!" : "") + (type.equals("create:in_tag") ? "#" + a.getString("value")
                        : type.startsWith("create:") ? type.substring(7) : type));
            }
        } else if (!id.isEmpty() && !id.equals("minecraft:air")) out.add(id);
        return out;
    }

    /** What a filter entry lets through, in its own words; null when it lets everything through. */
    static String passes(JsonObject o) {
        List<String> words = takes(o);
        return words.isEmpty() ? null : String.join(" ", words);
    }

    /** Whether the word names one item rather than a kind of item. */
    private static boolean named(String word) {
        ResourceLocation id = ResourceLocation.tryParse(id(word));
        return !word.startsWith("#") && id != null && BuiltInRegistries.ITEM.containsKey(id);
    }

    private static boolean kind(String word) {
        ResourceLocation id = ResourceLocation.tryParse(word.contains(":") ? word : "create:" + word);
        return id != null && com.simibubi.create.api.registry.CreateBuiltInRegistries.ITEM_ATTRIBUTE_TYPE.get(id)
                instanceof com.simibubi.create.content.logistics.item.filter.attribute.SingletonItemAttribute.Type;
    }

    /** Why no filter can be made of {@code takes}, or null. */
    static String filterProblem(List<String> takes) {
        int items = 0, kinds = 0, not = 0;
        for (String raw : words(takes)) {
            boolean no = raw.startsWith("!");
            String w = no ? raw.substring(1) : raw;
            if (no) not++;
            if (w.startsWith("#")) {
                if (ResourceLocation.tryParse(w.substring(1)) == null) return "\"" + w + "\" isn't an item tag";
                kinds++;
            } else if (named(w)) items++;
            else if (kind(w)) kinds++;
            else return "\"" + w + "\" isn't an item, a #tag or something a filter knows (smeltable, smokable, blastable, washable, "
                        + "hauntable, crushable, consumable, compostable, furnace_fuel)";
        }
        if (items > 0 && kinds > 0) return "a filter holds either named items or kinds of item, not both (" + String.join(" ", takes) + ")";
        if (items > 0 && not > 0 && not < items) return "a filter of named items lets them all through or keeps them all out (" + String.join(" ", takes) + ")";
        return items > 18 ? "a List Filter holds 18 items" : null;
    }

    /** The filter as an item: the one item itself, a List Filter of several, or an Attribute Filter of kinds; null for none. */
    private static CompoundTag filterItem(List<String> words) {
        if (words.isEmpty()) return null;
        boolean not = words.stream().anyMatch(w -> w.startsWith("!"));
        CompoundTag parts = new CompoundTag();
        net.minecraft.nbt.ListTag list = new net.minecraft.nbt.ListTag();
        if (named(words.get(0).replace("!", ""))) {
            if (words.size() == 1 && !not) return stack(id(words.get(0)));
            for (String w : words) {
                CompoundTag slot = new CompoundTag();
                slot.putInt("slot", list.size());
                slot.put("item", stack(id(w.replace("!", ""))));
                list.add(slot);
            }
            parts.put("create:filter_items", list);
            if (not) parts.putBoolean("create:filter_items_blacklist", true);
        } else {
            for (String w : words) {
                boolean no = w.startsWith("!");
                String k = no ? w.substring(1) : w;
                CompoundTag attribute = new CompoundTag(), entry = new CompoundTag();
                attribute.putString("type", k.startsWith("#") ? "create:in_tag" : k.contains(":") ? k : "create:" + k);
                if (k.startsWith("#")) attribute.putString("value", ResourceLocation.parse(k.substring(1)).toString());
                else attribute.put("value", new CompoundTag());
                entry.put("attribute", attribute);
                entry.putBoolean("inverted", no);
                list.add(entry);
            }
            parts.putString("create:attribute_filter_whitelist_mode", not ? "whitelist_conj" : "whitelist_disj");
            parts.put("create:attribute_filter_matched_attributes", list);
        }
        CompoundTag item = stack(parts.contains("create:filter_items") ? "create:filter" : "create:attribute_filter");
        item.put("components", parts);
        return item;
    }

    /** Whether the block has a slot for a filter that also sets how many items it moves. */
    private static boolean filters(String id) {
        return id.equals("create:brass_belt_funnel") || id.equals("create:brass_funnel") || id.equals("create:smart_chute");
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
        // Saved settings are many in one: those now leaves out stay.
        CompoundTag was = before.has("nbt") ? nbtTag(before) : null, sets = now.has("nbt") ? nbtTag(now) : null;
        if (was != null && sets != null) {
            sets.getAllKeys().forEach(k -> was.put(k, sets.get(k)));
            o.addProperty("nbt", was.toString());
        }
        return o;
    }

    /** {@code before} with a block's data written anew: it wins over what the entry was given earlier. */
    static JsonObject rewritten(JsonObject before, JsonObject now) {
        CompoundTag sets = now.has("nbt") ? nbtTag(now) : null;
        if (before == null || sets == null) return merged(before, now);
        JsonObject o = before.deepCopy();
        if (sets.contains("ScrollValue")) o.remove("value");
        if (sets.contains("CurrentStack")) o.remove("tire");
        return merged(o, now);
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
        if (o.has("takes")) return filters(id) ? filterProblem(takes(o))
                : "a filter at " + where + ", which holds " + id + " (Brass Funnels and Smart Chutes keep one)";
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
        if (o.has("takes")) {
            CompoundTag item = filterItem(takes(o));
            int amount = Diagrams.intOr(o, "amount", 0);
            if (item != null) tag.put("Filter", item);
            if (amount > 0) {
                tag.putInt("FilterAmount", Math.min(64, amount));
                tag.putBoolean("UpTo", true);
            }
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
        List<String> filters = new java.util.ArrayList<>();
        boolean filterItems = false;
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
            if (o.has("nbt") && cells.get(at(o)) != null && !(cells.get(at(o)).getBlock() instanceof com.simibubi.create.content.kinetics.belt.BeltBlock)) settings++;
            if (o.has("takes")) {
                List<String> words = takes(o);
                BlockPos p = at(o);
                int amount = Diagrams.intOr(o, "amount", 0);
                filters.add(p.getX() + "," + p.getY() + "," + p.getZ() + " " + (words.isEmpty() ? "anything" : String.join(" ", words))
                        + (amount > 0 ? ", " + amount + " at a time" : ""));
                filterItems |= words.size() > 1 || !words.isEmpty() && !named(words.get(0));
            }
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
        if (links + values + tires + flight + skins + settings + glue + filters.size() + speeds.size() == 0 && blank.isEmpty()) return null;
        List<String> set = new java.util.ArrayList<>();
        if (links > 0) set.add(links + " Redstone Link frequenc" + (links == 1 ? "y" : "ies"));
        if (!speeds.isEmpty()) set.add(speeds.size() + " speed controller setting" + (speeds.size() == 1 ? "" : "s"));
        if (values > 0) set.add(values + " Wheel Mount suspension" + (values == 1 ? "" : "s"));
        if (tires > 0) set.add(tires + " Tire" + (tires == 1 ? "" : "s") + " in Wheel Mounts (the Schematicannon takes each "
                + "from its chest like a block; built by hand, a Tire goes on with a right-click on the mount's front, the face "
                + "it faces, where the wheel hangs)");
        if (flight > 0) set.add("every Create: Flight Control link and setting on its " + flight + " Flight Control blocks"
                + (nozzles ? " (and each thruster's Nozzle, which the Schematicannon takes from its chest like a block)" : ""));
        if (!filters.isEmpty()) set.add("the filter and amount on " + filters.size() + " funnel" + (filters.size() == 1 ? "" : "s") + " ("
                + String.join("; ", filters) + (filterItems ? "; the Schematicannon takes a List Filter for named items or an Attribute Filter "
                + "for kinds from its chest for each of those" : "") + ")");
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
