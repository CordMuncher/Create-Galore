package dev.creategalore.bridge.guideai;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Finished designs and reusable parts the book builds from: schematics that were printed, assembled and driven or flown on a
 * test server, kept as data files instead of code. {@code data/create_galore_bridge/book_designs/<kind>/<name>.nbt} is a
 * whole craft, {@code <kind>/parts/<name>.nbt} a part, each a Create schematic (blocks, their settings, Super Glue) with a
 * {@code .json} beside it saying what it is:
 *
 * <pre>{"title", "about", "facts": [], "use": [], "colors": {"main": ["red"], "trim": ["minecraft:white_concrete"]},
 * "versions": {"midnight": "white=black, red=orange"}, "size", "open": true, "tested", "default": true, "joins",
 * "origin": [x, y, z], "cells": {"power comes out": "2 3 1"}, "free": [[x1, y1, z1, x2, y2, z2]], "labels": []}</pre>
 *
 * <p>A colour group is a list of dyes, woods and block ids, under any name; a version is a line of paint, after {@code @file}
 * when it has a schematic of its own ({@code "@balloon_rainbow"}). {@code origin} is the file's own cell that lands
 * on the x, y, z the book writes (its lowest corner if left out), so parts that share a frame go in with the same numbers.
 *
 * <p>build_model's {@code prefabs} drops them into a model, turned and repainted, and the book changes the result with
 * from_draft like any draft. Which there are comes with a kind's design_guide, not with every question.
 */
final class Designs {
    private static final Logger LOG = LoggerFactory.getLogger("create_galore_bridge");
    private static final String FOLDER = "book_designs";

    /** Entries in one build_model call. */
    static final int MAX_PREFABS = 24;

    /** What running machinery leaves in a block's saved data; a printed block starts without it. */
    private static final Set<String> RUNNING = Set.of("Speed", "GeneratedSpeed", "Angle", "TargetAngle", "RotationSpeed", "LastGenerated",
            "DisassemblySlowdown", "Running", "ChangeTimer", "LastKnownPosition", "LinkedGauges", "ReceivedChanged", "Receive", "Transmit",
            "HasAttachedComputer", "IsPowered", "SignalStrength", "Oversaturated", "Signal", "ExtraCogwheel", "SwivelCog", "IsPrimary",
            "SuperHeated", "EatingCake", "BurnTime", "InUse", "CookTime", "CookTimeTotal", "RecipesUsed", "NeedsSpeedUpdate", "Network");

    private Designs() {
    }

    /** A design or part on file. */
    record Entry(String id, String kind, boolean part, JsonObject info) {
        String text(String key) {
            return GuideText.string(info, key).strip();
        }

        List<String> lines(String key) {
            List<String> out = new ArrayList<>();
            if (info.has(key) && info.get(key).isJsonArray())
                for (JsonElement e : info.getAsJsonArray(key)) if (e.isJsonPrimitive()) out.add(e.getAsString());
            return out;
        }

        boolean flag(String key) {
            return info.has(key) && info.get(key).isJsonPrimitive() && info.get(key).getAsBoolean();
        }
    }

    /**
     * A prefab put in place: its cells in the model's frame, the settings its blocks carry ({@link Wiring} entries, with speed
     * controllers apart), its Super Glue boxes (inclusive cells), its labels, and which of its cells matter in this model.
     */
    record Placed(Entry entry, Map<BlockPos, BlockState> cells, List<JsonObject> wiring,
                  Map<BlockPos, Float> speeds, List<int[]> glue, JsonArray labels, String where) {
    }

    // ---------- what is on file ----------

    private static ResourceManager files;
    private static Map<String, Entry> entries = Map.of();

    /** Every design and part by id ({@code airship/zeppelin}, {@code airship/parts/helm}), read again after a data reload. */
    static synchronized Map<String, Entry> all() {
        var server = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
        if (server == null) return entries;
        ResourceManager now = server.getResourceManager();
        if (now == files) return entries;
        Map<String, Entry> read = new TreeMap<>();
        for (Map.Entry<ResourceLocation, Resource> e : now.listResources(FOLDER, p -> p.getPath().endsWith(".json")).entrySet()) {
            String path = e.getKey().getPath();
            String id = path.substring(FOLDER.length() + 1, path.length() - ".json".length());
            int slash = id.indexOf('/');
            if (slash < 0) continue;
            try (InputStreamReader in = new InputStreamReader(e.getValue().open(), StandardCharsets.UTF_8)) {
                read.put(id, new Entry(id, id.substring(0, slash), id.startsWith("parts/", slash + 1),
                        JsonParser.parseReader(in).getAsJsonObject()));
            } catch (IOException | RuntimeException x) {
                LOG.warn("Couldn't read the book design {}", e.getKey(), x);
            }
        }
        files = now;
        entries = read;
        return read;
    }

    /** The entry a name means: its id, or the end of just one ({@code zeppelin}, {@code airship/helm}); null if none or several. */
    static Entry find(String name) {
        String n = plain(name.strip().toLowerCase(Locale.ROOT));
        List<Entry> hits = new ArrayList<>();
        for (Entry e : all().values()) {
            String id = plain(e.id());
            if (id.equals(n)) return e;
            if (("/" + id).endsWith("/" + n) || id.replace("/parts/", "/").equals(n)) hits.add(e);
        }
        return hits.size() == 1 ? hits.get(0) : null;
    }

    /** A name as compared: rally car, rally_car and rally-car are the same. */
    private static String plain(String name) {
        return name.replace(' ', '-').replace('_', '-');
    }

    /** What the book reads in design_guide about a kind's designs and parts; empty when it has none. */
    static String list(String kind) {
        StringBuilder designs = new StringBuilder(), parts = new StringBuilder();
        List<Entry> mine = new ArrayList<>();
        for (Entry e : all().values()) if (e.kind().equals(kind) && (!e.info().has("default") || e.flag("default"))) mine.add(e);
        // Paint that every part takes the same way is said once.
        List<String> partPaints = mine.stream().filter(Entry::part).map(Designs::paints).filter(t -> !t.isEmpty()).toList();
        boolean samePaint = partPaints.size() > 1 && partPaints.stream().distinct().count() == 1;
        for (Entry e : mine) {
            StringBuilder s = e.part() ? parts : designs;
            s.append("\n- ").append(e.id()).append(": ").append(e.text("about"));
            if (!e.text("size").isEmpty()) s.append(" ").append(e.text("size")).append(".");
            if (!e.part()) {
                List<String> facts = e.lines("facts");
                if (!facts.isEmpty()) s.append(" ").append(String.join(", ", facts)).append(".");
            }
            if (!e.text("joins").isEmpty()) s.append(" Joins: ").append(e.text("joins"));
            origin(e).ifPresent(o -> s.append(" Its x, y, z is its own cell ").append(o[0]).append(",").append(o[1]).append(",").append(o[2]).append("."));
            String paint = paints(e);
            if (!paint.isEmpty() && !(samePaint && e.part())) s.append(" ").append(paint);
        }
        if (samePaint) parts.append("\nPaint, the same for every part: ").append(partPaints.get(0).substring("Paint: ".length()));
        if (designs.isEmpty() && parts.isEmpty()) return "";
        String out = "Finished designs and parts for build_model's prefabs. They were printed, assembled and tried on a test server.";
        if (!designs.isEmpty()) out += " Start from one when the player asks for this kind of build or for ideas, pick what fits their "
                + "words, paint it their way and make it theirs with from_draft; never swap a build of theirs for one.\nDesigns:" + designs;
        if (!parts.isEmpty()) out += "\nParts, for a design of your own or for the player's build:" + parts;
        return out;
    }

    /** The colour groups and versions an entry can be painted in. */
    private static String paints(Entry e) {
        List<String> out = new ArrayList<>();
        if (!e.text("paint").isEmpty()) return "Paint: " + e.text("paint");
        if (e.info().has("versions") && e.info().get("versions").isJsonObject())
            if (!e.info().getAsJsonObject("versions").isEmpty()) out.add("versions " + String.join(", ", e.info().getAsJsonObject("versions").keySet()));
        if (e.info().has("colors") && e.info().get("colors").isJsonObject()) {
            List<String> groups = new ArrayList<>();
            for (Map.Entry<String, JsonElement> g : e.info().getAsJsonObject("colors").entrySet())
                groups.add(g.getKey() + " (now " + String.join(" ", strings(g.getValue())).replace("minecraft:", "") + ")");
            if (!groups.isEmpty()) out.add((out.isEmpty() ? "" : "or ") + "groups, one dye, wood or block id each: " + String.join(", ", groups));
        }
        return out.isEmpty() ? "" : "Paint: " + String.join("; ", out) + ".";
    }

    private static List<String> strings(JsonElement e) {
        List<String> out = new ArrayList<>();
        if (e.isJsonPrimitive()) out.add(e.getAsString());
        else if (e.isJsonArray()) for (JsonElement x : e.getAsJsonArray()) if (x.isJsonPrimitive()) out.add(x.getAsString());
        return out;
    }

    // ---------- build_model's prefabs ----------

    static JsonObject definition() {
        JsonObject o = new JsonObject();
        o.addProperty("type", "object");
        JsonObject p = new JsonObject();
        p.add("name", WorldTools.prop("string", "Id."));
        p.add("x", WorldTools.prop("integer", "Cell for its lowest corner, or for its own cell the guide names."));
        p.add("y", WorldTools.prop("integer", "See x."));
        p.add("z", WorldTools.prop("integer", "See x."));
        p.add("turn", WorldTools.prop("integer", "0, 90, 180, 270 clockwise."));
        p.add("paint", WorldTools.prop("string", "Empty, a version, or 'main=blue, spruce=cherry', one value each."));
        o.add("properties", p);
        JsonArray req = new JsonArray();
        p.keySet().forEach(req::add);
        o.add("required", req);
        o.addProperty("additionalProperties", false);
        JsonObject a = new JsonObject();
        a.addProperty("type", "array");
        a.addProperty("description", "Finished designs and parts from design_guide, put in before layers and blocks.");
        a.add("items", o);
        return a;
    }

    /** One entry of prefabs, turned, painted and moved to its cell; null with the reason added to {@code problems}. */
    static Placed place(JsonObject o, List<String> problems) {
        String name = GuideText.string(o, "name");
        Entry entry = find(name);
        if (entry == null) {
            problems.add("there is no prefab '" + name + "'" + near(name));
            return null;
        }
        int turn = Math.floorMod(Diagrams.intOr(o, "turn", 0), 360);
        if (turn % 90 != 0) {
            problems.add("prefab " + entry.id() + ": turn must be 0, 90, 180 or 270");
            return null;
        }
        String paint = GuideText.string(o, "paint").strip().toLowerCase(Locale.ROOT), from = entry.id();
        if (entry.info().has("versions") && entry.info().get("versions").isJsonObject()) {
            // "midnight" or "midnight, stripe=red": the version first, then changes to it.
            JsonObject versions = entry.info().getAsJsonObject("versions");
            String version = paint.split("[,;]", 2)[0].strip().replace(' ', '_');
            if (versions.has(version)) {
                String[] rest = paint.split("[,;]", 2);
                paint = versions.get(version).getAsString();
                if (paint.startsWith("@")) {
                    from = entry.id().substring(0, entry.id().lastIndexOf('/') + 1) + paint.substring(1).split("[, ]", 2)[0];
                    paint = paint.contains(",") ? paint.substring(paint.indexOf(',') + 1) : "";
                }
                if (rest.length > 1) paint += "," + rest[1];
            }
        }
        List<Rule> rules = rules(entry, paint, problems);
        if (rules == null) return null;
        CompoundTag file = read(from, problems);
        if (file == null) return null;
        try {
            return place(entry, file, Wiring.at(o), turn / 90, rules, problems);
        } catch (RuntimeException e) {
            LOG.warn("Couldn't place the book design {}", entry.id(), e);
            problems.add("prefab " + entry.id() + " couldn't be read");
            return null;
        }
    }

    private static String near(String name) {
        String n = name.strip().toLowerCase(Locale.ROOT);
        String kind = n.contains("/") ? n.substring(0, n.indexOf('/')) : "";
        List<String> ids = new ArrayList<>();
        for (Entry e : all().values()) if (e.kind().equals(kind) || kind.isEmpty() && e.id().contains(n)) ids.add(e.id());
        return ids.isEmpty() ? " (design_guide lists a kind's)" : " (there are " + String.join(", ", ids) + ")";
    }

    private static CompoundTag read(String id, List<String> problems) {
        ResourceLocation at = ResourceLocation.fromNamespaceAndPath("create_galore_bridge", FOLDER + "/" + id + ".nbt");
        Resource r = files == null ? null : files.getResource(at).orElse(null);
        if (r != null) try (InputStream in = r.open()) {
            return NbtIo.readCompressed(in, NbtAccounter.create(16L << 20));
        } catch (IOException e) {
            LOG.warn("Couldn't read the book design {}", at, e);
        }
        problems.add("the schematic of prefab " + id + " is missing");
        return null;
    }

    private static Placed place(Entry entry, CompoundTag file, BlockPos to, int turns, List<Rule> rules, List<String> problems) {
        ListTag size = file.getList("size", Tag.TAG_INT);
        int w = size.getInt(0), l = size.getInt(2);
        Rotation rotation = Rotation.values()[turns];
        BlockPos corner = to.subtract(origin(entry).map(c -> turned(c[0], c[1], c[2], w, l, turns)).orElse(BlockPos.ZERO));
        ListTag paletteIn = file.getList("palette", Tag.TAG_COMPOUND);
        List<BlockState> palette = new ArrayList<>();
        for (int i = 0; i < paletteIn.size(); i++) {
            CompoundTag s = paletteIn.getCompound(i);
            ResourceLocation id = ResourceLocation.tryParse(s.getString("Name"));
            if (id == null || !BuiltInRegistries.BLOCK.containsKey(id)) {
                problems.add("prefab " + entry.id() + " needs " + s.getString("Name") + ", which this server doesn't have");
                return null;
            }
            palette.add(paint(NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), s), rules).rotate(rotation));
        }
        Map<BlockPos, BlockState> cells = new HashMap<>();
        Map<BlockPos, CompoundTag> saved = new LinkedHashMap<>();
        List<JsonObject> wiring = new ArrayList<>();
        Map<BlockPos, Float> speeds = new LinkedHashMap<>();
        ListTag blocks = file.getList("blocks", Tag.TAG_COMPOUND);
        for (int i = 0; i < blocks.size(); i++) {
            CompoundTag b = blocks.getCompound(i);
            BlockState state = palette.get(b.getInt("state"));
            if (state.isAir()) continue;
            ListTag pos = b.getList("pos", Tag.TAG_INT);
            BlockPos at = turned(pos.getInt(0), pos.getInt(1), pos.getInt(2), w, l, turns).offset(corner);
            cells.put(at, state);
            if (b.contains("nbt", Tag.TAG_COMPOUND)) saved.put(at, b.getCompound("nbt"));
        }
        Set<BlockPos> turning = new HashSet<>();
        cells.forEach((p, s) -> {
            if (id(s).endsWith("propeller_bearing")) s.getOptionalValue(BlockStateProperties.FACING)
                    .ifPresent(f -> turning.addAll(VehicleCheck.propeller(cells, p, f)));
        });
        saved.forEach((p, tag) -> settings(p, cells.get(p), tag, turning.contains(p), rules, rotation, wiring, speeds));
        if (turns != 0) for (JsonObject e : wiring)
            if (e.has("flight")) {
                problems.add("prefab " + entry.id() + " can't be turned: its Flight Control links keep their directions");
                return null;
            }
        List<int[]> glue = new ArrayList<>();
        ListTag entities = file.getList("entities", Tag.TAG_COMPOUND);
        for (int i = 0; i < entities.size(); i++) {
            CompoundTag e = entities.getCompound(i), data = e.getCompound("nbt");
            if (!data.getString("id").equals("create:super_glue")) continue;
            ListTag pos = e.getList("pos", Tag.TAG_DOUBLE), low = data.getList("From", Tag.TAG_DOUBLE), high = data.getList("To", Tag.TAG_DOUBLE);
            int[] c = new int[6];
            for (int a = 0; a < 3; a++) {
                double p = pos.getDouble(a) + low.getDouble(a), q = pos.getDouble(a) + high.getDouble(a);
                c[a] = (int) Math.round(Math.min(p, q));
                c[a + 3] = (int) Math.round(Math.max(p, q)) - 1;
            }
            BlockPos p = turned(c[0], c[1], c[2], w, l, turns).offset(corner), q = turned(c[3], c[4], c[5], w, l, turns).offset(corner);
            glue.add(new int[] {Math.min(p.getX(), q.getX()), Math.min(p.getY(), q.getY()), Math.min(p.getZ(), q.getZ()),
                    Math.max(p.getX(), q.getX()), Math.max(p.getY(), q.getY()), Math.max(p.getZ(), q.getZ())});
        }
        JsonArray labels = new JsonArray();
        if (entry.info().has("labels") && entry.info().get("labels").isJsonArray())
            for (JsonElement e : entry.info().getAsJsonArray("labels")) {
                JsonObject t = e.getAsJsonObject().deepCopy();
                BlockPos at = turned(Diagrams.intOr(t, "x", 0), Diagrams.intOr(t, "y", 0), Diagrams.intOr(t, "z", 0), w, l, turns).offset(corner);
                t.addProperty("x", at.getX());
                t.addProperty("y", at.getY());
                t.addProperty("z", at.getZ());
                labels.add(t);
            }
        StringBuilder worn = new StringBuilder();
        for (Rule r : rules) if (r.wears()) {
            if (r.seen()[0] == 0 && !entry.part()) {
                problems.add("prefab " + entry.id() + ": nothing " + r.from() + " in it can become " + r.to() + ", since sails, engines and "
                        + "cloth only take a dye. " + paints(entry));
                return null;
            }
            if (r.seen()[1] > 0) worn.append(" ").append(r.seen()[0] > 0 ? path(r.to()) + " went on its plain " + r.from() + " blocks and skins; "
                    : "Nothing in it wears " + path(r.to()) + ": ").append("its sails, engines and cloth take a dye and stay ").append(r.from()).append(".");
        }
        return new Placed(entry, cells, wiring, speeds, glue, labels, where(entry, corner, w, l, turns) + worn);
    }

    private static java.util.Optional<int[]> origin(Entry entry) {
        if (!entry.info().has("origin") || !entry.info().get("origin").isJsonArray()) return java.util.Optional.empty();
        JsonArray a = entry.info().getAsJsonArray("origin");
        return java.util.Optional.of(new int[] {a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt()});
    }

    /** A cell of a w x l footprint after quarter turns clockwise (seen from above), still from 0. */
    private static BlockPos turned(int x, int y, int z, int w, int l, int turns) {
        return switch (turns) {
            case 1 -> new BlockPos(l - 1 - z, y, x);
            case 2 -> new BlockPos(w - 1 - x, y, l - 1 - z);
            case 3 -> new BlockPos(z, y, w - 1 - x);
            default -> new BlockPos(x, y, z);
        };
    }

    /** A block's saved data as the model carries it: a speed, a link's frequency, a skin (turning: in a propeller head), or the data itself. */
    private static void settings(BlockPos at, BlockState state, CompoundTag data, boolean turning, List<Rule> rules, Rotation rotation,
                                 List<JsonObject> wiring, Map<BlockPos, Float> speeds) {
        String block = id(state);
        CompoundTag tag = data.copy();
        RUNNING.forEach(tag::remove);
        if (block.equals("create:rotation_speed_controller")) {
            speeds.put(at, (float) dev.creategalore.bridge.SpeedControllerSchematics.turned(tag.contains("ScrollValue") ? tag.getInt("ScrollValue") : 16,
                    state, rotation::rotate));
            return;
        }
        if (block.equals("create:redstone_link")) {
            String first = tag.getCompound("FrequencyFirst").getString("id"), last = tag.getCompound("FrequencyLast").getString("id");
            if (!first.isEmpty() && !last.isEmpty()) wiring.add(Wiring.link(at, first, last));
            return;
        }
        if (block.equals("offroad:wheel_mount")) {
            String tire = tag.getCompound("CurrentStack").getString("id");
            wiring.add(Wiring.mount(at, tag.getInt("ScrollValue"), tire.isEmpty() ? Wiring.TIRE : tire));
            return;
        }
        if (block.startsWith("create_flight_control:")) {
            wiring.add(Wiring.flight(at, state, tag));
            return;
        }
        BlockState worn = block.contains("copycat") && dev.creategalore.bridge.CopycatSkins.only(tag) ? dev.creategalore.bridge.CopycatSkins.skin(tag) : null;
        if (worn != null) {
            BlockState skin = paint(worn, rules);
            wiring.add(Wiring.skin(at, (turning ? noSail(skin) : skin).rotate(rotation)));
            return;
        }
        if (tag.contains("Material", Tag.TAG_COMPOUND)) {
            BlockState skin = paint(NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), tag.getCompound("Material")), rules).rotate(rotation);
            if (block.contains("copycat")) {
                if (!skin.isAir()) wiring.add(Wiring.skin(at, skin));
                return;
            }
            if (!skin.isAir()) tag.put("Material", NbtUtils.writeBlockState(skin));
        }
        // Empty lists and slots say nothing.
        for (String key : List.copyOf(tag.getAllKeys())) {
            Tag t = tag.get(key);
            if (t instanceof ListTag list && list.isEmpty() || t instanceof CompoundTag c && c.isEmpty()
                    || key.equals("Inventory") && t instanceof CompoundTag slots && slots.size() == 1 && slots.contains("index")) tag.remove(key);
        }
        JsonObject kept = Wiring.data(at, tag);
        if (kept != null) wiring.add(kept);
    }

    /**
     * What the book is told about the prefabs in a model. {@code told} holds what this answer has already heard: a design the
     * guide described, or an earlier version named, comes back as its name and its cells, so the check isn't buried.
     */
    static String tell(List<Placed> placed, Set<String> told) {
        List<String> out = new ArrayList<>();
        for (Placed p : placed) {
            Entry e = p.entry();
            StringBuilder s = new StringBuilder("Prefab ").append(e.id());
            if (told.add("prefab " + e.id())) {
                boolean listed = told.contains(e.kind() + " designs");
                s.append(" (").append(e.text("title")).append(")");
                List<String> facts = e.lines("facts"), use = e.lines("use");
                if (!listed) s.append(": ").append(e.text("about"));
                else s.append(".");
                if (!facts.isEmpty()) s.append(" Measured in game as it comes: ").append(String.join(", ", facts)).append(".");
                if (!e.text("tested").isEmpty()) s.append(" Tested: ").append(e.text("tested")).append(".");
                if (!listed && !e.text("joins").isEmpty()) s.append(" Joins: ").append(e.text("joins"));
                s.append(p.where());
                if (!use.isEmpty()) s.append(" Tell the player: ").append(String.join(" ", use));
                String paint = listed ? "" : paints(e);
                if (!paint.isEmpty() && told.add(e.kind() + " " + paint)) s.append(" ").append(paint);
            } else s.append(p.where().isEmpty() ? " again." : ":" + p.where());
            out.add(s.toString());
        }
        return String.join("\n", out);
    }

    /** The cells of a placed prefab the book works with: its controls and joints, and the floor left free. */
    private static String where(Entry e, BlockPos corner, int w, int l, int turns) {
        StringBuilder s = new StringBuilder();
        if (e.info().has("cells") && e.info().get("cells").isJsonObject()) {
            List<String> at = new ArrayList<>();
            for (Map.Entry<String, JsonElement> c : e.info().getAsJsonObject("cells").entrySet()) {
                String[] xyz = c.getValue().getAsString().strip().split("[ ,]+");
                BlockPos p = turned(Integer.parseInt(xyz[0]), Integer.parseInt(xyz[1]), Integer.parseInt(xyz[2]), w, l, turns).offset(corner);
                at.add(c.getKey() + " " + p.getX() + "," + p.getY() + "," + p.getZ());
            }
            s.append(" In this model: ").append(String.join("; ", at)).append(".");
        }
        if (e.info().has("free") && e.info().get("free").isJsonArray()) {
            List<String> at = new ArrayList<>();
            for (JsonElement f : e.info().getAsJsonArray("free")) {
                JsonArray b = f.getAsJsonArray();
                BlockPos p = turned(b.get(0).getAsInt(), b.get(1).getAsInt(), b.get(2).getAsInt(), w, l, turns).offset(corner),
                        q = turned(b.get(3).getAsInt(), b.get(4).getAsInt(), b.get(5).getAsInt(), w, l, turns).offset(corner);
                at.add(span("x", p.getX(), q.getX()) + " " + span("y", p.getY(), q.getY()) + " " + span("z", p.getZ(), q.getZ()));
            }
            s.append(" Free floor to furnish (keep a way through): ").append(String.join("; ", at)).append(".");
        }
        return s.toString();
    }

    /** A block one prefab put in another's place, or in that of the build it went into. */
    record Covered(String by, String of, BlockPos at, Block was) {
    }

    /** What parts took from each other and still lack in the finished model ({@code shift} is how far it moved), or null. */
    static String covered(List<Covered> all, Map<BlockPos, BlockState> cells, BlockPos shift) {
        Map<String, Map<Block, List<BlockPos>>> lost = new LinkedHashMap<>();
        for (Covered c : all) {
            BlockPos at = c.at().offset(shift);
            BlockState now = cells.get(at);
            if (now != null && now.is(c.was())) continue;
            lost.computeIfAbsent(c.by() + " replaced blocks of " + c.of(), k -> new LinkedHashMap<>())
                    .computeIfAbsent(c.was(), k -> new ArrayList<>()).add(at);
        }
        if (lost.isEmpty()) return null;
        List<String> out = new ArrayList<>();
        for (Map.Entry<String, Map<Block, List<BlockPos>>> e : lost.entrySet()) {
            List<String> kinds = new ArrayList<>();
            // The rare blocks first: a door matters more than forty planks.
            List<Map.Entry<Block, List<BlockPos>>> by = new ArrayList<>(e.getValue().entrySet());
            by.sort(Comparator.comparingInt(k -> k.getValue().size()));
            for (Map.Entry<Block, List<BlockPos>> k : by) {
                BlockPos at = k.getValue().get(0);
                int n = k.getValue().size();
                if (kinds.size() < 6) kinds.add(BuiltInRegistries.BLOCK.getKey(k.getKey()).getPath() + (n > 1 ? " x" + n + " from " : " ")
                        + at.getX() + "," + at.getY() + "," + at.getZ());
            }
            out.add(e.getKey() + " (" + String.join("; ", kinds) + (by.size() > 6 ? "; and " + (by.size() - 6) + " kinds more" : "") + ")");
        }
        return "Note: " + String.join(". ", out) + ". Later prefabs go over earlier ones; where that wasn't meant, move the part or put "
                + "the block back with blocks.";
    }

    private static String span(String axis, int a, int b) {
        return axis + (a == b ? "" + a : Math.min(a, b) + "-" + Math.max(a, b));
    }

    // ---------- paint ----------

    /**
     * One recolouring: a dye, a wood or a block, and what it becomes. A dye that becomes a block (red to spruce planks) goes on
     * the plain blocks and copycat skins of that dye, while sails, engines and cloth keep it; {@code seen} counts both.
     */
    private record Rule(String from, String to, int[] seen) {
        Rule(String from, String to) {
            this(from, to, new int[2]);
        }

        boolean wears() {
            return to.contains(":") && Airships.COLOURS.contains(from);
        }
    }

    /** What a colour is on when it is only a surface, by the end of the block's name. */
    private static final List<String> SURFACES = List.of("_concrete", "_terracotta", "_wool", "_concrete_powder", "_glazed_terracotta");

    /** The recolourings a paint line asks for; null (with the reason) when it names something that isn't one. */
    private static List<Rule> rules(Entry entry, String paint, List<String> problems) {
        List<Rule> out = new ArrayList<>();
        JsonObject colors = entry.info().has("colors") && entry.info().get("colors").isJsonObject() ? entry.info().getAsJsonObject("colors") : new JsonObject();
        for (String part : paint.split("[,;]")) {
            String p = part.strip();
            if (p.isEmpty()) continue;
            int eq = p.indexOf('=');
            if (eq < 0) eq = p.indexOf('>');
            if (eq < 0) {
                problems.add("prefab " + entry.id() + " has no version '" + p + "'; paint is a version or pairs such as main=blue. " + paints(entry));
                return null;
            }
            String group = p.substring(0, eq).strip().replace(' ', '_'), from = colors.has(group) ? group : word(group), to = word(p.substring(eq + 1));
            if (!known(to)) {
                problems.add("prefab " + entry.id() + ": " + group + " takes one value, a dye, a wood or a block id, and '"
                        + p.substring(eq + 1).strip() + "' isn't one");
                return null;
            }
            // One paint line does for all parts of a craft: a group this one doesn't have is passed over.
            if (!known(from) && !colors.has(from) && groups(entry.kind()).contains(from)) continue;
            if (!colors.has(from)) {
                // Block for block when both are full, or neither is (a flower for a flower).
                Rule rule = !known(from) ? null : from.contains(":") && to.contains(":") && full(from) == full(to) ? new Rule(from, to) : rule(from, to);
                if (rule == null) {
                    problems.add("prefab " + entry.id() + (known(from) ? ": " + from + " can't become " + to + " (a dye becomes a dye or a full block, a "
                            + "wood a wood, a full block a full block)" : " has no '" + from + "' to paint") + ". " + paints(entry));
                    return null;
                }
                set(out, rule);
                continue;
            }
            // A group: what can take the colour asked for does, the rest of it stays as it is.
            boolean any = false;
            for (String one : strings(colors.get(from))) {
                Rule rule = rule(word(one), to);
                String shape = shape(word(one));
                if (rule == null && shape != null && to.contains(":")) {
                    problems.add("prefab " + entry.id() + ": " + from + " has " + word(one) + " in it and " + to + " has no "
                            + shape.substring(1) + "; pick a block that does");
                    return null;
                }
                if (rule != null) set(out, rule);
                any |= rule != null;
            }
            if (!any) {
                problems.add("prefab " + entry.id() + ": nothing in " + from + " can become " + to + ". " + paints(entry));
                return null;
            }
        }
        return out;
    }

    /** Every colour group a kind's designs and parts have. */
    private static Set<String> groups(String kind) {
        Set<String> out = new java.util.TreeSet<>();
        for (Entry e : all().values()) if (e.kind().equals(kind) && e.info().has("colors") && e.info().get("colors").isJsonObject())
            out.addAll(e.info().getAsJsonObject("colors").keySet());
        return out;
    }

    /** Adds a recolouring; a later one of the same thing takes its place. */
    private static void set(List<Rule> rules, Rule rule) {
        rules.removeIf(r -> r.from().equals(rule.from()));
        rules.add(rule);
    }

    /**
     * How {@code from} becomes {@code to}, or null if it can't: a dye or wood changes that word in every block's name; a dye
     * asked to become a block or a wood does so on plain blocks and skins; a full
     * block (or a copycat's skin) becomes the full block asked for; a shaped one (a door, a sail, a bed) becomes the same thing
     * in the asked dye or wood.
     */
    private static Rule rule(String from, String to) {
        String toDye = Airships.COLOURS.contains(to) ? to : to.contains(":") ? dyeOf(path(to)) : null;
        String toWood = Airships.WOODS.contains(to) ? to : to.contains(":") ? woodOf(path(to)) : null;
        if (Airships.COLOURS.contains(from)) {
            if (toDye != null) return new Rule(from, toDye);
            String block = to.contains(":") ? to : "minecraft:" + to + "_planks";
            return known(block) && full(block) ? new Rule(from, block) : null;
        }
        if (Airships.WOODS.contains(from)) return toWood == null ? null : new Rule(from, toWood);
        if (!from.contains(":") || !known(from)) return null;
        if (to.contains(":") && full(from)) return full(to) ? new Rule(from, to) : null;
        if (to.contains(":") && shape(from) != null) {
            String shaped = shaped(to, shape(from));
            return shaped == null ? null : new Rule(from, shaped);
        }
        String dye = dyeOf(path(from)), wood = woodOf(path(from));
        // A full block with no colour of its own (clay) takes a dye as that colour of concrete, glass as stained glass.
        if (dye == null && wood == null && toDye != null && full(from))
            return new Rule(from, "minecraft:" + toDye + (path(from).equals("glass") ? "_stained_glass" : "_concrete"));
        String id = dye != null && toDye != null ? swapped(from, dye, toDye) : wood != null && toWood != null ? swapped(from, wood, toWood) : null;
        return id == null ? null : new Rule(from, id);
    }

    /** The shape a block's name ends in when its full block has the same one (mangrove_stairs: _stairs), or null. */
    private static String shape(String id) {
        for (String s : List.of("_stairs", "_slab", "_wall")) if (id.endsWith(s)) return s;
        return null;
    }

    /** A full block's stairs, slab or wall (oak_planks: oak_stairs, bricks: brick_stairs, quartz_block: quartz_stairs), or null. */
    private static String shaped(String full, String shape) {
        for (String end : List.of("", "_planks", "_block", "s")) {
            if (!full.endsWith(end)) continue;
            ResourceLocation rl = ResourceLocation.tryParse(full.substring(0, full.length() - end.length()) + shape);
            if (rl != null && BuiltInRegistries.BLOCK.containsKey(rl)) return rl.toString();
        }
        return null;
    }

    private static String path(String id) {
        return id.substring(id.indexOf(':') + 1);
    }

    private static boolean full(String id) {
        return BuiltInRegistries.BLOCK.get(ResourceLocation.parse(id)).defaultBlockState()
                .isCollisionShapeFullBlock(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
    }

    private static boolean known(String s) {
        if (Airships.COLOURS.contains(s) || Airships.WOODS.contains(s)) return true;
        ResourceLocation rl = s.contains(":") ? ResourceLocation.tryParse(s) : null;
        return rl != null && BuiltInRegistries.BLOCK.containsKey(rl);
    }

    /** A dye, wood, group or block id as written: blocks without a namespace are minecraft's. */
    private static String word(String s) {
        String w = s.strip().replace(' ', '_').replace("grey", "gray");
        if (w.contains(":") || Airships.COLOURS.contains(w) || Airships.WOODS.contains(w)) return w;
        ResourceLocation rl = ResourceLocation.tryParse("minecraft:" + w);
        if (rl == null || BuiltInRegistries.BLOCK.containsKey(rl)) return rl == null ? w : rl.toString();
        // A machine named without its mod: red_portable_engine.
        List<ResourceLocation> named = BuiltInRegistries.BLOCK.keySet().stream().filter(k -> k.getPath().equals(w)).toList();
        return named.size() == 1 ? named.get(0).toString() : w;
    }

    /** The dye in a block's name (light_blue_wool: light_blue), or null. */
    private static String dyeOf(String path) {
        return wordOf(path, Airships.COLOURS);
    }

    /** The wood in a block's name (stripped_dark_oak_log: dark_oak), or null. */
    private static String woodOf(String path) {
        return wordOf(path, Airships.WOODS);
    }

    private static String wordOf(String path, List<String> words) {
        String p = "_" + path + "_";
        return words.stream().filter(w -> p.contains("_" + w + "_")).max(Comparator.comparingInt(String::length)).orElse(null);
    }

    private static String swapped(String id, String from, String to) {
        int colon = id.indexOf(':');
        String space = id.substring(0, colon + 1), path = id.substring(colon + 1);
        String p = ("_" + path + "_").replaceFirst("_" + from + "_", "_" + to + "_");
        p = p.substring(1, p.length() - 1);
        List<String> tries = new ArrayList<>(List.of(p));
        // Nether wood has stems and hyphae, bamboo has blocks.
        String log = p.endsWith("_log") ? p.substring(0, p.length() - 4) : p.endsWith("_wood") ? p.substring(0, p.length() - 5)
                : p.endsWith("_stem") ? p.substring(0, p.length() - 5) : null;
        if (log != null) for (String end : List.of("_log", "_stem", "_block")) tries.add(log + end);
        for (String t : tries) {
            ResourceLocation rl = ResourceLocation.tryParse(space + t);
            if (rl != null && BuiltInRegistries.BLOCK.containsKey(rl)) return space + t;
        }
        return null;
    }

    private static String id(BlockState state) {
        return BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
    }

    /**
     * What a copycat in a propeller head wears instead of wool: a copycat counts as the block it wears, so a wool nose cap is
     * one sail more than the engines were built to turn, and the whole line stalls (seen in flight).
     */
    static BlockState noSail(BlockState skin) {
        if (!skin.is(DesignBriefs.WINDMILL_SAILS)) return skin;
        String dye = dyeOf(path(id(skin)));
        return as(skin, "minecraft:" + (dye == null ? "white" : dye) + "_concrete");
    }

    /** The block in its new colours, keeping its shape and facing; a block with no such colour stays as it is. */
    private static BlockState paint(BlockState state, List<Rule> rules) {
        if (rules.isEmpty() || state.isAir()) return state;
        String id = id(state), path = id.substring(id.indexOf(':') + 1);
        for (Rule r : rules) if (r.from().equals(id)) return as(state, r.to());
        String dye = dyeOf(path), wood = woodOf(path), now = id;
        for (Rule r : rules) if (r.wears() && r.from().equals(dye)) {
            boolean plain = id.startsWith("minecraft:") && SURFACES.stream().anyMatch(e -> path.equals(dye + e));
            r.seen()[plain ? 0 : 1]++;
            return plain ? as(state, r.to()) : state;
        }
        // Every pair works on the block as it was, so red=white and white=red swap the two.
        for (Rule r : rules) if (r.from().equals(dye)) {
            String t = swapped(now, dye, r.to());
            if (t != null) now = t;
            break;
        }
        for (Rule r : rules) if (r.from().equals(wood)) {
            String t = swapped(now, wood, r.to());
            if (t != null) now = t;
            break;
        }
        return now.equals(id) ? state : as(state, now);
    }

    private static BlockState as(BlockState state, String id) {
        Block block = BuiltInRegistries.BLOCK.get(ResourceLocation.parse(id));
        return block.withPropertiesOf(state);
    }
}
