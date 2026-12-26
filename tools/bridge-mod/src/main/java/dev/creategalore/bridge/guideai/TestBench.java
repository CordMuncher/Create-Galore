package dev.creategalore.bridge.guideai;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.simibubi.create.content.kinetics.base.IRotate;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.kinetics.belt.BeltBlockEntity;
import com.simibubi.create.content.kinetics.belt.BeltHelper;
import com.simibubi.create.content.kinetics.belt.transport.TransportedItemStack;
import dev.creategalore.bridge.mixin.LevelDataAccessor;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Consumer;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.storage.DerivedLevelData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.items.IItemHandler;

/**
 * Builds a machine for real and runs it: the model goes up in an empty dimension of its own (create_galore_bridge:workshop),
 * test items go in, the dimension runs minutes ahead in a second or two, and the report says what came out where. Nothing
 * here copies a rule of Create's: the machine either did its job or it didn't. One machine at a time; the rest queue.
 *
 * <p>The dimension has its own clock, so running it ahead doesn't move the world's time, and it holds nothing between runs.
 */
final class TestBench {
    static final ResourceKey<Level> WORKSHOP = ResourceKey.create(Registries.DIMENSION,
            ResourceLocation.fromNamespaceAndPath("create_galore_bridge", "workshop"));
    /** Where a model's cell 0,0,0 goes: a stone floor right under it. */
    private static final BlockPos AT = new BlockPos(64, 65, 64);
    private static final int MARGIN = 6;

    /** One machine to run. Positions are model cells. */
    record Job(CompoundTag structure, int[] size, JsonObject test, long budgetNanos, Consumer<JsonObject> done) {
    }

    private static final class Clock extends DerivedLevelData {
        long time;

        Clock(MinecraftServer server) {
            super(server.getWorldData(), server.getWorldData().overworldData());
        }

        @Override
        public long getGameTime() {
            return time;
        }

        @Override
        public long getDayTime() {
            return 6000;
        }

        @Override
        public boolean isRaining() {
            return false;
        }

        @Override
        public boolean isThundering() {
            return false;
        }
    }

    private static Clock clock;
    private static final Deque<Job> QUEUE = new ArrayDeque<>();
    private static Run run;

    private static final class Run {
        final Job job;
        int phase, wait;
        long from, until;
        Map<BlockPos, BlockState> placed = new LinkedHashMap<>();
        /** Per store: contents at the last sample, and the times (ticks) its contents first and last changed. */
        final Map<BlockPos, Map<String, Integer>> stores = new LinkedHashMap<>();
        final Map<BlockPos, long[]> changed = new HashMap<>();
        final List<JsonObject> feed = new ArrayList<>();
        final Map<String, Integer> fed = new TreeMap<>();
        final List<String> trouble = new ArrayList<>();
        long lastChange, sampled = -1;
        boolean overstressed;
        long nanos;
        /** Smog in and around the machine: the most at once, and how it went, every ten seconds. */
        int gasMost;
        final JsonArray gas = new JsonArray(), blasts = new JsonArray();

        Run(Job job) {
            this.job = job;
        }
    }

    private TestBench() {
    }

    static void submit(Job job) {
        QUEUE.add(job);
    }

    static boolean busy() {
        return run != null || !QUEUE.isEmpty();
    }

    /** The workshop's own clock goes on by one with each of its ticks, natural or run ahead. */
    static void onLevelTick(LevelTickEvent.Pre event) {
        if (!(event.getLevel() instanceof ServerLevel level) || level.dimension() != WORKSHOP) return;
        clock(level).time++;
    }

    private static Clock clock(ServerLevel level) {
        if (clock == null || level.getLevelData() != clock) {
            clock = new Clock(level.getServer());
            clock.time = level.getServer().overworld().getGameTime();
            ((LevelDataAccessor) level).createGalore$setLevelData(clock);
        }
        return clock;
    }

    /** Server thread, once per server tick: moves the machine on the bench along. */
    static void tick(MinecraftServer server) {
        if (run == null) {
            Job next = QUEUE.poll();
            if (next == null) return;
            run = new Run(next);
        }
        ServerLevel level = server.getLevel(WORKSHOP);
        Run r = run;
        try {
            if (level == null) throw new IllegalStateException("the workshop dimension isn't there");
            step(level, r);
        } catch (RuntimeException | LinkageError | CommandSyntaxException e) {
            Casebook.log("Test bench stopped", e);
            JsonObject o = new JsonObject();
            o.addProperty("error", e.toString());
            run = null;
            try {
                if (level != null) clear(level, r);
            } catch (RuntimeException ignored) {
                // The next run clears its own space first.
            }
            r.job.done().accept(o);
        }
    }

    private static void step(ServerLevel level, Run r) throws CommandSyntaxException {
        clock(level);
        switch (r.phase) {
            case 0 -> {
                chunks(level, r, true);
                clear(level, r);
                r.phase = 1;
            }
            case 1 -> {
                BlockPos far = AT.offset(r.job.size()[0] + MARGIN, 0, r.job.size()[2] + MARGIN);
                if (level.isPositionEntityTicking(AT) && level.isPositionEntityTicking(far)) {
                    clearTicks(level, r); // a chunk brings its saved ticks along only once it has loaded
                    place(level, r);
                    if (r.job.test().has("edge")) edge(level, r);
                    r.from = clock.time;
                    r.lastChange = r.from;
                    r.until = r.from + Math.round(20 * (r.job.test().has("seconds") ? r.job.test().get("seconds").getAsDouble() : 60));
                    r.phase = 2;
                } else if (r.wait++ > 400) throw new IllegalStateException("the workshop's chunks didn't load");
            }
            case 2 -> {
                // Out at the edge the clock starts once the chunks have stepped down.
                if (r.job.test().has("edge") && r.sampled < 0 && level.isPositionEntityTicking(AT) && r.wait++ < 600) {
                    r.until += clock.time - r.from;
                    r.from = clock.time;
                    r.lastChange = r.from;
                    return;
                }
                long start = System.nanoTime();
                boolean idleStop = r.job.test().has("until_idle") && r.job.test().get("until_idle").getAsBoolean();
                while (clock.time < r.until && System.nanoTime() - start < r.job.budgetNanos()) {
                    feed(level, r);
                    EventHooks.fireLevelTickPre(level, () -> true);
                    level.tick(() -> true);
                    if (r.job.test().has("random_ticks")) randomTicks(level, r, r.job.test().get("random_ticks").getAsInt());
                    EventHooks.fireLevelTickPost(level, () -> true);
                    if (clock.time - r.sampled >= 20) sample(level, r);
                    if (idleStop && r.feed.isEmpty() && clock.time - r.lastChange > 1200) break;
                }
                r.nanos += System.nanoTime() - start;
                if (clock.time >= r.until || idleStop && r.feed.isEmpty() && clock.time - r.lastChange > 1200) r.phase = 3;
            }
            default -> {
                sample(level, r);
                if (r.job.test().has("edge")) r.trouble.add("at the edge: scheduled ticks " + (level.isPositionEntityTicking(AT) ? "still ran" : "stood still")
                        + ", block entities " + (level.shouldTickBlocksAt(AT) ? "ran" : "stood still"));
                JsonObject out = inspect(level, r);
                run = null;
                clear(level, r);
                if (QUEUE.isEmpty()) chunks(level, r, false);
                r.job.done().accept(out);
            }
        }
    }

    private static void chunks(ServerLevel level, Run r, boolean on) {
        ChunkPos a = new ChunkPos(AT.offset(-MARGIN - 16, 0, -MARGIN - 16)),
                b = new ChunkPos(AT.offset(r.job.size()[0] + MARGIN + 16, 0, r.job.size()[2] + MARGIN + 16));
        for (int x = a.x; x <= b.x; x++) for (int z = a.z; z <= b.z; z++) level.setChunkForced(x, z, on);
    }

    /**
     * Leaves the machine in the ring just outside the ticking distance, where its belts and fans still run but nothing
     * that waits on a scheduled tick does (what happens to a machine whose player walks a way off).
     */
    private static void edge(ServerLevel level, Run r) {
        chunks(level, r, false);
        ChunkPos a = new ChunkPos(AT), b = new ChunkPos(AT.offset(r.job.size()[0], 0, 0));
        for (int x = a.x; x <= b.x; x++) level.setChunkForced(x, a.z - 1, true);
    }

    /** Random ticks (crops growing, smog rising), which a level gives only around players. */
    private static void randomTicks(ServerLevel level, Run r, int speed) {
        ChunkPos a = new ChunkPos(AT.offset(-MARGIN, 0, -MARGIN)), b = new ChunkPos(AT.offset(r.job.size()[0] + MARGIN, 0, r.job.size()[2] + MARGIN));
        for (int x = a.x; x <= b.x; x++) for (int z = a.z; z <= b.z; z++) level.tickChunk(level.getChunk(x, z), speed);
    }

    /** A blast on the bench: where and when, so a report can say what blew up. */
    static void onBlast(net.neoforged.neoforge.event.level.ExplosionEvent.Detonate event) {
        if (run == null || event.getLevel().dimension() != WORKSHOP || clock == null) return;
        BlockPos at = BlockPos.containing(event.getExplosion().center()).subtract(AT);
        run.blasts.add(trim((clock.time - run.from) / 20f) + "s at " + xyz(at) + ", " + event.getAffectedBlocks().size() + " blocks");
    }

    private static Iterable<BlockPos> space(Run r) {
        return BlockPos.betweenClosed(AT.offset(-MARGIN, -1, -MARGIN),
                AT.offset(r.job.size()[0] + MARGIN, r.job.size()[1] + MARGIN, r.job.size()[2] + MARGIN));
    }

    private static AABB area(Run r) {
        return new AABB(Vec3.atLowerCornerOf(AT.offset(-MARGIN - 24, -40, -MARGIN - 24)),
                Vec3.atLowerCornerOf(AT.offset(r.job.size()[0] + MARGIN + 24, r.job.size()[1] + 48, r.job.size()[2] + MARGIN + 24)));
    }

    /** Ticks still waiting from the last machine would hold up the same blocks of the next one. */
    private static void clearTicks(ServerLevel level, Run r) {
        net.minecraft.world.level.levelgen.structure.BoundingBox all = net.minecraft.world.level.levelgen.structure.BoundingBox.fromCorners(
                AT.offset(-MARGIN - 16, -60, -MARGIN - 16), AT.offset(r.job.size()[0] + MARGIN + 16, 180, r.job.size()[2] + MARGIN + 16));
        level.getBlockTicks().clearArea(all);
        level.getFluidTicks().clearArea(all);
    }

    private static void clear(ServerLevel level, Run r) {
        clearTicks(level, r);
        for (Entity e : level.getEntities((Entity) null, area(r), e -> true)) if (!(e instanceof ServerPlayer)) e.discard();
        for (BlockPos p : space(r)) {
            BlockState to = p.getY() == AT.getY() - 1 ? Blocks.SMOOTH_STONE.defaultBlockState() : Blocks.AIR.defaultBlockState();
            if (level.getBlockState(p) == to) continue;
            level.removeBlockEntity(p);
            level.setBlock(p, to, 2 | 16 | 32);
        }
        for (Entity e : level.getEntities((Entity) null, area(r), e -> e instanceof ItemEntity)) e.discard();
    }

    private static void place(ServerLevel level, Run r) throws CommandSyntaxException {
        StructureTemplate t = new StructureTemplate();
        t.load(level.holderLookup(Registries.BLOCK), r.job.structure());
        t.placeInWorld(level, AT, AT, new StructurePlaceSettings(), level.random, 2);
        for (JsonElement e : Casebook.array(r.job.test(), "blocks")) {
            JsonObject o = e.getAsJsonObject();
            level.setBlock(cell(o), BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(), o.get("block").getAsString(), true)
                    .blockState(), 3);
        }
        // Fires and engines run as if just stoked; the report is about the machine, not the fuel.
        for (BlockPos p : space(r)) {
            BlockEntity be = level.getBlockEntity(p);
            if (be == null) continue;
            String id = Casebook.id(be.getBlockState());
            if (id.endsWith("portable_engine")) merge(level, be, "{BurnTime:2000000}");
            else if (id.equals("create:blaze_burner")) merge(level, be, be.getBlockState().toString().contains("seething")
                    ? "{fuelLevel:2,burnTimeRemaining:2000000,isCreative:0b}" : "{fuelLevel:1,burnTimeRemaining:2000000,isCreative:0b}");
        }
        for (JsonElement e : Casebook.array(r.job.test(), "settings")) {
            JsonObject o = e.getAsJsonObject();
            BlockEntity be = level.getBlockEntity(cell(o));
            if (be == null) r.trouble.add("no block with settings at " + xyz(cell(o)));
            else merge(level, be, o.get("nbt").getAsString());
        }
        for (JsonElement e : Casebook.array(r.job.test(), "feed")) r.feed.add(e.getAsJsonObject().deepCopy());
        for (BlockPos p : space(r)) {
            BlockState s = level.getBlockState(p);
            if (!s.isAir() && p.getY() >= AT.getY()) r.placed.put(p.immutable(), s);
        }
        ServerPlayer hand = net.neoforged.neoforge.common.util.FakePlayerFactory.getMinecraft(level);
        for (JsonElement e : Casebook.array(r.job.test(), "press")) {
            JsonArray a = e.getAsJsonArray();
            BlockPos p = AT.offset(a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt());
            hand.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            level.getBlockState(p).useWithoutItem(level, hand, new BlockHitResult(Vec3.atCenterOf(p), Direction.UP, p, false));
        }
    }

    private static void merge(ServerLevel level, BlockEntity be, String snbt) throws CommandSyntaxException {
        CompoundTag tag = be.saveWithoutMetadata(level.registryAccess());
        tag.merge(TagParser.parseTag(snbt));
        be.loadWithComponents(tag, level.registryAccess());
        be.setChanged();
        BlockState s = level.getBlockState(be.getBlockPos());
        level.sendBlockUpdated(be.getBlockPos(), s, s, 3);
    }

    /** Puts in what is due: {x, y, z, item, count, at (seconds), every (seconds), times}. */
    private static void feed(ServerLevel level, Run r) {
        for (int i = 0; i < r.feed.size(); i++) {
            JsonObject o = r.feed.get(i);
            double at = o.has("at") ? o.get("at").getAsDouble() : 1;
            if (clock.time - r.from < at * 20) continue;
            ItemStack stack = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(o.get("item").getAsString())));
            int count = o.has("count") ? o.get("count").getAsInt() : 1, left = count;
            BlockPos p = cell(o);
            while (left > 0) {
                ItemStack one = stack.copyWithCount(Math.min(left, stack.getMaxStackSize()));
                left -= one.getCount();
                IItemHandler into = store(level, p);
                if (into != null && !(level.getBlockEntity(p) instanceof BeltBlockEntity))
                    for (int s = 0; s < into.getSlots() && !one.isEmpty(); s++) one = into.insertItem(s, one, false);
                if (!one.isEmpty()) {
                    ItemEntity drop = new ItemEntity(level, p.getX() + 0.5, p.getY() + 0.9, p.getZ() + 0.5, one, 0, 0, 0);
                    level.addFreshEntity(drop);
                }
            }
            r.fed.merge(Casebook.itemId(stack), count, Integer::sum);
            int times = o.has("times") ? o.get("times").getAsInt() : 1;
            if (o.has("every") && times > 1) {
                o.addProperty("at", at + o.get("every").getAsDouble());
                o.addProperty("times", times - 1);
            } else r.feed.remove(i--);
        }
    }

    /** What holds items at {@code p}: a chest's own half, or the block's item capability from any side. */
    private static IItemHandler store(ServerLevel level, BlockPos p) {
        BlockEntity be = level.getBlockEntity(p);
        if (be == null) return null;
        if (be instanceof Container c) return new net.neoforged.neoforge.items.wrapper.InvWrapper(c);
        IItemHandler h = Capabilities.ItemHandler.BLOCK.getCapability(level, p, be.getBlockState(), be, null);
        for (Direction d : Direction.values()) if (h == null) h = Capabilities.ItemHandler.BLOCK.getCapability(level, p, be.getBlockState(), be, d);
        return h;
    }

    private static Map<String, Integer> contents(ServerLevel level, BlockPos p, BlockEntity be) {
        Map<String, Integer> out = new TreeMap<>();
        if (be instanceof BeltBlockEntity belt) {
            if (belt.isController() && belt.getInventory() != null)
                for (TransportedItemStack t : belt.getInventory().getTransportedItems()) out.merge(Casebook.itemId(t.stack), t.stack.getCount(), Integer::sum);
            return out;
        }
        IItemHandler h = store(level, p);
        if (h != null) for (int s = 0; s < h.getSlots(); s++) {
            ItemStack st = h.getStackInSlot(s);
            if (!st.isEmpty()) out.merge(Casebook.itemId(st), st.getCount(), Integer::sum);
        }
        // Held in a machine's hand: an arm's claw, a deployer's grip.
        CompoundTag tag = be.saveWithoutMetadata(level.registryAccess());
        for (String key : new String[] {"HeldItem", "HeldStack"}) {
            if (h != null || !tag.contains(key, 10)) continue;
            ItemStack st = ItemStack.parseOptional(level.registryAccess(), tag.getCompound(key));
            if (!st.isEmpty()) out.merge(Casebook.itemId(st), st.getCount(), Integer::sum);
        }
        return out;
    }

    private static void sample(ServerLevel level, Run r) {
        r.sampled = clock.time;
        Set<BlockPos> multi = new HashSet<>();
        int gas = 0;
        for (BlockPos q : space(r)) {
            BlockState g = level.getBlockState(q);
            if (g.getBlock() instanceof com.endertech.minecraft.mods.adpother.blocks.Pollutant<?> smog) gas += smog.getCarriedPollutionAmount(g);
            BlockEntity be = level.getBlockEntity(q);
            if (be == null) continue;
            BlockPos p = q.immutable();
            if (be instanceof KineticBlockEntity k && k.isOverStressed()) r.overstressed = true;
            if (be instanceof com.simibubi.create.foundation.blockEntity.IMultiBlockEntityContainer m) {
                p = m.getController() == null ? p : m.getController();
                if (!multi.add(p)) continue;
                be = level.getBlockEntity(p);
                if (be == null) continue;
            }
            Map<String, Integer> now = contents(level, p, be), had = r.stores.getOrDefault(p, Map.of());
            if (now.equals(had)) continue;
            r.stores.put(p, now);
            long[] at = r.changed.computeIfAbsent(p, k -> new long[] {clock.time, 0});
            at[1] = clock.time;
            r.lastChange = clock.time;
        }
        r.gasMost = Math.max(r.gasMost, gas);
        if ((clock.time - r.from) / 200 >= r.gas.size()) r.gas.add(gas);
    }

    private static JsonObject inspect(ServerLevel level, Run r) {
        JsonObject out = new JsonObject();
        out.addProperty("seconds", (clock.time - r.from) / 20.0);
        out.addProperty("ms", r.nanos / 1_000_000);
        out.add("fed", json(r.fed));
        JsonArray stores = new JsonArray(), belts = new JsonArray(), floor = new JsonArray(), gone = new JsonArray(), still = new JsonArray();
        Map<String, Integer> total = new TreeMap<>();
        r.stores.forEach((p, has) -> {
            has.forEach((k, v) -> total.merge(k, v, Integer::sum));
            BlockEntity be = level.getBlockEntity(p);
            JsonObject o = new JsonObject();
            o.addProperty("at", xyz(p.subtract(AT)));
            o.addProperty("block", Casebook.id(level.getBlockState(p)));
            long[] at = r.changed.get(p);
            o.addProperty("first", (at[0] - r.from) / 20.0);
            o.addProperty("last", (at[1] - r.from) / 20.0);
            o.add("items", json(has));
            if (be instanceof BeltBlockEntity belt) {
                if (has.isEmpty()) return;
                JsonArray on = new JsonArray();
                if (belt.getInventory() != null) for (TransportedItemStack t : belt.getInventory().getTransportedItems()) {
                    if (on.size() >= 6) break;
                    BlockPos seg = BeltHelper.getPositionForOffset(belt, (int) Math.floor(t.beltPosition));
                    on.add(t.stack.getCount() + "x " + Casebook.itemId(t.stack) + " over " + xyz(seg.subtract(AT)));
                }
                o.add("where", on);
                belts.add(o);
            } else stores.add(o);
        });
        for (Entity e : level.getEntities((Entity) null, area(r), e -> e instanceof ItemEntity)) {
            ItemStack st = ((ItemEntity) e).getItem();
            total.merge(Casebook.itemId(st), st.getCount(), Integer::sum);
            floor.add(st.getCount() + "x " + Casebook.itemId(st) + " at " + String.format(Locale.ROOT, "%.1f,%.1f,%.1f", e.getX() - AT.getX(),
                    e.getY() - AT.getY(), e.getZ() - AT.getZ()));
        }
        JsonArray others = new JsonArray();
        for (Entity e : level.getEntities((Entity) null, area(r), e -> !(e instanceof ItemEntity) && !(e instanceof ServerPlayer)))
            others.add(BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()) + " at " + xyz(e.blockPosition().subtract(AT)));
        r.placed.forEach((p, s) -> {
            BlockState now = level.getBlockState(p);
            if (now.getBlock() != s.getBlock() && !s.getFluidState().isSource() && !s.liquid())
                gone.add(Casebook.id(s) + " at " + xyz(p.subtract(AT)) + " is now " + Casebook.id(now));
        });
        JsonArray speeds = new JsonArray();
        Map<Object, float[]> nets = new LinkedHashMap<>();
        for (BlockPos q : space(r)) {
            if (!(level.getBlockEntity(q) instanceof KineticBlockEntity k)) continue;
            BlockState s = k.getBlockState();
            String at = Casebook.id(s) + " " + xyz(q.subtract(AT));
            if (k.getSpeed() == 0) {
                if (s.getBlock() instanceof IRotate) still.add(at);
            } else if (!at.contains("shaft") && !at.contains("cogwheel") && (!(k instanceof BeltBlockEntity b) || b.isController())) {
                String dir = k instanceof BeltBlockEntity b ? " moving " + b.getMovementFacing().getName() : "";
                speeds.add(at + " " + trim(k.getSpeed()) + dir);
            }
            if (k.hasNetwork()) nets.computeIfAbsent(k.network, n -> new float[] {k.getOrCreateNetwork().calculateStress(), k.getOrCreateNetwork().calculateCapacity()});
        }
        JsonArray stress = new JsonArray();
        nets.values().forEach(v -> stress.add(trim(v[0]) + " of " + trim(v[1]) + " su"));
        out.add("stores", stores);
        out.add("belts", belts);
        out.add("floor", floor);
        out.add("total", json(total));
        out.add("gone", gone);
        out.add("still", still);
        out.add("speeds", speeds);
        out.add("stress", stress);
        out.addProperty("overstressed", r.overstressed);
        if (!others.isEmpty()) out.add("entities", others);
        if (r.gasMost > 0) {
            out.addProperty("gas_most", r.gasMost);
            out.add("gas", r.gas);
        }
        if (!r.blasts.isEmpty()) out.add("blasts", r.blasts);
        if (!r.trouble.isEmpty()) {
            JsonArray t = new JsonArray();
            r.trouble.forEach(t::add);
            out.add("trouble", t);
        }
        return out;
    }

    private static JsonObject json(Map<String, Integer> m) {
        JsonObject o = new JsonObject();
        m.forEach(o::addProperty);
        return o;
    }

    private static BlockPos cell(JsonObject o) {
        return AT.offset(o.get("x").getAsInt(), o.get("y").getAsInt(), o.get("z").getAsInt());
    }

    private static String xyz(BlockPos p) {
        return p.getX() + "," + p.getY() + "," + p.getZ();
    }

    private static String trim(float v) {
        return v == Math.rint(v) ? String.valueOf((long) v) : String.format(Locale.ROOT, "%.1f", v);
    }
}
