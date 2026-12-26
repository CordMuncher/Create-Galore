import com.google.gson.*;
import com.maxenonyme.createsubmarine.submarine.config.HullStrengthConfig;
import dev.ryanhcode.sable.physics.config.block_properties.PhysicsBlockPropertyHelper;
import java.lang.reflect.*;
import java.nio.file.*;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;

/** /lab Dump OUT.json: every block's mass, hull rating, shape kind and states. */
public class Dump {
    public static void run(CommandSourceStack src, String args) throws Exception {
        JsonObject all = new JsonObject(); var level = src.getServer().overworld();
        for (Block b : BuiltInRegistries.BLOCK) {
            BlockState s = b.defaultBlockState(); JsonObject o = new JsonObject();
            try { o.addProperty("mass", PhysicsBlockPropertyHelper.getMass(level, new BlockPos(0, 100, 0), s)); } catch (Throwable t) { o.addProperty("mass", -1); }
            HullStrengthConfig.getFor(s).ifPresent(h -> o.addProperty("depth", h.maxWaterDepth()));
            o.addProperty("full", s.isCollisionShapeFullBlock(EmptyBlockGetter.INSTANCE, BlockPos.ZERO)); o.addProperty("occ", s.canOcclude());
            o.addProperty("light", s.getLightEmission()); if (s.hasBlockEntity()) o.addProperty("be", true);
            if (b instanceof StairBlock st) for (Class<?> c = b.getClass(); c != null; c = c.getSuperclass()) try { Field f = c.getDeclaredField("base"); f.setAccessible(true); o.addProperty("base", BuiltInRegistries.BLOCK.getKey((Block) f.get(st)).toString()); break; } catch (NoSuchFieldException x) { }
            if (b instanceof SlabBlock) o.addProperty("slab", true);
            JsonObject pr = new JsonObject(); for (var p : s.getProperties()) { JsonArray v = new JsonArray(); p.getPossibleValues().forEach(x -> v.add(name(p, x))); pr.add(p.getName(), v); } if (pr.size() > 0) o.add("props", pr);
            all.add(BuiltInRegistries.BLOCK.getKey(b).toString(), o);
        }
        Files.writeString(Path.of(args.trim()), all.toString());
    }
    @SuppressWarnings({"unchecked", "rawtypes"}) static String name(net.minecraft.world.level.block.state.properties.Property p, Object v) { return p.getName((Comparable) v); }
}
