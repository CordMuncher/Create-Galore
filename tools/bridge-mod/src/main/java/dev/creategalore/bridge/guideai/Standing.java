package dev.creategalore.bridge.guideai;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Blocks that can't stay where a build puts them: a hanging lantern with nothing above it, a wall torch with no wall, a
 * lever on a missing block. The Schematicannon leaves them out, and placed by hand they drop off. The game's own rule for
 * each block is asked, in a world that holds only the build.
 */
final class Standing {
    private Standing() {
    }

    /** Which blocks can't stay, as faults or ({@code strict} false) as a note; null when all can. */
    @Nullable
    static BuildCheck.Report check(Map<BlockPos, BlockState> cells, @Nullable ServerLevel level, boolean strict) {
        if (level == null || cells.isEmpty()) return null;
        int ground = cells.keySet().stream().mapToInt(BlockPos::getY).min().orElse(0);
        Alone bright = new Alone(cells, level, 15), dark = new Alone(cells, level, 0);
        List<String> loose = new ArrayList<>();
        for (BlockPos p : cells.keySet().stream().sorted().toList()) {
            BlockState s = cells.get(p);
            // The lowest layer stands on ground the build doesn't show, the vehicle check judges Physics Assemblers, and
            // farmland under a parked harvester stays a block (it turns to dirt).
            if (s.isAir() || s.getBlock() instanceof FarmBlock || p.getY() == ground || VehicleCheck.id(s).equals("simulated:physics_assembler")) continue;
            if (!stays(s, bright, p) && !stays(s, dark, p)) loose.add(s.getBlock().getName().getString() + " at " + p.getX() + "," + p.getY() + "," + p.getZ());
        }
        if (loose.isEmpty()) return null;
        String fault = "these can't stay where they are, so a Schematicannon leaves them out and by hand they drop off: "
                + String.join(", ", loose.subList(0, Math.min(8, loose.size()))) + (loose.size() > 8 ? " and " + (loose.size() - 8) + " more" : "")
                + ". Give each what it needs (a hanging lantern a chain or a full block above it, a torch or lever the full side of a "
                + "block, a plant its soil), turn it to a block that is there, or leave it out";
        return new BuildCheck.Report("What stays put" + BuildCheck.FOR_YOU + ":\n- " + (strict ? "PROBLEM: " + fault
                : Character.toUpperCase(fault.charAt(0)) + fault.substring(1) + ", unless something this model doesn't show holds it")
                + ".", strict ? List.of(fault) : List.of());
    }

    private static boolean stays(BlockState s, Alone world, BlockPos p) {
        try {
            return s.canSurvive(world, p);
        } catch (RuntimeException | LinkageError e) {
            // A block that asks for more than a build alone can answer.
            return true;
        }
    }

    /** The build by itself, with the real world's rules (biome, registries) and one light level throughout. */
    private record Alone(Map<BlockPos, BlockState> cells, ServerLevel level, int light) implements LevelReader {
        @Override
        public BlockState getBlockState(BlockPos pos) {
            return cells.getOrDefault(pos, Blocks.AIR.defaultBlockState());
        }

        @Override
        public FluidState getFluidState(BlockPos pos) {
            return getBlockState(pos).getFluidState();
        }

        @Override
        @Nullable
        public BlockEntity getBlockEntity(BlockPos pos) {
            return null;
        }

        @Override
        @Nullable
        public ChunkAccess getChunk(int x, int z, ChunkStatus status, boolean required) {
            return null;
        }

        @Override
        public boolean hasChunk(int x, int z) {
            return true;
        }

        @Override
        public int getHeight(Heightmap.Types type, int x, int z) {
            return getMinBuildHeight();
        }

        @Override
        public int getRawBrightness(BlockPos pos, int darken) {
            return light;
        }

        @Override
        public boolean canSeeSky(BlockPos pos) {
            return light > 0;
        }

        @Override
        public int getSkyDarken() {
            return 0;
        }

        @Override
        public BiomeManager getBiomeManager() {
            return level.getBiomeManager();
        }

        @Override
        public Holder<Biome> getUncachedNoiseBiome(int x, int y, int z) {
            return level.getUncachedNoiseBiome(x, y, z);
        }

        @Override
        public boolean isClientSide() {
            return false;
        }

        @Override
        public int getSeaLevel() {
            return level.getSeaLevel();
        }

        @Override
        public DimensionType dimensionType() {
            return level.dimensionType();
        }

        @Override
        public RegistryAccess registryAccess() {
            return level.registryAccess();
        }

        @Override
        public FeatureFlagSet enabledFeatures() {
            return level.enabledFeatures();
        }

        @Override
        public float getShade(Direction side, boolean shade) {
            return 1;
        }

        @Override
        public LevelLightEngine getLightEngine() {
            return level.getLightEngine();
        }

        @Override
        public WorldBorder getWorldBorder() {
            return level.getWorldBorder();
        }

        @Override
        @Nullable
        public BlockGetter getChunkForCollisions(int x, int z) {
            return null;
        }

        @Override
        public List<VoxelShape> getEntityCollisions(@Nullable Entity entity, AABB box) {
            return List.of();
        }
    }
}
