package dev.creategalore.bridge.trial;

import com.mojang.logging.LogUtils;
import com.simibubi.create.content.schematics.SchematicPrinter;
import com.simibubi.create.foundation.utility.BlockHelper;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import net.createmod.catnip.levelWrappers.SchematicLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.piston.PistonHeadBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import org.slf4j.Logger;

/**
 * The build under test, set down in the test world the way a Schematicannon leaves it: blocks with their settings, then
 * the Super Glue; nothing assembled, fuelled or started. Read from the structure file "Save as schematic" would write.
 */
final class TrialBuild {
    private static final Logger LOG = LogUtils.getLogger();
    /** Marks a build that belongs on the water: hulls, water propellers, sails. */
    private static final Set<String> AFLOAT = Set.of("create_submarine:oxygene_diffuser", "create_submarine:ballast_tank",
            "create_submarine:submarine_propeller", "create_submarine:water_thruster", "create_high_seas:boat_engine", "create_high_seas:rudder",
            "aeronauticswinds:keel", "aeronauticswinds:rudder");
    private static final TagKey<Block> SHIP_SAILS = TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath("create_high_seas", "sails"));
    /** Left out of a test: they reach into other worlds, or keep chunks loaded there. */
    private static final Set<String> LEFT_OUT = Set.of("cnbridge", "create_power_loader", "create_mobile_packages");

    final CompoundTag structure;
    final Vec3i size;
    final boolean afloat;
    /** The ids of the blocks in it, to choose fuel by. */
    final Set<String> blocks = new TreeSet<>();

    TrialBuild(CompoundTag structure) {
        this.structure = structure;
        ListTag s = structure.getList("size", Tag.TAG_INT), palette = structure.getList("palette", Tag.TAG_COMPOUND);
        size = new Vec3i(s.getInt(0), s.getInt(1), s.getInt(2));
        boolean water = false, burner = false;
        for (int i = 0; i < palette.size(); i++) {
            String id = palette.getCompound(i).getString("Name");
            blocks.add(id);
            water |= AFLOAT.contains(id) || id.endsWith(":hull_controller")
                    || BuiltInRegistries.BLOCK.getOptional(ResourceLocation.tryParse(id)).map(b -> b.defaultBlockState().is(SHIP_SAILS)).orElse(false);
            burner |= id.equals("aeronautics:adjustable_burner") || id.equals("offroad:wheel_mount");
        }
        // An airship dressed as a galleon still flies, and a car with a boat's engine still drives.
        afloat = water && !burner;
    }

    /** The build's lowest corner when its middle stands on a test ground's middle. */
    BlockPos corner(int middleX, int middleZ) {
        return new BlockPos(middleX - size.getX() / 2, afloat ? TrialMap.WATER + 1 : TrialMap.GROUND + 1, middleZ - size.getZ() / 2);
    }

    /** Every chunk the build, its dock and the player's first steps need. */
    List<ChunkPos> chunks(int middleX, int middleZ) {
        List<ChunkPos> out = new ArrayList<>();
        int rx = size.getX() / 2 + 20, rz = size.getZ() / 2 + 20;
        for (int x = middleX - rx >> 4; x <= middleX + rx >> 4; x++)
            for (int z = middleZ - rz >> 4; z <= middleZ + rz >> 4; z++) out.add(new ChunkPos(x, z));
        return out;
    }

    /** How far from the middle, to the east, the player stands: on the dock, or far enough back to see the whole build. */
    int standOff() {
        return size.getX() / 2 + (afloat ? 5 : Math.clamp(Math.max(size.getY(), size.getZ()) * 2 / 3, 6, 16));
    }

    void place(ServerLevel level, int middleX, int middleZ) {
        if (afloat) dock(level, middleX, middleZ);
        BlockPos corner = corner(middleX, middleZ);
        SchematicLevel plan = new SchematicLevel(corner, level);
        StructureTemplate template = new StructureTemplate();
        HolderGetter<Block> lookup = level.holderLookup(Registries.BLOCK);
        template.load(lookup, structure);
        template.placeInWorld(plan, corner, corner, new StructurePlaceSettings(), plan.getRandom(), 2);
        // Create's own order: bottom to top, what hangs on other blocks last, then the glue.
        List<BlockPos> first = new ArrayList<>(), last = new ArrayList<>();
        for (int y = 0; y < size.getY(); y++)
            for (int z = 0; z < size.getZ(); z++)
                for (int x = 0; x < size.getX(); x++) {
                    BlockPos pos = corner.offset(x, y, z);
                    BlockState state = plan.getBlockState(pos);
                    if (state.isAir() || comesWithAnother(state)
                            || LEFT_OUT.contains(BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace())) continue;
                    (SchematicPrinter.shouldDeferBlock(state) ? last : first).add(pos);
                }
        first.addAll(last);
        int failed = 0;
        for (BlockPos pos : first) {
            try {
                BlockState state = BlockHelper.setZeroAge(plan.getBlockState(pos));
                CompoundTag data = BlockHelper.prepareBlockEntityData(level, state, plan.getBlockEntity(pos));
                BlockHelper.placeSchematicBlock(level, state, pos, null, data);
            } catch (RuntimeException | LinkageError e) {
                if (failed++ == 0) LOG.warn("A block of a build under test couldn't be placed at {}", pos, e);
            }
        }
        for (Entity entity : plan.getEntityList()) level.addFreshEntity(entity);
        LOG.info("Set up a test build of {} blocks and {} glue boxes{} at {} in {}", first.size(), plan.getEntityList().size(),
                failed == 0 ? "" : " (" + failed + " blocks failed)", corner.toShortString(), level.dimension().location());
    }

    /** What the cannon never prints by itself, because placing the block it belongs to makes it: a door's top, a bed's head. */
    private static boolean comesWithAnother(BlockState state) {
        return state.is(Blocks.STRUCTURE_VOID) || state.getBlock() instanceof PistonHeadBlock
                || state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF) && state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER
                || state.hasProperty(BlockStateProperties.BED_PART) && state.getValue(BlockStateProperties.BED_PART) == BedPart.HEAD;
    }

    /** A wooden dock along the build's east side, its planks one step above the water. */
    private void dock(ServerLevel level, int middleX, int middleZ) {
        BlockState planks = Blocks.SPRUCE_PLANKS.defaultBlockState(), edge = Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState(),
                post = Blocks.SPRUCE_LOG.defaultBlockState(), rail = Blocks.SPRUCE_FENCE.defaultBlockState(), lamp = Blocks.LANTERN.defaultBlockState();
        int x0 = middleX + size.getX() / 2 + 2, half = Math.max(10, size.getZ() / 2 + 4), y = TrialMap.WATER + 1;
        for (int x = 0; x < 9; x++)
            for (int z = -half; z <= half; z++) {
                boolean rim = x == 0 || x == 8 || Math.abs(z) == half;
                level.setBlock(new BlockPos(x0 + x, y, middleZ + z), rim ? edge : planks, 18);
                if ((x == 0 || x == 8) && Math.floorMod(z + half, 8) == 0)
                    for (int down = 1; down <= 6; down++) level.setBlock(new BlockPos(x0 + x, y - down, middleZ + z), post, 18);
                if (x == 8 && Math.floorMod(z + half, 8) == 0) {
                    level.setBlock(new BlockPos(x0 + x, y + 1, middleZ + z), rail, 18);
                    level.setBlock(new BlockPos(x0 + x, y + 2, middleZ + z), lamp, 18);
                }
            }
    }
}
