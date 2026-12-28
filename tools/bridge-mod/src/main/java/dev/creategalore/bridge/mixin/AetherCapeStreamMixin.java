package dev.creategalore.bridge.mixin;

import java.util.Spliterator;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Whenever a player's skin is asked for (several times a frame per player), the Aether looks for the first cape in the
 * one or two cape slots, and starts a search across several processor cores for it, which the frame then waits for. The
 * same search on this thread finds the same first cape at once.
 */
@Pseudo
@Mixin(targets = "com.aetherteam.aether.mixin.AetherMixinHooks", remap = false)
public abstract class AetherCapeStreamMixin {
    @Redirect(method = "isCapeVisible", at = @At(value = "INVOKE",
            target = "Ljava/util/stream/StreamSupport;stream(Ljava/util/Spliterator;Z)Ljava/util/stream/Stream;"), remap = false)
    private static <T> Stream<T> create_galore_bridge$onThisThread(Spliterator<T> slots, boolean parallel) {
        return StreamSupport.stream(slots, false);
    }
}
