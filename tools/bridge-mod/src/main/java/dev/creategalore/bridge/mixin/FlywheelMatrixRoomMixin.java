package dev.creategalore.bridge.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import dev.engine_room.flywheel.backend.engine.CpuArena;
import dev.engine_room.flywheel.backend.engine.indirect.ResizableStorageArray;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * Flywheel keeps one matrix per contraption, train or ship in a table on the CPU and copies it to the graphics card
 * every frame. The buffer on the card is made for the matrices in use, but the copy takes the whole table, which has
 * room for at least 32. So whenever a Create machine is drawn, usually 5 kB more than fits is written past the end of the
 * buffer, into whatever the driver put behind it. On a card without bounds checks that is another mod's data: when it is
 * Sodium's list of see-through faces, their corners become random numbers and walls of block textures hang in the air.
 * Colorwheel, which draws Flywheel's machines under shader packs, has a copy of the same code. Only their "indirect"
 * backends do this (OpenGL 4.6 cards). The buffer now gets room for the whole table.
 */
@Pseudo
@Mixin(targets = {"dev.engine_room.flywheel.backend.engine.indirect.MatrixBuffer",
        "dev.djefrey.colorwheel.indirect.ClrwlMatrixBuffer"}, remap = false)
public abstract class FlywheelMatrixRoomMixin {
    @Unique private static final AtomicBoolean create_galore_bridge$TOLD = new AtomicBoolean();

    @Shadow(remap = false) @Final private ResizableStorageArray matrices;

    @ModifyArg(method = "flush", at = @At(value = "INVOKE",
            target = "Ldev/engine_room/flywheel/backend/engine/indirect/ResizableStorageArray;ensureCapacity(J)V"))
    private long create_galore_bridge$roomForTheWholeTable(long inUse, @Local CpuArena table) {
        long copied = Math.ceilDiv(table.byteCapacity(), matrices.stride());
        if (copied > inUse && create_galore_bridge$TOLD.compareAndSet(false, true)) {
            LoggerFactory.getLogger("create_galore_bridge").info(
                    "Flywheel copies {} matrices a frame into a buffer made for {}; the buffer now has room for all of them",
                    copied, inUse);
        }
        return Math.max(inUse, copied);
    }
}
