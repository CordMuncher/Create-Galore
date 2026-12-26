package dev.creategalore.bridge.guideai;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * The Super Glue a craft's schematic carries, so a printed craft assembles whole. A box is six cells' coordinates
 * {@code [x1, y1, z1, x2, y2, z2]}, both corners inside it. What turns on a bearing is a piece of its own: a box that
 * held blocks of two pieces would lock the bearing, so no box here ever does.
 */
final class GlueBoxes {
    /** Create finds a glue box by where its bottom centre stands, up to about 18 blocks away. */
    private static final int MAX_SIDE = 16;
    private static final Comparator<BlockPos> ORDER = Comparator.<BlockPos>comparingInt(BlockPos::getY).thenComparingInt(BlockPos::getZ)
            .thenComparingInt(BlockPos::getX);

    private GlueBoxes() {
    }

    /** Whether the model is a craft a player assembles (it holds a Physics Assembler). */
    static boolean assembled(Map<BlockPos, BlockState> cells) {
        return cells.values().stream().anyMatch(GlueBoxes::assembler);
    }

    private static boolean assembler(BlockState s) {
        return id(s).equals("simulated:physics_assembler");
    }

    private static String id(BlockState s) {
        return BuiltInRegistries.BLOCK.getKey(s.getBlock()).toString();
    }

    private static boolean solid(BlockState s) {
        return s != null && !s.isAir() && !(s.getBlock() instanceof LiquidBlock);
    }

    /** The cell in front of a bearing, which starts the piece it turns; null for any other block. */
    private static BlockPos front(BlockPos p, BlockState s) {
        String id = id(s);
        if (!id.endsWith("_bearing") || !s.hasProperty(BlockStateProperties.FACING)) return null;
        return p.relative(s.getValue(BlockStateProperties.FACING));
    }

    private static boolean sail(BlockState s) {
        String id = id(s);
        return id.contains("sail") || id.contains("copycat_wing");
    }

    /**
     * The boxes for {@code cells}: the {@code given} ones as they are, and new ones for every block of the craft none of
     * them holds. With none given, the whole craft is glued, piece by piece. {@code loose} are the blocks a tested design
     * leaves without glue: they stay so.
     */
    static List<int[]> complete(Map<BlockPos, BlockState> cells, List<int[]> given, Set<BlockPos> loose) {
        List<int[]> boxes = new ArrayList<>(given);
        Map<BlockPos, Integer> piece = pieces(cells, given, new ArrayList<>());
        if (piece.isEmpty()) return boxes;
        List<BlockPos> order = new ArrayList<>(piece.keySet());
        order.sort(ORDER);
        Set<BlockPos> held = new HashSet<>(loose);
        for (BlockPos p : order) for (int[] b : given) if (in(b, p)) held.add(p);
        for (BlockPos p : order) {
            for (int dx = 0; dx <= 1; dx++)
                for (int dy = -1; dy <= 1; dy++)
                    for (int dz = -1; dz <= 1; dz++) {
                        int steps = Math.abs(dx) + Math.abs(dy) + Math.abs(dz);
                        if (steps == 0 || steps > 2 || dx == 0 && (dy < 0 || dy == 0 && dz < 0)) continue;
                        BlockPos q = p.offset(dx, dy, dz);
                        if (!piece.get(p).equals(piece.get(q)) || held.contains(p) && held.contains(q) || together(boxes, p, q)) continue;
                        int[] b = {Math.min(p.getX(), q.getX()), Math.min(p.getY(), q.getY()), Math.min(p.getZ(), q.getZ()),
                                Math.max(p.getX(), q.getX()), Math.max(p.getY(), q.getY()), Math.max(p.getZ(), q.getZ())};
                        // An edge pair with another piece beside the edge can't share a box.
                        if (clean(b, piece.get(p), cells, piece)) boxes.add(grow(b, piece.get(p), cells, piece));
                    }
        }
        return boxes;
    }

    private static boolean together(List<int[]> boxes, BlockPos p, BlockPos q) {
        for (int[] b : boxes) if (in(b, p) && in(b, q)) return true;
        return false;
    }

    static boolean in(int[] b, BlockPos p) {
        return p.getX() >= b[0] && p.getX() <= b[3] && p.getY() >= b[1] && p.getY() <= b[4] && p.getZ() >= b[2] && p.getZ() <= b[5];
    }

    /** No block of the model outside {@code own} is in the box. */
    private static boolean clean(int[] b, int own, Map<BlockPos, BlockState> cells, Map<BlockPos, Integer> piece) {
        for (BlockPos p : BlockPos.betweenClosed(b[0], b[1], b[2], b[3], b[4], b[5])) {
            Integer of = piece.get(p);
            if (of == null ? solid(cells.get(p)) : of != own) return false;
        }
        return true;
    }

    /** The box grown over the craft a layer at a time, as far as it stays inside the craft's bounds and its own piece. */
    private static int[] grow(int[] box, int own, Map<BlockPos, BlockState> cells, Map<BlockPos, Integer> piece) {
        int[] lo = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE}, hi = {Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        piece.forEach((p, n) -> {
            if (n != own) return;
            int[] c = {p.getX(), p.getY(), p.getZ()};
            for (int i = 0; i < 3; i++) {
                lo[i] = Math.min(lo[i], c[i]);
                hi[i] = Math.max(hi[i], c[i]);
            }
        });
        boolean grew = true;
        while (grew) {
            grew = false;
            for (int side = 0; side < 6; side++) {
                int axis = side % 3;
                boolean up = side >= 3;
                int next = box[side] + (up ? 1 : -1);
                if (up ? next > hi[axis] : next < lo[axis]) continue;
                if (box[axis + 3] - box[axis] + 2 > MAX_SIDE) continue;
                int[] layer = box.clone();
                layer[axis] = next;
                layer[axis + 3] = next;
                if (!clean(layer, own, cells, piece)) continue;
                box[side] = next;
                grew = true;
            }
        }
        return box;
    }

    /**
     * Which piece each block of the craft belongs to: 0 for the body with the assembler, and one for what each bearing
     * turns. Blocks that don't belong to the craft (a dock beside it) are left out. A given box that starts at a bearing's
     * front says what that bearing turns; without one it is whatever is joined to that front, and when that is the body
     * too, only the front block and the sails on it turn, and the bearing goes on {@code touches}.
     */
    static Map<BlockPos, Integer> pieces(Map<BlockPos, BlockState> cells, List<int[]> given, List<BlockPos> touches) {
        Map<BlockPos, BlockPos> fronts = new HashMap<>();
        cells.forEach((p, s) -> {
            BlockPos f = front(p, s);
            if (f != null && solid(cells.get(f))) fronts.put(p, f);
        });
        BlockPos start = null;
        for (Map.Entry<BlockPos, BlockState> e : cells.entrySet())
            if (assembler(e.getValue()) && (start == null || ORDER.compare(e.getKey(), start) < 0)) start = e.getKey();
        Map<BlockPos, Integer> piece = new HashMap<>();
        if (start == null) return piece;
        // A turning part that also touches the body somewhere else: only its hub and the sails on it turn.
        Map<BlockPos, Integer> cut = new HashMap<>();
        fronts.forEach((b, f) -> {
            if (cut.containsKey(f)) return;
            Set<BlockPos> turned = glued(cells, given, f);
            if (turned.isEmpty() || turned.contains(b)) return;
            int n = 1 + cut.values().stream().mapToInt(i -> i).max().orElse(0);
            turned.forEach(p -> cut.putIfAbsent(p, n));
        });
        while (true) {
            piece.clear();
            piece.putAll(cut);
            fill(cells, fronts, piece, start, 0);
            BlockPos touching = null;
            List<BlockPos> bearings = new ArrayList<>(fronts.keySet());
            bearings.sort(ORDER);
            for (BlockPos b : bearings)
                if (touching == null && piece.containsKey(b) && piece.get(b).equals(piece.get(fronts.get(b)))) touching = b;
            if (touching == null) break;
            // Given glue that holds both was made so on purpose.
            if (!glued(cells, given, fronts.get(touching)).contains(touching)) touches.add(touching);
            int n = 1 + cut.values().stream().mapToInt(i -> i).max().orElse(0);
            BlockPos hub = fronts.get(touching);
            ArrayDeque<BlockPos> todo = new ArrayDeque<>(List.of(hub));
            cut.put(hub, n);
            while (!todo.isEmpty()) {
                BlockPos p = todo.poll();
                for (Direction d : Direction.values()) {
                    BlockPos q = p.relative(d);
                    if (q.equals(touching) || cut.containsKey(q) || !solid(cells.get(q)) || !sail(cells.get(q))) continue;
                    cut.put(q, n);
                    todo.add(q);
                }
            }
        }
        // Then what each bearing of the craft turns, and what the bearings on that turn.
        int n = 1 + piece.values().stream().mapToInt(i -> i).max().orElse(0);
        boolean more = true;
        while (more) {
            more = false;
            List<BlockPos> bearings = new ArrayList<>(fronts.keySet());
            bearings.sort(ORDER);
            for (BlockPos b : bearings) {
                if (!piece.containsKey(b) || piece.containsKey(fronts.get(b))) continue;
                fill(cells, fronts, piece, fronts.get(b), n++);
                more = true;
            }
        }
        return piece;
    }

    /** The boxes that hold {@code from}'s piece together. */
    static List<int[]> joined(Map<BlockPos, BlockState> cells, List<int[]> boxes, BlockPos from) {
        Set<BlockPos> piece = glued(cells, boxes, from);
        return boxes.stream().filter(b -> piece.stream().anyMatch(p -> in(b, p))).toList();
    }

    /** The blocks these boxes hold together with {@code from}, itself included; none when no box holds it. */
    private static Set<BlockPos> glued(Map<BlockPos, BlockState> cells, List<int[]> boxes, BlockPos from) {
        Set<BlockPos> out = new HashSet<>();
        ArrayDeque<BlockPos> todo = new ArrayDeque<>(List.of(from));
        Set<int[]> done = new HashSet<>();
        while (!todo.isEmpty()) {
            BlockPos p = todo.poll();
            for (int[] b : boxes) {
                if (!in(b, p) || !done.add(b)) continue;
                for (BlockPos q : cells.keySet()) if (in(b, q) && solid(cells.get(q)) && out.add(q)) todo.add(q);
            }
        }
        return out;
    }

    /** Every block joined to {@code from} by faces, then by edges, without going through a bearing's front. */
    private static void fill(Map<BlockPos, BlockState> cells, Map<BlockPos, BlockPos> fronts, Map<BlockPos, Integer> piece, BlockPos from, int n) {
        Set<BlockPos> turned = new HashSet<>(fronts.values());
        ArrayDeque<BlockPos> todo = new ArrayDeque<>(List.of(from));
        piece.put(from, n);
        while (!todo.isEmpty()) {
            BlockPos p = todo.poll();
            for (int dx = -1; dx <= 1; dx++)
                for (int dy = -1; dy <= 1; dy++)
                    for (int dz = -1; dz <= 1; dz++) {
                        int steps = Math.abs(dx) + Math.abs(dy) + Math.abs(dz);
                        if (steps == 0 || steps > 2) continue;
                        BlockPos q = p.offset(dx, dy, dz);
                        if (piece.containsKey(q) || !solid(cells.get(q))) continue;
                        if (q.equals(fronts.get(p)) || p.equals(fronts.get(q))) continue;
                        // By an edge only between blocks that aren't a bearing's or its part's: those pass close by.
                        if (steps == 2 && (turned.contains(q) || turned.contains(p) || fronts.containsKey(p) || fronts.containsKey(q))) continue;
                        piece.put(q, n);
                        todo.add(q);
                    }
        }
    }

    /** The blocks no box holds. */
    static Set<BlockPos> loose(Map<BlockPos, BlockState> cells, List<int[]> boxes) {
        Set<BlockPos> out = new HashSet<>();
        for (BlockPos p : cells.keySet()) if (boxes.stream().noneMatch(b -> in(b, p))) out.add(p);
        return out;
    }

    static JsonArray json(List<int[]> boxes) {
        JsonArray out = new JsonArray();
        for (int[] b : boxes) {
            JsonArray a = new JsonArray();
            for (int v : b) a.add(v);
            out.add(a);
        }
        return out;
    }

    static List<int[]> read(JsonArray in) {
        List<int[]> out = new ArrayList<>();
        for (JsonElement e : in) {
            JsonArray a = e.getAsJsonArray();
            int[] b = new int[6];
            for (int i = 0; i < 6; i++) b[i] = a.get(i).getAsInt();
            out.add(b);
        }
        return out;
    }
}
