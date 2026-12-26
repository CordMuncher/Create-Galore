import com.simibubi.create.Create;
import com.simibubi.create.content.redstone.link.*;
import dev.ryanhcode.sable.Sable;
import java.nio.file.*;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.entity.BlockEntity;

/** /lab Links OUT: writes every loaded Redstone Link network: place, block there now, on a ship or not, sending or listening, strength. */
public class Links {
    public static void run(CommandSourceStack src, String args) throws Exception {
        var level = src.getServer().overworld(); StringBuilder b = new StringBuilder("links\n");
        Create.REDSTONE_LINK_NETWORK_HANDLER.networksIn(level).forEach((k, set) -> {
            for (IRedstoneLinkable l : set) {
                BlockPos p = l.getLocation(); BlockEntity be = l instanceof LinkBehaviour x ? x.blockEntity : null;
                b.append(k.getFirst().getStack().getItem()).append('+').append(k.getSecond().getStack().getItem()).append(' ').append(p.toShortString().replace(" ", "")).append(' ')
                 .append(BuiltInRegistries.BLOCK.getKey(level.getBlockState(p).getBlock())).append(be == null ? "" : " be=" + BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(be.getType()) + (be.isRemoved() ? "(removed)" : ""))
                 .append(Sable.HELPER.getContaining(level, p) != null ? " ship" : " WORLD").append(l.isListening() ? " listens" : " sends ").append(l.isListening() ? "" : l.getTransmittedStrength()).append(l.isAlive() ? "" : " dead").append('\n');
            }
        });
        Files.writeString(Path.of(args.trim()), b.toString());
        src.sendSuccess(() -> Component.literal("links written"), false);
    }
}
