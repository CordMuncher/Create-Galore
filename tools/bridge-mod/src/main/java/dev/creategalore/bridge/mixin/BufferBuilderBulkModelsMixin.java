package dev.creategalore.bridge.mixin;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.creategalore.bridge.client.BulkModels;
import org.lwjgl.system.MemoryStack;
import org.spongepowered.asm.mixin.Dynamic;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Answers Sodium's question whether a buffer takes vertices of a format in one go (see {@link BulkModels}). Sodium's own
 * answer is a default method of the interface its mixin puts on BufferBuilder (BufferBuilderExtension), so a method of the
 * same name in the class itself comes before it. Without Sodium nobody calls these.
 */
@Mixin(value = BufferBuilder.class, priority = 1100)
public abstract class BufferBuilderBulkModelsMixin {
    @Shadow
    @Final
    private VertexFormat format;
    @Shadow
    private int vertices;

    @Shadow
    protected abstract void endLastVertex();

    /** Up to Sodium 0.8.13. */
    public boolean canUseIntrinsics(VertexFormat written) {
        return written == format || BulkModels.takes(format, written);
    }

    /** From Sodium 0.8.14 on. */
    public boolean sodium$canUseIntrinsics(VertexFormat written) {
        return written == format || BulkModels.takes(format, written);
    }

    // Iris works out a face's tangent, normal and texture middle once its fourth corner is done, and a corner written by
    // itself is only done when the next one begins. With a bulk write in between it never was: that face stayed without
    // them, and from there on Iris took the last corner of one face and three of the next for a face.
    @Dynamic("Sodium's VertexBufferWriter.push")
    @Inject(method = "push", at = @At("HEAD"), remap = false)
    private void create_galore_bridge$finishLast(MemoryStack stack, long source, int count, VertexFormat written, CallbackInfo ci) {
        if (vertices > 0 && written != format && BulkModels.takes(format, written)) {
            endLastVertex();
        }
    }
}
