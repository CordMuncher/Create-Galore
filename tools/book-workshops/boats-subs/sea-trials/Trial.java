import com.google.gson.*;
import com.maxenonyme.createsubmarine.submarine.block.entity.*;
import com.maxenonyme.createsubmarine.submarine.compartment.*;
import com.maxenonyme.highseas.BoatBuoyancySystem;
import com.maxenonyme.highseas.block.entity.BoatEngineBlockEntity;
import com.maxenonyme.highseas.sail.SailWindRegistry;
import com.maxenonyme.highseas.wind.WindManager;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.simulated_team.simulated.content.blocks.steering_wheel.SteeringWheelBlockEntity;
import dev.simulated_team.simulated.content.blocks.throttle_lever.ThrottleLeverBlockEntity;
import java.lang.reflect.Field;
import java.nio.file.*;
import java.util.*;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.structure.templatesystem.*;
import net.minecraft.world.phys.*;
import org.joml.*;

/**
 * A sea trial: /lab Trial SPEC.json places a model on open water, assembles it, works its controls and logs how it moves.
 * SPEC: {"nbt":file,"out":file,"draft":water height in model layers,"lane":n,"rot":0-3,"ticks":n,"log":n,"bow":"north",
 *  "watch":[{"pos":[x,y,z],"path":"a.b"}],"do":[{"t":tick,"until":tick,"op":...,"pos":[x,y,z],...}]}
 */
public class Trial {
    static final TicketType<ChunkPos> TICKET = TicketType.create("lab", Comparator.comparingLong(ChunkPos::toLong), 60);
    static final int SEA = 63;

    public static void run(CommandSourceStack src, String args) throws Exception {
        JsonObject s = JsonParser.parseString(Files.readString(Path.of(args.trim()))).getAsJsonObject();
        new Trial(src.getServer().overworld(), s).begin();
        src.sendSuccess(() -> Component.literal("trial started"), false);
    }

    final ServerLevel level; final JsonObject spec; final JsonArray log = new JsonArray(); final JsonObject out = new JsonObject();
    final int rot, draft, ticks, every; int t; BlockPos org; Vec3i size; ServerSubLevel ship; UUID id; BlockPos off; BlockPos min;
    final Map<BlockPos, BlockState> model = new HashMap<>();
    Set<UUID> before = new HashSet<>(); double lastYaw = Double.NaN; final List<int[]> forced = new ArrayList<>();
    int waited; double hx, hz; boolean freeSwim;

    Trial(ServerLevel level, JsonObject s) {
        this.level = level; spec = s; rot = i("rot", 0); draft = i("draft", 1); ticks = i("ticks", 400); every = i("log", 10);
    }
    int i(String k, int d) { return spec.has(k) ? spec.get(k).getAsInt() : d; }

    BlockPos m(BlockPos p) { return StructureTemplate.transform(p, Mirror.NONE, Rotation.values()[rot], BlockPos.ZERO); }

    void begin() {
        int lane = i("lane", 0);
        org = new BlockPos(40000 + 600 * (lane % 40), SEA - draft, 40000 + 1500 * (lane / 40));
        for (int d = -8; d <= 8; d++) for (int e = -8; e <= 8; e++) level.setChunkForced((org.getX() >> 4) + d, (org.getZ() >> 4) + e, true);
        cglab.Lab.TICKERS.add(this::ready);
    }

    /** Lets the forced chunks come up first. */
    boolean ready() {
        try {
            if (++waited < 20 || !level.isPositionEntityTicking(org)) { if (waited > 600) { fail("chunks never loaded"); return false; } return true; }
            place(); cglab.Lab.TICKERS.add(this::step);
        } catch (Throwable x) { x.printStackTrace(); fail(x.toString()); }
        return false;
    }

    void place() throws Exception {
        CompoundTag tag = NbtIo.readCompressed(Path.of(spec.get("nbt").getAsString()), NbtAccounter.unlimitedHeap());
        StructureTemplate tpl = new StructureTemplate(); tpl.load(BuiltInRegistries.BLOCK.asLookup(), tag); size = tpl.getSize();
        StructurePlaceSettings set = new StructurePlaceSettings().setRotation(Rotation.values()[rot]).setIgnoreEntities(true);
        
        BlockPos a = org.offset(m(BlockPos.ZERO)), b = org.offset(m(new BlockPos(size.getX() - 1, size.getY() - 1, size.getZ() - 1)));
        BlockPos lo = new BlockPos(java.lang.Math.min(a.getX(), b.getX()), a.getY(), java.lang.Math.min(a.getZ(), b.getZ())), hi = new BlockPos(java.lang.Math.max(a.getX(), b.getX()), b.getY(), java.lang.Math.max(a.getZ(), b.getZ()));
        for (BlockPos p : BlockPos.betweenClosed(lo.offset(-2, -2, -2), hi.offset(2, 1, 2))) level.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16);
        tpl.placeInWorld(level, org, org, set, RandomSource.create(1), 3);
        BlockPos mn = null;
        for (BlockPos p : BlockPos.betweenClosed(lo, hi)) {
            BlockState st = level.getBlockState(p); if (st.isAir()) continue;
            model.put(p.immutable(), st);
            mn = mn == null ? p.immutable() : new BlockPos(java.lang.Math.min(mn.getX(), p.getX()), java.lang.Math.min(mn.getY(), p.getY()), java.lang.Math.min(mn.getZ(), p.getZ()));
        }
        min = mn;
        var con = SubLevelContainer.getContainer(level);
        for (var x : con.getAllSubLevels()) before.add(x.getUniqueId());
        var srv = level.getServer();
        this.lo = lo; this.hi = hi;
        srv.getCommands().performPrefixedCommand(srv.createCommandSourceStack().withLevel(level).withPermission(4).withSuppressedOutput(),
            String.format("sable assemble area %d %d %d %d %d %d", lo.getX(), lo.getY(), lo.getZ(), hi.getX(), hi.getY(), hi.getZ()));
    }
    BlockPos lo, hi;

    boolean find() {
        double best = 1e9;
        for (var x : SubLevelContainer.getContainer(level).getAllSubLevels()) {
            if (x.isRemoved() || before.contains(x.getUniqueId()) || !(x instanceof ServerSubLevel ss)) continue;
            var p = x.logicalPose().position(); double d = java.lang.Math.abs(p.x() - org.getX()) + java.lang.Math.abs(p.z() - org.getZ());
            if (d < best && d < 80) { best = d; ship = ss; }
        }
        if (ship == null) return false;
        id = ship.getUniqueId();
        var bb = ship.getPlot().getBoundingBox();
        off = new BlockPos(bb.minX() - min.getX(), bb.minY() - min.getY(), bb.minZ() - min.getZ());
        // The sea closes over the place it was built in.
        for (BlockPos p : BlockPos.betweenClosed(lo.offset(-2, -2, -2), hi.offset(2, 1, 2)))
            if (p.getY() < SEA && level.getBlockState(p).isAir()) level.setBlock(p, Blocks.WATER.defaultBlockState(), 2 | 16);
        out.addProperty("mass", ship.getMassTracker().getMass());
        var c = ship.getMassTracker().getCenterOfMass();
        if (c != null) { BlockPos z = off; Vec3 v = unrot(new Vec3(c.x() - z.getX() - org.getX(), c.y() - z.getY() - org.getY(), c.z() - z.getZ() - org.getZ())); out.add("com", arr(v.x, v.y, v.z)); }
        return true;
    }
    Vec3 unrot(Vec3 v) { // inverse of the template rotation about the block at the origin
        double x = v.x - .5, z = v.z - .5; for (int k = 0; k < (4 - rot) % 4; k++) { double nx = -z, nz = x; x = nx; z = nz; } return new Vec3(x + .5, v.y, z + .5);
    }
    /** Model cell to its place in the ship's plot. */
    BlockPos plot(BlockPos p) { return org.offset(m(p)).offset(off); }
    Vector3d plotPoint(double x, double y, double z) {
        double a = x - .5, b = z - .5; for (int k = 0; k < rot; k++) { double na = -b, nb = a; a = na; b = nb; }
        return new Vector3d(a + .5 + org.getX() + off.getX(), y + org.getY() + off.getY(), b + .5 + org.getZ() + off.getZ());
    }

    boolean step() {
        try {
            if (ship == null) { if (find()) t = 0; else if (++waited > 700) { fail("it didn't assemble"); return false; } else return true; }
            if (ship.isRemoved()) { fail("the ship vanished at tick " + t); return false; }
            var p = ship.logicalPose().position();
            if (t % 20 == 0) {
                var v = ship.latestLinearVelocity;
                for (int k = 0; k <= 3; k++) { ChunkPos c = new ChunkPos(BlockPos.containing(p.x() + v.x * k, p.y(), p.z() + v.z * k)); level.getChunkSource().addRegionTicket(TICKET, c, 6, c); }
            }
            controls();
            for (var h : helm.entrySet()) if (level.getBlockEntity(h.getKey()) instanceof BoatEngineBlockEntity x) { set(x, "throttle", h.getValue()[0]); set(x, "steer", h.getValue()[1]); }
            if (t % every == 0) log.add(row());
            if (t == 60) out.add("lost", lost());
            if (++t > ticks) { finish(); return false; }
            return true;
        } catch (Throwable x) { x.printStackTrace(); fail(x.toString()); return false; }
    }

    JsonArray lost() {
        JsonArray a = new JsonArray();
        model.forEach((p, st) -> { BlockState now = level.getBlockState(p.offset(off)); if (now.getBlock() != st.getBlock()) { Vec3 c = unrot(Vec3.atCenterOf(p).subtract(Vec3.atLowerCornerOf(org))); a.add(BuiltInRegistries.BLOCK.getKey(st.getBlock()).getPath() + "@" + (int) java.lang.Math.floor(c.x) + "," + (int) c.y + "," + (int) java.lang.Math.floor(c.z) + "->" + BuiltInRegistries.BLOCK.getKey(now.getBlock()).getPath()); } });
        return a;
    }

    JsonObject row() {
        JsonObject r = new JsonObject(); var pose = ship.logicalPose(); var q = pose.orientation(); var p = pose.position();
        Vec3i bd = Direction.byName(spec.has("bow") ? spec.get("bow").getAsString() : "north").getNormal(); BlockPos b2 = m(new BlockPos(bd));
        Vector3d f = q.transform(new Vector3d(b2.getX(), 0, b2.getZ())), right = q.transform(new Vector3d(-b2.getZ(), 0, b2.getX()));
        double yaw = java.lang.Math.toDegrees(java.lang.Math.atan2(f.x, -f.z)); // 0 = north, 90 = east
        r.addProperty("t", t / 20.0);
        r.add("pos", arr(p.x() - org.getX(), p.y(), p.z() - org.getZ()));
        Vector3d mid = pose.transformPosition(plotPoint(size.getX() / 2.0, 0, size.getZ() / 2.0));
        r.addProperty("water", r2(SEA - .1 - mid.y)); // the sea surface in model layers, midships
        r.addProperty("pitch", r2(java.lang.Math.toDegrees(java.lang.Math.asin(f.y)))); r.addProperty("roll", r2(java.lang.Math.toDegrees(java.lang.Math.asin(right.y))));
        r.addProperty("yaw", r2(yaw));
        if (!Double.isNaN(lastYaw)) { double d = yaw - lastYaw; d -= 360 * java.lang.Math.round(d / 360); r.addProperty("turn", r2(d * 20 / every)); } lastYaw = yaw;
        var h = RigidBodyHandle.of(ship); Vector3dc v = h.getLinearVelocity(new Vector3d());
        double fl = java.lang.Math.hypot(f.x, f.z);
        r.addProperty("speed", r2((v.x() * f.x + v.z() * f.z) / fl)); r.addProperty("slip", r2((v.x() * right.x + v.z() * right.z) / java.lang.Math.hypot(right.x, right.z))); r.addProperty("rise", r2(v.y()));
        int dry = 0, holds = 0; for (var c : CompartmentTracker.getCompartments(id)) if (c.sealed()) { holds++; dry += c.internal().size(); }
        r.addProperty("holds", holds); r.addProperty("dry", dry); r.addProperty("wet", FloodSystem.waterCells(id).size());
        boolean sub = CompartmentTracker.isSubmarineManaged(id, level.getGameTime()); if (sub) r.addProperty("sub", true);
        double fill = BallastTankBlockEntity.fillRatio(id); if (!Double.isNaN(fill)) r.addProperty("fill", r2(fill * 100) / 1);
        var sails = SailWindRegistry.getSails(ship, level.getServer().getTickCount());
        if (!sails.isEmpty()) {
            int area = 0; for (var g : sails) area += g.area(); r.addProperty("sails", sails.size() + "/" + area);
            Vec3 w = WindManager.getWind(level, p.x(), p.y() + 6, p.z()).vector(); r.addProperty("wind", r2(w.length()));
            r.addProperty("windAngle", r2(java.lang.Math.toDegrees(java.lang.Math.acos(java.lang.Math.max(-1, java.lang.Math.min(1, (w.x * f.x + w.z * f.z) / fl / java.lang.Math.max(1e-6, w.length())))))));
        }
        if (spec.has("watch")) { JsonObject o = new JsonObject(); for (JsonElement e : spec.getAsJsonArray("watch")) o.addProperty(name(e.getAsJsonObject()), read(e.getAsJsonObject())); r.add("watch", o); }
        return r;
    }
    static String name(JsonObject o) { return o.has("name") ? o.get("name").getAsString() : o.get("path").getAsString(); }
    String read(JsonObject o) {
        BlockEntity be = level.getBlockEntity(plot(pos(o))); if (o.get("path").getAsString().equals("state")) return level.getBlockState(plot(pos(o))).toString();
        if (be == null) return "no block entity"; Tag tag = be.saveWithoutMetadata(level.registryAccess());
        for (String k : o.get("path").getAsString().split("\\.")) { if (!(tag instanceof CompoundTag c) || !c.contains(k)) return "-"; tag = c.get(k); }
        return tag.toString();
    }

    void controls() throws Exception {
        for (JsonElement e : spec.has("do") ? spec.getAsJsonArray("do") : new JsonArray()) {
            JsonObject o = e.getAsJsonObject(); int from = o.has("t") ? o.get("t").getAsInt() : 0, to = o.has("until") ? o.get("until").getAsInt() : from;
            if (t < from || t > to) continue;
            String op = o.get("op").getAsString();
            if (!o.has("pos")) { for (BlockPos p : all(op)) act(op, o, p); } else act(op, o, plot(pos(o)));
        }
    }
    List<BlockPos> all(String op) {
        List<BlockPos> l = new ArrayList<>();
        model.keySet().forEach(p -> { BlockEntity be = level.getBlockEntity(p.offset(off)); boolean y = switch (op) {
            case "fuel" -> be instanceof BoatEngineBlockEntity || be instanceof dev.simulated_team.simulated.content.blocks.portable_engine.PortableEngineBlockEntity; case "engine" -> be instanceof BoatEngineBlockEntity; case "electrolyzer" -> be instanceof ElectrolyzerBlockEntity;
            case "computer" -> be instanceof CommandSubBlockEntity; case "wheel", "limit" -> be instanceof SteeringWheelBlockEntity; case "throttle_lever" -> be instanceof ThrottleLeverBlockEntity; default -> false; };
            if (y) l.add(p.offset(off)); });
        return l;
    }
    void act(String op, JsonObject o, BlockPos p) throws Exception {
        BlockEntity be = level.getBlockEntity(p); BlockState st = level.getBlockState(p);
        switch (op) {
            case "fuel" -> { if (be instanceof dev.simulated_team.simulated.content.blocks.portable_engine.PortableEngineBlockEntity pe) { pe.setCurrentBurnTime(24000); return; } var x = (BoatEngineBlockEntity) be; set(x, "burnTime", 24000); set(x, "burnDuration", 24000); }
            case "engine" -> { var x = (BoatEngineBlockEntity) be;
                float[] h = helm.computeIfAbsent(p, k -> new float[2]); if (o.has("throttle")) h[0] = toward(h[0], o.get("throttle").getAsFloat(), .018f); if (o.has("steer")) h[1] = toward(h[1], o.get("steer").getAsFloat(), .1f); }
            case "lever" -> { if (st.getBlock() instanceof LeverBlock lb) lb.pull(st, level, p, null); else throw new IllegalStateException("no lever at " + o); }
            case "throttle_lever" -> ((ThrottleLeverBlockEntity) be).setSignal(o.get("v").getAsInt());
            case "wheel" -> { var w = (SteeringWheelBlockEntity) be; w.targetAngleToUpdate = o.get("angle").getAsFloat(); }
            case "computer" -> { var c = (CommandSubBlockEntity) be; if (o.has("depth")) c.targetDepth = o.get("depth").getAsInt(); if (o.has("mode")) c.speedMode = o.get("mode").getAsInt(); }
            case "electrolyzer" -> { var x = (ElectrolyzerBlockEntity) be; x.module.setStackInSlot(0, new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("create:shaft")))); CompoundTag n = x.saveWithoutMetadata(level.registryAccess()); if (!n.getBoolean("Enabled")) x.toggleEnabled(); }
            case "glue" -> { BlockPos q = plot(pos2(o)); level.addFreshEntity(new com.simibubi.create.content.contraptions.glue.SuperGlueEntity(level, com.simibubi.create.content.contraptions.glue.SuperGlueEntity.span(p, q))); }
            case "swivel" -> { var f = be.getClass().getDeclaredField("assembleNextTick"); f.setAccessible(true); f.setBoolean(be, true); }
            case "limit" -> { ((SteeringWheelBlockEntity) be).angleInput.setValue(o.get("v").getAsInt()); }
            case "nbt" -> { CompoundTag n = be.saveWithFullMetadata(level.registryAccess()); n.merge(TagParser.parseTag(o.get("nbt").getAsString())); be.loadWithComponents(n, level.registryAccess()); be.setChanged(); level.sendBlockUpdated(p, st, st, 3); }
            case "state" -> level.setBlock(p, net.minecraft.commands.arguments.blocks.BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(), o.get("state").getAsString(), true).blockState(), 3);
            case "use" -> { var fp = net.neoforged.neoforge.common.util.FakePlayerFactory.getMinecraft(level); fp.setPos(Vec3.atCenterOf(p)); fp.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, o.has("item") ? new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(o.get("item").getAsString()))) : ItemStack.EMPTY);
                var hit = new BlockHitResult(Vec3.atCenterOf(p), Direction.byName(o.has("face") ? o.get("face").getAsString() : "up"), p, false); fp.gameMode.useItemOn(fp, level, fp.getMainHandItem(), net.minecraft.world.InteractionHand.MAIN_HAND, hit); }
            default -> throw new IllegalStateException("op " + op);
        }
    }
    /** A helmsman's hands: the engine lets go of its throttle and tiller every tick nobody is at the helm. */
    final Map<BlockPos, float[]> helm = new HashMap<>();
    static float toward(float a, float b, float s) { return a < b ? java.lang.Math.min(b, a + s) : java.lang.Math.max(b, a - s); }
    static void set(Object o, String f, Object v) throws Exception { Field x = o.getClass().getDeclaredField(f); x.setAccessible(true); x.set(o, v); }
    static BlockPos pos2(JsonObject o) { JsonArray a = o.getAsJsonArray("to"); return new BlockPos(a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt()); }
    static BlockPos pos(JsonObject o) { JsonArray a = o.getAsJsonArray("pos"); return new BlockPos(a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt()); }
    static double r2(double v) { return java.lang.Math.round(v * 100) / 100.0; }
    static JsonArray arr(double... v) { JsonArray a = new JsonArray(); for (double d : v) a.add(r2(d)); return a; }

    /** Takes a ship out of the world. Chimneys go from the top down first: Railways' stack extension throws when the ship breaks up under it. */
    static void scrap(ServerLevel level, ServerSubLevel ss) {
        try { var b = ss.getPlot().getBoundingBox();
            for (int y = b.maxY(); y >= b.minY(); y--) for (int x = b.minX(); x <= b.maxX(); x++) for (int z = b.minZ(); z <= b.maxZ(); z++) { BlockPos q = new BlockPos(x, y, z);
                String n = BuiltInRegistries.BLOCK.getKey(level.getBlockState(q).getBlock()).getPath(); if (n.startsWith("smokestack") || n.equals("redstone_link")) level.setBlock(q, Blocks.AIR.defaultBlockState(), 2 | 16); }
            ss.getPlot().destroyAllBlocks(); } catch (Exception x) { System.out.println("LAB scrap: " + x); }
        ss.markRemoved();
    }
    void fail(String why) { out.addProperty("failed", why); finish(); }
    void finish() {
        out.add("log", log);
        try { Files.writeString(Path.of(spec.get("out").getAsString() + ".tmp"), out.toString()); Files.move(Path.of(spec.get("out").getAsString() + ".tmp"), Path.of(spec.get("out").getAsString()), StandardCopyOption.REPLACE_EXISTING); } catch (Exception x) { x.printStackTrace(); }
        for (int d = -8; d <= 8; d++) for (int e = -8; e <= 8; e++) level.setChunkForced((org.getX() >> 4) + d, (org.getZ() >> 4) + e, false);
        for (var x : SubLevelContainer.getContainer(level).getAllSubLevels()) if (!x.isRemoved() && !before.contains(x.getUniqueId()) && x instanceof ServerSubLevel ss) {
            var p = x.logicalPose().position(); boolean mine = x == ship; if (!mine && ship != null) { var q = ship.logicalPose().position(); mine = java.lang.Math.abs(p.x() - q.x()) + java.lang.Math.abs(p.z() - q.z()) < 60; }
            if (mine) { scrap(level, ss); } }
    }
}
