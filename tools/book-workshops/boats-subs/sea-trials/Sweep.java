import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
/** Clears the sea lanes: every ship left over, and any block above the water. */
public class Sweep {
    public static void run(net.minecraft.commands.CommandSourceStack src, String a) throws Exception {
        ServerLevel level = src.getLevel();
        int n = 0;
        for (var x : SubLevelContainer.getContainer(level).getAllSubLevels()) if (!x.isRemoved() && x instanceof ServerSubLevel ss) {
            var p = x.logicalPose().position(); System.out.println("SWEEP ship at " + (int) p.x() + " " + (int) p.y() + " " + (int) p.z());
            Trial.scrap(level, ss); n++; }
        int b = 0;
        for (int lane = 0; lane < 0; lane++) for (BlockPos p : BlockPos.betweenClosed(40000 + 600 * lane - 45, 50, 40000 - 45, 40000 + 600 * lane + 45, 100, 40045)) {
            var st = level.getBlockState(p); boolean wet = p.getY() <= 62;
            if (wet ? !st.is(Blocks.WATER) : !st.isAir()) { b++; level.setBlock(p.immutable(), wet ? Blocks.WATER.defaultBlockState() : Blocks.AIR.defaultBlockState(), 2 | 16); } }
        System.out.println("SWEEP removed " + n + " ships, " + b + " blocks");
    }
}
