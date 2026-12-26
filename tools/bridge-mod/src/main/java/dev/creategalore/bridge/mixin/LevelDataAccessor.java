package dev.creategalore.bridge.mixin;

import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.WritableLevelData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Gives the book's workshop dimension a clock of its own (guideai/TestBench), so its machines can run ahead of the world. */
@Mixin(Level.class)
public interface LevelDataAccessor {
    @Mutable
    @Accessor("levelData")
    void createGalore$setLevelData(WritableLevelData data);
}
