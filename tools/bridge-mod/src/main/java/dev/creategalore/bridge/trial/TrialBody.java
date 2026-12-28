package dev.creategalore.bridge.trial;

import net.minecraft.nbt.CompoundTag;

/**
 * Put on every ServerPlayer (ServerPlayerTrialMixin). A player in the test world is a second, empty body; this is where
 * it keeps the real one, exactly as the game would save it: place, inventory, worn things, experience, health, what mods
 * attached to it. Null for a player who is really themselves.
 */
public interface TrialBody {
    CompoundTag create_galore_bridge$home();

    void create_galore_bridge$home(CompoundTag home);
}
