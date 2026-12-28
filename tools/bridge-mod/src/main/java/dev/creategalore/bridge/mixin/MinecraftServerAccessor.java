package dev.creategalore.bridge.mixin;

import java.util.concurrent.Executor;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelStorageSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** What the server makes its own worlds with, for the test worlds (trial/TrialLevels). */
@Mixin(MinecraftServer.class)
public interface MinecraftServerAccessor {
    @Accessor("executor")
    Executor create_galore_bridge$executor();

    @Accessor("storageSource")
    LevelStorageSource.LevelStorageAccess create_galore_bridge$storage();
}
