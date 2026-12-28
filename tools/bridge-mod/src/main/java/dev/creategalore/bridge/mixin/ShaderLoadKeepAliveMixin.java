package dev.creategalore.bridge.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.creategalore.bridge.client.ShaderLoad;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Loading a shader pack from its screen no longer costs the connection: the game keeps answering the server's
 * keep-alives meanwhile (see {@link ShaderLoad}). A window that hangs for any other reason, such as one held by its
 * title bar, still counts as frozen, as Minecraft wants it.
 */
@Mixin(RenderSystem.class)
public abstract class ShaderLoadKeepAliveMixin {
    @ModifyReturnValue(method = "isFrozenAtPollEvents", at = @At("RETURN"))
    private static boolean create_galore_bridge$notWhileShadersLoad(boolean frozen) {
        return frozen && !ShaderLoad.running();
    }
}
