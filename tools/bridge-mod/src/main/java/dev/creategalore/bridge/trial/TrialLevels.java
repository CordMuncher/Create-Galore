package dev.creategalore.bridge.trial;

import com.google.common.collect.ImmutableList;
import com.mojang.logging.LogUtils;
import dev.creategalore.bridge.CreateGaloreBridge;
import dev.creategalore.bridge.mixin.MinecraftServerAccessor;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.progress.ChunkProgressListener;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.DerivedLevelData;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.storage.ServerLevelData;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.LevelEvent;
import org.slf4j.Logger;

/**
 * One test world per player, made the first time they need it and kept until the server stops. It takes the overworld's
 * own dimension type, so air pressure, ceiling and light are the ones a build meets at home. Nothing in it is worth
 * keeping: its files are thrown away when the server stops, and again at the next start in case it crashed.
 */
final class TrialLevels {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String PREFIX = "trial_";

    private TrialLevels() {
    }

    static ResourceKey<Level> key(UUID player) {
        return ResourceKey.create(Registries.DIMENSION, ResourceLocation.fromNamespaceAndPath(CreateGaloreBridge.ID,
                PREFIX + player.toString().replace("-", "")));
    }

    static boolean is(Level level) {
        return level != null && is(level.dimension());
    }

    static boolean is(ResourceKey<Level> key) {
        return is(key.location());
    }

    static boolean is(ResourceLocation dimension) {
        return dimension.getNamespace().equals(CreateGaloreBridge.ID) && dimension.getPath().startsWith(PREFIX);
    }

    /** The player's own test world. Only call between ticks: it changes the list of worlds the server ticks. */
    static ServerLevel of(MinecraftServer server, UUID player) {
        ResourceKey<Level> key = key(player);
        ServerLevel old = server.getLevel(key);
        if (old != null) return old;
        ServerLevel overworld = server.overworld();
        LevelStem stem = new LevelStem(overworld.dimensionTypeRegistration(),
                new TrialGenerator(server.registryAccess().registryOrThrow(Registries.BIOME).getHolderOrThrow(Biomes.PLAINS)));
        MinecraftServerAccessor inside = (MinecraftServerAccessor) server;
        ServerLevel level = new ServerLevel(server, inside.create_galore_bridge$executor(), inside.create_galore_bridge$storage(),
                new Data(server), key, stem, Quiet.INSTANCE, false, BiomeManager.obfuscateSeed(server.getWorldData().worldGenOptions().seed()),
                ImmutableList.of(), false, overworld.getRandomSequences());
        server.forgeGetWorldMap().put(key, level);
        server.markWorldsDirty();
        NeoForge.EVENT_BUS.post(new LevelEvent.Load(level));
        LOG.info("Made a test world: {}", key.location());
        return level;
    }

    /** Where new bodies look for a place to stand; somewhere loaded, or the server waits for the ground there to be made. */
    static void spawn(ServerLevel level, BlockPos at) {
        if (level.getLevelData() instanceof Data data) data.spawn = at;
    }

    /** Deletes what test worlds left on disk. Only call while none is loaded. */
    static void clear(MinecraftServer server) {
        Path root = server.getWorldPath(LevelResource.ROOT);
        clear(root.resolve("dimensions").resolve(CreateGaloreBridge.ID), PREFIX);
        // Chunksmith keeps distant views of every world it sees.
        clear(root.resolve("chunksmith").resolve("lod"), CreateGaloreBridge.ID + "_" + PREFIX);
    }

    private static void clear(Path folder, String prefix) {
        if (!Files.isDirectory(folder)) return;
        try (Stream<Path> worlds = Files.list(folder)) {
            for (Path world : worlds.filter(p -> p.getFileName().toString().startsWith(prefix)).toList()) {
                try (Stream<Path> files = Files.walk(world)) {
                    for (Path f : files.sorted(java.util.Comparator.reverseOrder()).toList()) Files.deleteIfExists(f);
                } catch (IOException e) {
                    LOG.debug("Couldn't clear {} yet ({}); it goes at the next start", world, e.toString());
                }
            }
        } catch (IOException e) {
            LOG.debug("Couldn't look for old test worlds ({})", e.toString());
        }
    }

    /**
     * Which test ground is next. Kept with the world and never reused soon, so a map or distant view a player's game
     * remembers never shows an older test over a new one.
     */
    static final class Grounds extends SavedData {
        private static final Factory<Grounds> FACTORY = new Factory<>(Grounds::new, Grounds::load, DataFixTypes.LEVEL);
        private int next;

        static int next(MinecraftServer server) {
            Grounds g = server.overworld().getDataStorage().computeIfAbsent(FACTORY, "create_galore_test_grounds");
            int n = g.next;
            g.next = (n + 1) % (TrialMap.ACROSS * TrialMap.ROWS);
            g.setDirty();
            return n;
        }

        private static Grounds load(CompoundTag tag, HolderLookup.Provider registries) {
            Grounds g = new Grounds();
            g.next = tag.getInt("next");
            return g;
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            tag.putInt("next", next);
            return tag;
        }
    }

    /** Always a clear noon, peaceful, with game rules of its own that never touch the real world's. */
    private static final class Data extends DerivedLevelData {
        private static final long NOON = 6000;
        private final GameRules rules;
        private BlockPos spawn = BlockPos.ZERO;

        Data(MinecraftServer server) {
            super(server.getWorldData(), (ServerLevelData) server.overworld().getLevelData());
            rules = server.getWorldData().getGameRules().copy();
            for (var off : java.util.List.of(GameRules.RULE_DAYLIGHT, GameRules.RULE_WEATHER_CYCLE, GameRules.RULE_DOMOBSPAWNING,
                    GameRules.RULE_DOFIRETICK, GameRules.RULE_MOBGRIEFING, GameRules.RULE_ANNOUNCE_ADVANCEMENTS, GameRules.RULE_SHOWDEATHMESSAGES,
                    GameRules.RULE_DOINSOMNIA)) rules.getRule(off).set(false, null);
            rules.getRule(GameRules.RULE_KEEPINVENTORY).set(true, null);
            rules.getRule(GameRules.RULE_RANDOMTICKING).set(0, null);
        }

        @Override
        public GameRules getGameRules() {
            return rules;
        }

        @Override
        public BlockPos getSpawnPos() {
            return spawn;
        }

        @Override
        public long getDayTime() {
            return NOON;
        }

        @Override
        public boolean isRaining() {
            return false;
        }

        @Override
        public boolean isThundering() {
            return false;
        }

        @Override
        public Difficulty getDifficulty() {
            return Difficulty.PEACEFUL;
        }
    }

    private enum Quiet implements ChunkProgressListener {
        INSTANCE;

        @Override
        public void updateSpawnPos(ChunkPos pos) {
        }

        @Override
        public void onStatusChange(ChunkPos pos, ChunkStatus status) {
        }

        @Override
        public void start() {
        }

        @Override
        public void stop() {
        }
    }
}
