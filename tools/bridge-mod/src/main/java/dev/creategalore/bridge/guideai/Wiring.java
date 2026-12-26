package dev.creategalore.bridge.guideai;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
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
 * cannon takes a List or Attribute Filter from its chest for it). Anything else on a block (a Control Stand's modules, fuel)
 * the player sets by hand.
 *
 * <p>An entry is {@code {x, y, z, link: [first item, last item]}} or {@code {x, y, z, value: n}}, a mount's with
 * {@code tire: item} too, or {@code {x, y, z, flight: snbt}} with a Flight Control block's whole data (the server writes
 * those for the jets it lays out; the book never does), {@code {x, y, z, takes: [...], amount: n}} for a filter, or
 * {@code {x, y, z, data: snbt}} for a block's plain data a layout needs (a belt's casing, a chassis' reach); the model JSON carries them as {@code wiring}, the client turns
 * each into the block's data in the schematic it saves.
 */
public final class Wiring {
    private static final String LINK = "create:redstone_link";
    private static final String SPEED_CONTROLLER = "create:rotation_speed_controller";
    private static final String WHEEL_MOUNT = "offroad:wheel_mount";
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
        a.addProperty("description", "Brass Funnel filters (design_guide machine).");
        a.add("items", o);
        return a;
    }

    /** A block's plain data, for a layout of the server's own. */
    static JsonObject data(BlockPos at, String snbt) {
        JsonObject o = cell(at);
        o.addProperty("data", snbt);
        return o;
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

    /** The filter entries by the block they sit on. */
    static Map<BlockPos, JsonObject> filters(JsonArray wiring) {
        Map<BlockPos, JsonObject> out = new java.util.HashMap<>();
        for (JsonElement e : wiring) if (e.isJsonObject() && e.getAsJsonObject().has("takes")) out.put(at(e.getAsJsonObject()), e.getAsJsonObject());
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

    private static CompoundTag dataTag(JsonObject o) {
        try {
            return o.get("data").isJsonPrimitive() ? net.minecraft.nbt.TagParser.parseTag(o.get("data").getAsString()) : null;
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException | RuntimeException e) {
            return null;
        }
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
     * schematic never prints a bare mount (a mount without a Tire carries nothing).
     */
    static void fitTires(JsonArray wiring, Map<BlockPos, BlockState> cells) {
        Map<BlockPos, JsonObject> at = new java.util.HashMap<>();
        for (JsonElement e : wiring) if (e.isJsonObject()) at.putIfAbsent(at(e.getAsJsonObject()), e.getAsJsonObject());
        cells.forEach((p, st) -> {
            if (!BuiltInRegistries.BLOCK.getKey(st.getBlock()).toString().equals(WHEEL_MOUNT)) return;
            JsonObject o = at.get(p);
            if (o == null) {
                o = cell(p);
                wiring.add(o);
            }
            if (!o.has("tire")) o.addProperty("tire", TIRE);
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
            return null;
        }
        if (o.has("flight")) {
            if (!id.startsWith(FLIGHT)) return "Flight Control settings at " + where + ", which holds " + id + ", not a Flight Control block";
            return flightTag(o) == null ? "unreadable Flight Control settings at " + where : null;
        }
        if (o.has("takes")) return filters(id) ? filterProblem(takes(o))
                : "a filter at " + where + ", which holds " + id + " (Brass Funnels and Smart Chutes keep one)";
        if (o.has("data")) return state != null && dataTag(o) != null ? null : "unreadable data at " + where;
        if (o.has("tire")) {
            if (!id.equals(WHEEL_MOUNT)) return "a Tire at " + where + ", which holds " + id + ", not a Wheel Mount";
            if (!o.get("tire").isJsonPrimitive() || !dev.creategalore.bridge.WheelMountSchematics.isTire(ResourceLocation.tryParse(id(o.get("tire").getAsString()))))
                return "the Tire at " + where + " names " + o.get("tire") + ", which isn't one of Offroad's Tires";
        }
        if (o.has("value")) return id.equals(WHEEL_MOUNT) || id.equals(SPEED_CONTROLLER) ? null
                : "a setting at " + where + ", which holds " + id + " (only Wheel Mounts and speed controllers keep one)";
        if (o.has("tire")) return null;
        return "a wiring entry at " + where + " with nothing to set";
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
     * null if the entry sets nothing. Used by the client when it saves a model as a schematic.
     */
    public static CompoundTag nbt(JsonObject o) {
        if (o.has("flight")) return flightTag(o);
        if (o.has("data")) return dataTag(o);
        CompoundTag tag = new CompoundTag();
        if (o.has("takes")) {
            CompoundTag item = filterItem(takes(o));
            int amount = Diagrams.intOr(o, "amount", 0);
            if (item != null) tag.put("Filter", item);
            if (amount > 0) {
                tag.putInt("FilterAmount", Math.min(64, amount));
                tag.putBoolean("UpTo", true);
            }
            return tag.isEmpty() ? null : tag;
        }
        if (o.has("link") && o.get("link").isJsonArray()) {
            List<String> items = items(o);
            if (items == null) return null;
            tag.put("FrequencyFirst", stack(items.get(0)));
            tag.put("FrequencyLast", stack(items.get(1)));
            return tag;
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
    static String report(JsonArray wiring, Map<BlockPos, Float> speeds, Map<BlockPos, BlockState> cells) {
        int links = 0, values = 0, tires = 0, flight = 0;
        List<String> filters = new java.util.ArrayList<>();
        boolean filterItems = false;
        boolean nozzles = false;
        java.util.Set<BlockPos> linked = new java.util.HashSet<>();
        for (JsonElement e : wiring) {
            JsonObject o = e.getAsJsonObject();
            if (o.has("link")) {
                links++;
                linked.add(at(o));
            } else if (o.has("value") && cells.get(at(o)) != null
                    && BuiltInRegistries.BLOCK.getKey(cells.get(at(o)).getBlock()).toString().equals(WHEEL_MOUNT)) values++;
            if (o.has("tire")) tires++;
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
        if (links + values + tires + flight + filters.size() + speeds.size() == 0 && blank.isEmpty()) return null;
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
        StringBuilder s = new StringBuilder("Wiring: ");
        if (!set.isEmpty()) s.append("its schematic sets ").append(String.join(", ", set)).append(", so the Schematicannon "
                + "prints them ready (tell the player; built by hand, they set each as you say)");
        if (!blank.isEmpty()) {
            java.util.Collections.sort(blank);
            s.append(set.isEmpty() ? "" : "; ").append(blank.size()).append(" Redstone Link").append(blank.size() == 1 ? " has" : "s have")
                    .append(" no frequency in links (").append(String.join(" ", blank.subList(0, Math.min(8, blank.size()))))
                    .append(blank.size() > 8 ? " ..." : "").append("): give each its two items in links so the schematic carries them");
        }
        // What a schematic can't carry, for the parts this model has.
        java.util.Set<String> ids = new java.util.HashSet<>();
        cells.values().forEach(st -> ids.add(BuiltInRegistries.BLOCK.getKey(st.getBlock()).toString()));
        List<String> byHand = new java.util.ArrayList<>();
        if (ids.stream().anyMatch(id -> id.startsWith("aeroworks:") && id.endsWith("control_stand")))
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
