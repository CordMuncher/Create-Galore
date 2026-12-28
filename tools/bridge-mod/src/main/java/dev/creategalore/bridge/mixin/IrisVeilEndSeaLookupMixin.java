package dev.creategalore.bridge.mixin;

import java.lang.reflect.Method;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * At every draw of a vertex buffer IrisVeil asks Create Simulated whether it is drawing the End sea's shadow map, and it
 * found the class and the method by name each time. They are found once here; the question is still asked at every draw.
 */
@Pseudo
@Mixin(targets = "top.leonx.irisveil.compat.simulated.SimulatedEndSeaCompat", remap = false)
public abstract class IrisVeilEndSeaLookupMixin {
    @Unique
    private static Method create_galore_bridge$ask;
    @Unique
    private static boolean create_galore_bridge$looked;

    @Inject(method = "isRenderingEndSeaShadowMap()Z", at = @At("HEAD"), cancellable = true, remap = false)
    private static void create_galore_bridge$lookOnce(CallbackInfoReturnable<Boolean> cir) {
        if (!create_galore_bridge$looked) {
            create_galore_bridge$looked = true;
            try {
                create_galore_bridge$ask = Class.forName("dev.simulated_team.simulated.content.end_sea.EndSeaShadowRenderer")
                        .getMethod("renderingShadowMap");
            } catch (ReflectiveOperationException | LinkageError e) {
                create_galore_bridge$ask = null; // IrisVeil's answer is "no" then, and so is this one.
            }
        }
        boolean rendering = false;
        if (create_galore_bridge$ask != null) {
            try {
                rendering = Boolean.TRUE.equals(create_galore_bridge$ask.invoke(null));
            } catch (ReflectiveOperationException | LinkageError e) {
                rendering = false;
            }
        }
        cir.setReturnValue(rendering);
    }
}
