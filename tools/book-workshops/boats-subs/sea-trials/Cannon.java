import com.simibubi.create.foundation.utility.BlockHelper;
import java.nio.file.*;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.EntityBlock;

/** /lab Cannon NBT OUT: the block data Create's Schematicannon would print for each lever and link of a schematic. */
public class Cannon {
    public static void run(CommandSourceStack src, String args) throws Exception {
        String[] a = args.trim().split(" "); var level = src.getServer().overworld(); StringBuilder b = new StringBuilder("cannon\n");
        CompoundTag t = NbtIo.readCompressed(Path.of(a[0]), NbtAccounter.unlimitedHeap()); ListTag pal = t.getList("palette", 10);
        for (Tag e : t.getList("blocks", 10)) {
            CompoundTag c = (CompoundTag) e; var st = NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), pal.getCompound(c.getInt("state")));
            String id = BuiltInRegistries.BLOCK.getKey(st.getBlock()).toString();
            if (!(st.getBlock() instanceof EntityBlock eb) || !(id.contains("lever") || id.contains("redstone_link"))) continue;
            var be = eb.newBlockEntity(new BlockPos(0, 200, 0), st); be.setLevel(level);
            if (c.contains("nbt")) be.loadWithComponents(c.getCompound("nbt"), level.registryAccess());
            b.append(st).append(" -> ").append(BlockHelper.prepareBlockEntityData(level, st, be)).append('\n');
        }
        Files.writeString(Path.of(a[1]), b.toString()); src.sendSuccess(() -> Component.literal("cannon written"), false);
    }
}
