package dev.creategalore.bridge.mixin;

import dev.creategalore.bridge.client.SmogHaze;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;
import net.irisshaders.iris.gl.uniform.FloatSupplier;
import net.irisshaders.iris.gl.uniform.UniformHolder;
import net.irisshaders.iris.gl.uniform.UniformUpdateFrequency;
import net.irisshaders.iris.shaderpack.IdMap;
import net.irisshaders.iris.shaderpack.properties.PackDirectives;
import net.irisshaders.iris.uniforms.FrameUpdateNotifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Smog for shader packs: cg_smog, 0..1 (see {@link SmogHaze}), for every program that declares it. */
@Pseudo
@Mixin(targets = "net.irisshaders.iris.uniforms.CommonUniforms", remap = false)
public abstract class IrisSmogUniformMixin {
    /** The pipelines' frame notifiers already told to tell of a new frame (one per pipeline, shared by its programs). */
    @Unique
    private static final Set<FrameUpdateNotifier> create_galore_bridge$told = Collections.newSetFromMap(new WeakHashMap<>());

    @Inject(method = "addNonDynamicUniforms", at = @At("TAIL"))
    private static void create_galore_bridge$smogUniform(UniformHolder uniforms, IdMap idMap, PackDirectives directives,
                                                         FrameUpdateNotifier updateNotifier, CallbackInfo ci) {
        if (create_galore_bridge$told.add(updateNotifier)) {
            updateNotifier.addListener(SmogHaze::newFrame);
        }
        uniforms.uniform1f(UniformUpdateFrequency.PER_FRAME, "cg_smog", (FloatSupplier) SmogHaze::thickness);
    }
}
