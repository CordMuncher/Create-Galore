package dev.creategalore.bridge.trial;

import com.mojang.logging.LogUtils;
import dev.creategalore.bridge.mixin.AttachmentHolderAccessor;
import dev.creategalore.bridge.mixin.PlayerListAccessor;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.game.ClientboundChangeDifficultyPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.ClientboundSetDefaultSpawnPositionPacket;
import net.minecraft.network.protocol.game.ClientboundSetExperiencePacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.storage.LevelData;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.attachment.AttachmentHolder;
import net.neoforged.neoforge.attachment.AttachmentSync;
import net.neoforged.neoforge.event.EventHooks;
import org.slf4j.Logger;

/**
 * Gives a connected player another body, the way the game does after the credits (PlayerList.respawn), but copying
 * nothing over. Going into the test world the new body is empty, so there is no list of things to clear that a mod could
 * be missing from: whatever keeps items or powers on a player starts from nothing. Coming back, the new body is read from
 * the real one's saved data by the same code that reads it when a player joins.
 */
final class BodySwap {
    private static final Logger LOG = LogUtils.getLogger();

    private BodySwap() {
    }

    static CompoundTag home(ServerPlayer player) {
        return player instanceof TrialBody body ? body.create_galore_bridge$home() : null;
    }

    /**
     * An empty body for the player at a place in the test world. Returns null, with nothing changed, if the real one
     * can't be kept safe.
     */
    static ServerPlayer enter(ServerPlayer real, ServerLevel to, Vec3 at, float yaw, float pitch) {
        if (!(real instanceof TrialBody) || home(real) != null) return null;
        real.closeContainer();
        CompoundTag home = real.saveWithoutId(new CompoundTag());
        ServerPlayer body = null;
        try {
            body = new ServerPlayer(real.server, to, real.getGameProfile(), real.clientInformation());
            CompoundTag survival = new CompoundTag();
            survival.putInt("playerGameType", net.minecraft.world.level.GameType.SURVIVAL.getId());
            body.loadGameTypes(survival);
            ((TrialBody) body).create_galore_bridge$home(home);
            // What the game would write to disk for the new body has to be the real one, whole; otherwise stay out.
            if (!body.saveWithoutId(new CompoundTag()).equals(home)) throw new IllegalStateException("the saved player isn't the real one");
        } catch (RuntimeException | LinkageError e) {
            LOG.error("Kept {} out of the test world: their things couldn't be made safe", real.getGameProfile().getName(), e);
            real.getAdvancements().setPlayer(real);
            return null;
        }
        place(real, body, to, at, yaw, pitch);
        return body;
    }

    /** The real player again, at a place at home. Throws if their data can't be read; nothing has changed then. */
    static ServerPlayer leave(ServerPlayer trial, ServerLevel to, Vec3 at) {
        CompoundTag home = home(trial);
        ServerPlayer body = new ServerPlayer(trial.server, to, trial.getGameProfile(), trial.clientInformation());
        try {
            body.load(home.copy());
            body.loadGameTypes(home);
        } catch (RuntimeException | LinkageError e) {
            trial.getAdvancements().setPlayer(trial);
            throw e;
        }
        trial.closeContainer();
        place(trial, body, to, at, body.getYRot(), body.getXRot());
        undoRespawn(body, home);
        return body;
    }

    /**
     * Some mods treat every new body as one that died, and empty or refill things on it (Iron's Spells' mana). Coming
     * home isn't that: what such a mod changed on the real player goes back to what was saved.
     */
    private static void undoRespawn(ServerPlayer body, CompoundTag home) {
        CompoundTag now = body.saveWithoutId(new CompoundTag()), changed = new CompoundTag();
        CompoundTag was = home.getCompound(AttachmentHolder.ATTACHMENTS_NBT_KEY), is = now.getCompound(AttachmentHolder.ATTACHMENTS_NBT_KEY);
        for (String key : was.getAllKeys()) if (!was.get(key).equals(is.get(key))) changed.put(key, was.get(key).copy());
        if (!changed.isEmpty()) ((AttachmentHolderAccessor) body).create_galore_bridge$read(body.registryAccess(), changed);
        if (!home.getList("Inventory", Tag.TAG_COMPOUND).equals(now.getList("Inventory", Tag.TAG_COMPOUND)))
            body.getInventory().load(home.getList("Inventory", Tag.TAG_COMPOUND));
        body.getFoodData().readAdditionalSaveData(home);
        if (home.getFloat("Health") > 0) body.setHealth(home.getFloat("Health"));
    }

    /**
     * The second half of PlayerList.respawn: takes the old body out of its world and connects the player to the new one.
     * If it breaks halfway the player has to join again; what is saved then is the real one, whichever body it was.
     */
    private static void place(ServerPlayer old, ServerPlayer body, ServerLevel level, Vec3 at, float yaw, float pitch) {
        PlayerList list = old.server.getPlayerList();
        old.unRide();
        ((PlayerListAccessor) list).create_galore_bridge$players().remove(old);
        old.serverLevel().removePlayerImmediately(old, Entity.RemovalReason.CHANGED_DIMENSION);
        body.connection = old.connection;
        body.setId(old.getId());
        body.setMainArm(old.getMainArm());
        if (old.getChatSession() != null) body.setChatSession(old.getChatSession());
        body.moveTo(at.x, at.y, at.z, yaw, pitch);
        body.connection.player = body;
        LevelData data = level.getLevelData();
        body.connection.send(new ClientboundRespawnPacket(body.createCommonSpawnInfo(level), (byte) 0));
        body.connection.teleport(at.x, at.y, at.z, yaw, pitch);
        body.connection.send(new ClientboundSetDefaultSpawnPositionPacket(level.getSharedSpawnPos(), level.getSharedSpawnAngle()));
        body.connection.send(new ClientboundChangeDifficultyPacket(data.getDifficulty(), data.isDifficultyLocked()));
        body.connection.send(new ClientboundSetExperiencePacket(body.experienceProgress, body.totalExperience, body.experienceLevel));
        list.sendActivePlayerEffects(body);
        list.sendLevelInfo(body, level);
        list.sendPlayerPermissionLevel(body);
        level.addRespawnedPlayer(body);
        ((PlayerListAccessor) list).create_galore_bridge$players().add(body);
        ((PlayerListAccessor) list).create_galore_bridge$byId().put(body.getUUID(), body);
        body.initInventoryMenu();
        body.setHealth(body.getHealth());
        AttachmentSync.syncInitialPlayerAttachments(body);
        EventHooks.firePlayerRespawnEvent(body, true);
        body.onUpdateAbilities();
        body.connection.resetPosition();
    }
}
