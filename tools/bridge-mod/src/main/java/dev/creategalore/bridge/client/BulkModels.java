package dev.creategalore.bridge.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.irisshaders.iris.vertices.IrisVertexFormats;
import net.neoforged.fml.ModList;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Mobs, chests and items are written in one go while a shader pack is loaded, too.
 *
 * Sodium writes a model's cubes (and an item's faces) in bulk. With a pack loaded the buffer has Iris's entity format, which
 * is longer than the game's; Iris registers a serializer that copies the game's part and works out the rest (entity ids,
 * middle of the texture, tangent). Since 0.8.12 Sodium only takes the bulk way into a buffer of exactly the format it writes
 * (its pull request 3716, against a crash where no serializer fits), so Iris's is never asked for and every corner is written
 * by itself, in the picture and again in the shadow map. This says yes for that one pair of formats, once it has seen that
 * the serializer waiting there is Iris's own; every other buffer gets Sodium's answer.
 *
 * -Dcreate_galore_bridge.bulkModels=false leaves it to Sodium.
 */
public final class BulkModels {
    private static final Logger LOG = LoggerFactory.getLogger("create_galore_bridge");
    private static boolean wanted = ModList.get().isLoaded("iris") && ModList.get().isLoaded("sodium")
            && Boolean.parseBoolean(System.getProperty("create_galore_bridge.bulkModels", "true"));
    /** Iris's entity format, once looked at, and whether it can be written in bulk. */
    private static VertexFormat seen;
    private static boolean fits;

    private BulkModels() {}

    /** Whether a buffer in the format {@code buffer} takes vertices in the format {@code written} though the two differ. */
    public static boolean takes(VertexFormat buffer, VertexFormat written) {
        if (!wanted || written != DefaultVertexFormat.NEW_ENTITY) {
            return false;
        }
        if (buffer != seen) {
            if (buffer != IrisVertexFormats.ENTITY) {
                return false;
            }
            fits = irisFillsIn(written, buffer);
            seen = buffer;
            LOG.info(fits ? "Models: written in bulk under shader packs"
                    : "Models: Iris has no serializer for its entity format, written vertex by vertex under shader packs");
        }
        return fits;
    }

    /** Whether Sodium would hand the vertices to Iris's own serializer. (By name: the Bridge isn't compiled against Sodium.) */
    private static boolean irisFillsIn(VertexFormat written, VertexFormat buffer) {
        try {
            Class<?> registry = Class.forName("net.caffeinemc.mods.sodium.api.vertex.serializer.VertexSerializerRegistry");
            Object found = registry.getMethod("get", VertexFormat.class, VertexFormat.class)
                    .invoke(registry.getMethod("instance").invoke(null), written, buffer);
            return found.getClass().getName().equals("net.irisshaders.iris.vertices.sodium.ModelToEntityVertexSerializer");
        } catch (ReflectiveOperationException | RuntimeException e) {
            return false; // no serializer for the pair, or another Sodium: it goes on as it would without us
        }
    }
}
