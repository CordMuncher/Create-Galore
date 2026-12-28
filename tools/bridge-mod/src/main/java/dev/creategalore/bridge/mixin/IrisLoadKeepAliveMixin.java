package dev.creategalore.bridge.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.creategalore.bridge.client.ShaderLoad;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

/** Marks the time Iris spends loading a shader pack, also when it ends in an error (see {@link ShaderLoad}). */
@Pseudo
@Mixin(targets = "net.irisshaders.iris.Iris", remap = false)
public abstract class IrisLoadKeepAliveMixin {
    @WrapMethod(method = "reload")
    private static void create_galore_bridge$loading(Operation<Void> original) {
        ShaderLoad.started();
        try {
            original.call();
        } finally {
            ShaderLoad.ended();
        }
    }
}
