package dev.creategalore.bridge.guideai;

import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

/**
 * What the vehicles the server lays out share: the woods and dyes a player can ask for, and the finished layout. Airships
 * themselves are finished designs now ({@link Designs}), with a balloon made to measure for any other gondola
 * ({@link Envelopes}).
 */
final class Airships {
    static final List<String> WOODS = List.of("oak", "spruce", "birch", "jungle", "acacia", "dark_oak", "mangrove", "cherry",
            "bamboo", "crimson", "warped");
    static final List<String> COLOURS = List.of("white", "light_gray", "gray", "black", "brown", "red", "orange", "yellow", "lime",
            "green", "cyan", "light_blue", "blue", "purple", "magenta", "pink");
    /** The trim colour each envelope colour gets for its fins, the stripe along its top and its propeller blades. */
    static final Map<String, String> TRIM = Map.ofEntries(Map.entry("white", "red"), Map.entry("light_gray", "gray"),
            Map.entry("gray", "black"), Map.entry("black", "red"), Map.entry("brown", "orange"), Map.entry("red", "white"),
            Map.entry("orange", "brown"), Map.entry("yellow", "orange"), Map.entry("lime", "green"), Map.entry("green", "lime"),
            Map.entry("cyan", "blue"), Map.entry("light_blue", "blue"), Map.entry("blue", "white"), Map.entry("purple", "magenta"),
            Map.entry("magenta", "purple"), Map.entry("pink", "magenta"));

    private Airships() {
    }

    /**
     * A vehicle the server laid out: its cells, size, speed controller settings, what it says about it, and how it is wired
     * up ({@link Wiring} entries the schematic carries, so the Schematicannon prints it set). {@code glue} holds its Super Glue
     * boxes ({@link GlueBoxes}); a craft without any gets them made for it.
     */
    record Layout(Map<BlockPos, BlockState> cells, int sx, int sy, int sz, Map<BlockPos, Float> speeds, String summary,
                  com.google.gson.JsonArray wiring, List<int[]> glue) {
        Layout(Map<BlockPos, BlockState> cells, int sx, int sy, int sz, Map<BlockPos, Float> speeds, String summary,
               com.google.gson.JsonArray wiring) {
            this(cells, sx, sy, sz, speeds, summary, wiring, List.of());
        }

        Layout(Map<BlockPos, BlockState> cells, int sx, int sy, int sz, Map<BlockPos, Float> speeds, String summary) {
            this(cells, sx, sy, sz, speeds, summary, new com.google.gson.JsonArray());
        }
    }
}
