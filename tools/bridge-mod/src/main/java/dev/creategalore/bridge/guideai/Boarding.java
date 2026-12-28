package dev.creategalore.bridge.guideai;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;

/**
 * How a player gets into a build that was just printed and not yet assembled, so that they can work its Physics Assembler
 * and stand at its helm. On land they come from the ground all round it; a build on the water stands on the surface with a
 * dock along its east side, one step higher.
 */
public final class Boarding {
    /** How wide the ground (or the dock) beside the build is taken to be. */
    private static final int BESIDE = 2;

    private Boarding() {
    }

    /**
     * What a printed build lacks: {@code reachable} when a player gets in by themselves; otherwise {@code entry} is the cell
     * a gangway from the east can lead to, level with its floor, or null when there is none.
     */
    public record Way(boolean reachable, BlockPos entry) {
    }

    public static Way of(Map<BlockPos, BlockState> blocks, boolean afloat) {
        BlockGetter getter = new PlayerCheck.Cells(blocks);
        Set<BlockPos> assemblers = new HashSet<>(), controls = new HashSet<>();
        int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, low = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (Map.Entry<BlockPos, BlockState> e : blocks.entrySet()) {
            BlockPos p = e.getKey();
            String id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(e.getValue().getBlock()).toString();
            if (id.equals("simulated:physics_assembler")) assemblers.add(p);
            if (VehicleCheck.isControl(id) || id.endsWith("_seat") || id.endsWith(":seat")) controls.add(p);
            minX = Math.min(minX, p.getX());
            minZ = Math.min(minZ, p.getZ());
            low = Math.min(low, p.getY());
            maxX = Math.max(maxX, p.getX());
            maxZ = Math.max(maxZ, p.getZ());
        }
        if (assemblers.isEmpty() && controls.isEmpty()) return new Way(true, null);
        Map<BlockPos, PlayerCheck.Node> aboard = PlayerCheck.standing(blocks, getter), all = new HashMap<>(aboard);
        Set<PlayerCheck.Node> start = new HashSet<>();
        int y = afloat ? low + 1 : low;
        for (int x = afloat ? maxX + 1 : minX - BESIDE; x <= maxX + BESIDE; x++)
            for (int z = minZ - BESIDE; z <= maxZ + BESIDE; z++) {
                BlockPos cell = new BlockPos(x, y, z);
                if (all.containsKey(cell) || !PlayerCheck.free(blocks, getter, cell, y, y + 1.8)) continue;
                PlayerCheck.Node n = new PlayerCheck.Node(cell, y, false, true);
                all.put(cell, n);
                if (x > maxX || x < minX || z < minZ || z > maxZ) start.add(n);
            }
        Set<PlayerCheck.Node> reached = PlayerCheck.walk(blocks, getter, all, start, false);
        boolean works = any(blocks, getter, reached, assemblers, low), steers = any(blocks, getter, reached, controls, low);
        if (works && steers) return new Way(true, null);
        // Where they have to get to, and every place that leads there.
        Map<PlayerCheck.Node, Integer> in = null;
        for (Set<BlockPos> goal : List.of(assemblers, controls)) {
            if (goal.isEmpty()) continue;
            Set<PlayerCheck.Node> at = new HashSet<>();
            for (PlayerCheck.Node n : aboard.values()) if (any(blocks, getter, Set.of(n), goal, low)) at.add(n);
            Map<PlayerCheck.Node, Integer> from = PlayerCheck.steps(blocks, getter, aboard, at, true);
            if (in == null) in = from;
            else {
                in.keySet().retainAll(from.keySet());
                in.replaceAll((n, d) -> d + from.get(n));
            }
        }
        PlayerCheck.Node best = null;
        double cost = 0;
        for (PlayerCheck.Node n : in.keySet()) {
            if (n.climb() || n.top() < y || !open(blocks, getter, n, maxX)) continue;
            // Low, on the dock's side, and few steps from where they are going: the hatch rather than a fin.
            double c = 2 * n.top() + 0.5 * (maxX - n.cell().getX()) + in.get(n);
            if (best != null && c >= cost) continue;
            best = n;
            cost = c;
        }
        return new Way(false, best == null ? null : best.cell());
    }

    private static boolean any(Map<BlockPos, BlockState> blocks, BlockGetter getter, Set<PlayerCheck.Node> from, Set<BlockPos> targets, int ground) {
        return targets.isEmpty() || from.stream().anyMatch(n -> targets.stream().anyMatch(t -> PlayerCheck.clicks(blocks, getter, n, t, ground)));
    }

    /** Whether nothing of the build stands between this place and the open air east of it. */
    private static boolean open(Map<BlockPos, BlockState> blocks, BlockGetter getter, PlayerCheck.Node n, int maxX) {
        for (int x = n.cell().getX() + 1; x <= maxX; x++) {
            BlockPos c = new BlockPos(x, n.cell().getY(), n.cell().getZ());
            if (blocks.containsKey(c) || blocks.containsKey(c.above())) return false;
        }
        return true;
    }
}
