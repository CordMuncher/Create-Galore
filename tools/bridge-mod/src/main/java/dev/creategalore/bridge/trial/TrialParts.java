package dev.creategalore.bridge.trial;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluid;

/**
 * What a build still needs from the player's hands once it stands there: the parts some of its blocks take, and every item
 * the Book's own words about it tell the player to add.
 */
final class TrialParts {
    /** Blocks that do nothing until the player puts something in them, or works them with a tool. */
    private static final Map<String, List<String>> TAKES = Map.of(
            "create_submarine:electrolyzer", List.of("create:shaft"),
            "minecraft:iron_trapdoor", List.of("minecraft:lever"),
            "minecraft:iron_door", List.of("minecraft:lever"),
            "create_flight_control:smart_vector_thruster", List.of("create_flight_control:smart_vector_thruster_nozzle",
                    "create_flight_control:flight_control_tool_gun"),
            "create_flight_control:flight_control_computer", List.of("create_flight_control:flight_control_tool_gun"));
    /** Longest item name looked for, in words. */
    private static final int WORDS = 6;
    private static final Pattern ID = Pattern.compile("\\{([a-z0-9_.-]+:[a-z0-9_./-]+)\\}");
    private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{N}][\\p{L}\\p{N}'&-]*");
    /** What tells the player to add something, and what says "one more" rather than "the one that is there". */
    private static final Pattern ADDS = Pattern.compile("(?i)\\b(put|puts|place|insert|slot|install|add|attach|fit|load|fill|pour|drop|feed|give|hang|"
            + "stick|equip|wear|bring|take|need|needs|with an?|goes in|goes on|go in|go on|takes)\\b");
    private static final Set<String> ONE_MORE = Set.of("a", "an", "some", "any", "one", "two", "three", "four", "five", "six", "eight", "another", "more",
            "of", "spare");
    private static Map<String, List<Item>> names;

    private TrialParts() {
    }

    /** What the blocks take. */
    static Set<String> taken(Collection<String> blocks) {
        Set<String> out = new LinkedHashSet<>();
        for (String id : blocks) out.addAll(TAKES.getOrDefault(id, List.of()));
        return out;
    }

    /**
     * The items these words name, those the player is told to add first. A block the build has already counts only where the
     * words ask for one more of it ("put a Shaft in the Electrolyzer's slot" means the Shaft).
     */
    static List<Item> named(String words, Set<String> blocks) {
        // Ids in braces are drawn as the item with its name.
        Map<String, Item> exact = new HashMap<>();
        String text = ID.matcher(words).replaceAll(m -> {
            Item item = BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(m.group(1))).orElse(Items.AIR);
            if (item == Items.AIR) return " ";
            String name = item.getDescription().getString();
            exact.put(name, item);
            return Matcher.quoteReplacement(name);
        }).replace("*", "").replace("`", "");
        Set<Item> first = new LinkedHashSet<>(), rest = new LinkedHashSet<>();
        for (String line : text.split("\\n|(?<=[.!?:;])\\s")) {
            List<int[]> spans = new ArrayList<>();
            Matcher m = WORD.matcher(line);
            while (m.find()) spans.add(new int[] {m.start(), m.end()});
            boolean adds = ADDS.matcher(line).find();
            for (int i = 0; i < spans.size(); i++) {
                String before = i == 0 ? "" : line.substring(spans.get(i - 1)[0], spans.get(i - 1)[1]).toLowerCase(Locale.ROOT);
                boolean asked = adds && (ONE_MORE.contains(before) || !before.isEmpty() && before.chars().allMatch(Character::isDigit));
                for (int n = Math.min(WORDS, spans.size() - i); n > 0; n--) {
                    String name = line.substring(spans.get(i)[0], spans.get(i + n - 1)[1]);
                    Item item = item(name, exact, blocks, asked);
                    if (item == null && adds && n == 1) item = bucket(name);
                    if (item == null) continue;
                    // "Any furnace fuel" asks for no Furnace.
                    if (i + n < spans.size() && line.startsWith("fuel", spans.get(i + n)[0])) break;
                    if (asked) first.add(item);
                    else if (!(item instanceof BlockItem b) || !blocks.contains(BuiltInRegistries.BLOCK.getKey(b.getBlock()).toString())) rest.add(item);
                    i += n - 1;
                    break;
                }
            }
        }
        first.addAll(rest);
        return new ArrayList<>(first);
    }

    /** The item of this name, as the Book writes names; in small letters only where {@code anyCase}. */
    private static Item item(String name, Map<String, Item> exact, Set<String> blocks, boolean anyCase) {
        for (String n : new String[] {name, name.endsWith("s") ? name.substring(0, name.length() - 1) : "", name.endsWith("es") ? name.substring(0, name.length() - 2) : ""}) {
            if (n.length() < 3) continue;
            if (exact.containsKey(n)) return exact.get(n);
            List<Item> found = names().getOrDefault(n.toLowerCase(Locale.ROOT), List.of()).stream()
                    .filter(i -> anyCase || i.getDescription().getString().equals(n)).toList();
            Item best = null;
            int rank = 9;
            for (Item i : found) {
                ResourceLocation id = BuiltInRegistries.ITEM.getKey(i);
                int r = blocks.contains(id.toString()) ? 0 : id.getNamespace().equals("minecraft") ? 1 : id.getNamespace().equals("create") ? 2 : 3;
                if (r < rank) {
                    rank = r;
                    best = i;
                }
            }
            if (best != null) return best;
        }
        return null;
    }

    /** The bucket of a liquid of this name ("fill both tanks with lava"). */
    private static Item bucket(String name) {
        for (Fluid fluid : BuiltInRegistries.FLUID) {
            if (!fluid.isSource(fluid.defaultFluidState()) || fluid.getBucket() == Items.AIR) continue;
            if (fluid.getFluidType().getDescription().getString().equalsIgnoreCase(name)) return fluid.getBucket();
        }
        return null;
    }

    private static Map<String, List<Item>> names() {
        if (names != null) return names;
        Map<String, List<Item>> out = new HashMap<>();
        for (Item item : BuiltInRegistries.ITEM) {
            if (item == Items.AIR || TrialBuild.LEFT_OUT.contains(BuiltInRegistries.ITEM.getKey(item).getNamespace())) continue;
            out.computeIfAbsent(item.getDescription().getString().toLowerCase(Locale.ROOT), k -> new ArrayList<>()).add(item);
        }
        return names = out;
    }
}
