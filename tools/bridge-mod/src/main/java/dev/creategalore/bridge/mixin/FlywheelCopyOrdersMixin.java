package dev.creategalore.bridge.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.lwjgl.opengl.GL45C;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Flywheel's indirect backend has a compute shader copy its data into place, following a list of copy orders. It tells
 * the driver which part of the shared memory it wrote before it writes that list, so the shader may still see what was
 * there before: old orders, which put data in the wrong place. The list is now announced as well.
 */
@Pseudo
@Mixin(targets = "dev.engine_room.flywheel.backend.engine.indirect.StagingBuffer", remap = false)
public abstract class FlywheelCopyOrdersMixin {
    @Shadow @Final private int vbo;
    @Shadow @Final private long map;

    @WrapOperation(method = "dispatchScatter", at = @At(value = "INVOKE",
            target = "Lorg/lwjgl/system/MemoryUtil;memCopy(JJJ)V"))
    private void create_galore_bridge$announceTheOrders(long orders, long to, long bytes, Operation<Void> copy) {
        copy.call(orders, to, bytes);
        GL45C.glFlushMappedNamedBufferRange(vbo, to - map, bytes);
    }
}
