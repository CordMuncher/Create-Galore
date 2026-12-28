package dev.creategalore.bridge.trial;

import com.mojang.logging.LogUtils;
import com.simibubi.create.content.schematics.SchematicPrinter;
import com.simibubi.create.foundation.utility.BlockHelper;
import dev.creategalore.bridge.guideai.Boarding;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import net.createmod.catnip.levelWrappers.SchematicLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
    static final Set<String> LEFT_OUT = Set.of("cnbridge", "create_power_loader", "create_mobile_packages");

    final CompoundTag structure;
    final Vec3i size;
    final boolean afloat;
    /** Empty layers under it: it stands on its lowest block, not on them. */
    private final int empty;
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
        int lowest = Integer.MAX_VALUE;
        for (Tag t : structure.getList("blocks", Tag.TAG_COMPOUND)) {
            CompoundTag b = (CompoundTag) t;
            String id = palette.getCompound(b.getInt("state")).getString("Name");
            if (!id.equals("minecraft:air") && !id.equals("minecraft:structure_void")) lowest = Math.min(lowest, b.getList("pos", Tag.TAG_INT).getInt(1));
        }
        empty = lowest == Integer.MAX_VALUE ? 0 : lowest;
        // An airship dressed as a galleon still flies, and a car with a boat's engine still drives.
        afloat = water && !burner;
    }

    /** The build's lowest corner when its middle stands on a test ground's middle. */
    BlockPos corner(int middleX, int middleZ) {
        return new BlockPos(middleX - size.getX() / 2, (afloat ? TrialMap.WATER + 1 : TrialMap.GROUND + 1) - empty, middleZ - size.getZ() / 2);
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

    /** How a player gets into it as printed, known once it is placed. */
    Boarding.Way way;
    /** The staircase and bridge up to that way in, and a few blocks of the build that leave when it is assembled. */
    private final List<BlockPos> gangway = new ArrayList<>(), printed = new ArrayList<>();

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
        Map<BlockPos, BlockState> cells = new HashMap<>();
        for (BlockPos pos : BlockPos.betweenClosed(corner, corner.offset(size))) {
            BlockState state = plan.getBlockState(pos);
            if (!state.isAir() && !state.is(Blocks.STRUCTURE_VOID)) cells.put(pos.immutable(), state);
        }
        try {
            way = Boarding.of(cells, afloat);
            gangway.clear();
            printed.clear();
            for (int i = 0; i < 5; i++) if (!first.isEmpty()) printed.add(first.get(i * (first.size() - 1) / 4));
            if (!way.reachable() && way.entry() != null) gangway(level, cells, way.entry(), middleX, middleZ);
            if (way.entry() != null) openHatch(level, cells, way.entry());
            if (!way.reachable() && way.entry() == null) LOG.info("Found no way into this test build from the ground");
        } catch (RuntimeException e) {
            LOG.warn("Couldn't work out how a player gets into a test build", e);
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

    /** An iron trapdoor doesn't open by hand, so the ones by the way in start open. A Lever, which the kit has, shuts them. */
    private void openHatch(ServerLevel level, Map<BlockPos, BlockState> cells, BlockPos entry) {
        for (BlockPos p : BlockPos.betweenClosed(entry.offset(-3, -1, -3), entry.offset(3, 1, 3))) {
            BlockState state = cells.get(p);
            if (state != null && state.is(Blocks.IRON_TRAPDOOR) && !state.getValue(BlockStateProperties.OPEN))
                level.setBlock(p.immutable(), level.getBlockState(p).setValue(BlockStateProperties.OPEN, true), 18);
        }
    }

    /** A staircase beside where the player stands, and a bridge from its top to the way in. Nothing of it touches the glue. */
    private void gangway(ServerLevel level, Map<BlockPos, BlockState> cells, BlockPos entry, int middleX, int middleZ) {
        BlockState planks = Blocks.SPRUCE_PLANKS.defaultBlockState(), post = Blocks.SPRUCE_FENCE.defaultBlockState();
        int ground = afloat ? TrialMap.WATER + 2 : TrialMap.GROUND + 1, floor = entry.getY() - 1, rise = entry.getY() - ground;
        int stairs = middleX + standOff() - 2, z0 = entry.getZ();
        // The stairs run down toward the build's middle, so they stay on the dock.
        int down = z0 >= middleZ ? -1 : 1;
        Direction up = down < 0 ? Direction.SOUTH : Direction.NORTH;
        for (int x = entry.getX() + 1; x <= stairs + 1; x++)
            for (int side = 0; side < 2; side++) {
                BlockPos p = new BlockPos(x, floor, z0 + side * -down);
                if (!cells.containsKey(p)) put(level, p, planks);
            }
        for (int x = stairs; x <= stairs + 1; x++) {
            // The top step is let into the bridge, so nobody has to jump.
            for (int i = 0; i < rise; i++) {
                BlockPos p = new BlockPos(x, floor - i, z0 + down * i);
                put(level, p, Blocks.SPRUCE_STAIRS.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, up));
                if (floor - i > ground) put(level, p.below(), planks);
            }
            for (int y = ground; y < floor; y++) put(level, new BlockPos(x, y, z0 - down), post);
            // A rail at the far end, for whoever runs up and doesn't stop in time.
            put(level, new BlockPos(x, floor, z0 - 2 * down), planks);
            put(level, new BlockPos(x, floor + 1, z0 - 2 * down), post);
        }
    }

    private void put(ServerLevel level, BlockPos pos, BlockState state) {
        level.setBlock(pos, state, 18);
        gangway.add(pos);
    }

    boolean ownsGangway(BlockPos pos) {
        return gangway.contains(pos);
    }

    /** Takes the staircase away once the build has been assembled and left its place, so it can't get caught on it. */
    void clearGangway(ServerLevel level) {
        if (gangway.isEmpty() || printed.stream().anyMatch(p -> !level.isLoaded(p) || !level.getBlockState(p).isAir() && !level.getBlockState(p).liquid())) return;
        for (BlockPos p : gangway) level.setBlock(p, Blocks.AIR.defaultBlockState(), 18);
        gangway.clear();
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
                // Every eight blocks a ladder let into the edge, from under water up to the planks: the way back out of the sea.
                if ((x == 0 || x == 8) && Math.abs(z) < half && Math.floorMod(z + half, 8) == 4) {
                    Direction out = x == 0 ? Direction.WEST : Direction.EAST;
                    for (int down = 0; down <= 3; down++) {
                        if (down > 0) level.setBlock(new BlockPos(x0 + x - out.getStepX(), y - down, middleZ + z), post, 18);
                        level.setBlock(new BlockPos(x0 + x, y - down, middleZ + z), Blocks.LADDER.defaultBlockState()
                                .setValue(BlockStateProperties.HORIZONTAL_FACING, out).setValue(BlockStateProperties.WATERLOGGED, down > 0), 18);
                    }
                }
                if ((x == 0 || x == 8) && Math.floorMod(z + half, 8) == 0)
                    for (int down = 1; down <= 6; down++) level.setBlock(new BlockPos(x0 + x, y - down, middleZ + z), post, 18);
                if (x == 8 && Math.floorMod(z + half, 8) == 0) {
                    level.setBlock(new BlockPos(x0 + x, y + 1, middleZ + z), rail, 18);
                    level.setBlock(new BlockPos(x0 + x, y + 2, middleZ + z), lamp, 18);
                }
            }
    }
}
