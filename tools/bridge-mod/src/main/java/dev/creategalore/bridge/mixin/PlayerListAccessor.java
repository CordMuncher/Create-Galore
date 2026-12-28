package dev.creategalore.bridge.mixin;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Who is who on the server, for a player's second body in the test world (trial/BodySwap). */
@Mixin(PlayerList.class)
public interface PlayerListAccessor {
    @Accessor("playersByUUID")
    Map<UUID, ServerPlayer> create_galore_bridge$byId();

    /** The list itself; what {@code getPlayers} hands out can't be changed. */
    @Accessor("players")
    List<ServerPlayer> create_galore_bridge$players();
}
