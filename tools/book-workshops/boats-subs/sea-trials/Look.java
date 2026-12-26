import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import java.util.*;
/** Counts what stands in a box: /lab Look x0 y0 z0 x1 y1 z1 */
public class Look {
    public static void run(net.minecraft.commands.CommandSourceStack src, String a) throws Exception {
        int[] v = Arrays.stream(a.trim().split(" ")).mapToInt(Integer::parseInt).toArray(); var level = src.getLevel(); Map<String, Integer> n = new TreeMap<>();
        for (BlockPos p : BlockPos.betweenClosed(v[0], v[1], v[2], v[3], v[4], v[5])) { var st = level.getBlockState(p); n.merge(BuiltInRegistries.BLOCK.getKey(st.getBlock()).toString() + (st.getFluidState().isEmpty() || st.getFluidState().isSource() ? "" : "(flowing)"), 1, Integer::sum); }
        for (var e : level.getEntities((net.minecraft.world.entity.Entity) null, new net.minecraft.world.phys.AABB(v[0], v[1], v[2], v[3], v[4], v[5]))) n.merge("entity " + e.getType().toShortString() + (e instanceof net.minecraft.world.entity.item.ItemEntity i ? " " + i.getItem() : ""), 1, Integer::sum);
        System.out.println("LOOK " + level.dimension().location() + " " + n);
        for (var x : SubLevelContainer.getContainer(level).getAllSubLevels()) System.out.println("LOOK ship " + x.logicalPose().position() + " removed=" + x.isRemoved());
    }
}
