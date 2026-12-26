package dev.creategalore.bridge.mixin;

import it.unimi.dsi.fastutil.ints.IntConsumer;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Sodium keeps the draw order of a chunk section's water and glass faces, and when the section is rebuilt it reuses the
 * parts that didn't change. All the faces of a reused part may have moved up or down the list by the same amount, which
 * Sodium adds while it unpacks a list of 32 or more. It adds it to the wrong number ({@code header & 131071 + moved},
 * where the plus goes first), so the list can start about 131,000 faces too far. The graphics card then reads corners from
 * memory that isn't the section's own: the water goes missing and walls of random block textures hang in the air until
 * that part is built anew. Unpacking the list as if nothing had moved and adding the amount to every face gives the
 * numbers Sodium meant. The first time a game needs this, the log says so.
 */
@Pseudo
@Mixin(targets = "net.caffeinemc.mods.sodium.client.render.chunk.translucent_sorting.bsp_tree.BSPSortState", remap = false)
public abstract class SodiumMovedFaceListMixin {
    @Unique private static final int create_galore_bridge$FIRST_FACE = 131071;
    @Unique private static final AtomicBoolean create_galore_bridge$TOLD = new AtomicBoolean();

    @Shadow
    private static int decompressWithOffset(int[] packed, int moved, IntConsumer faces) {
        throw new AssertionError();
    }

    @Redirect(method = "writeIndexes([I)V", at = @At(value = "INVOKE",
            target = "Lnet/caffeinemc/mods/sodium/client/render/chunk/translucent_sorting/bsp_tree/BSPSortState;decompressWithOffset([IILit/unimi/dsi/fastutil/ints/IntConsumer;)I"))
    private int create_galore_bridge$addTheMoveLast(int[] packed, int moved, IntConsumer faces) {
        int count = decompressWithOffset(packed, 0, face -> faces.accept(face + moved));
        int first = packed[0] & create_galore_bridge$FIRST_FACE;
        int wrong = packed[0] & create_galore_bridge$FIRST_FACE + moved;
        if (wrong != first + moved && create_galore_bridge$TOLD.compareAndSet(false, true)) {
            LoggerFactory.getLogger("create_galore_bridge").info(
                    "Sodium would have drawn {} water or glass faces from the wrong place ({} instead of {}); corrected",
                    count, wrong, first + moved);
        }
        return count;
    }
}
