package dev.creategalore.rigctl;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.commands.CommandSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;

import org.joml.Vector3d;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayDeque;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Drives the test rig from files instead of typed keys (tools/rig/rig.py writes them): GAMEDIR/rigctl/in.txt holds one
 * order a line, taken when the frame in hand is done and answered in GAMEDIR/rigctl/out.txt.
 *
 * <pre>
 * cmd COMMAND          run as the player, with every permission, and wait for it; its feedback goes to out.txt
 * use X Y Z            right-click the block there (a ship's too) with an empty hand (a bearing puts its contraption together); not as a spectator
 * view X Y Z YAW PITCH put the camera there (feet, as tp does)
 * frames N             let N frames go by, and the one after them
 * next                 let one frame go by and no more (the picture of the very next frame; an answered cmd takes one by itself,
 *                      "frames N" one more than N)
 * chunks N             wait until the land around is loaded and built (at most N frames)
 * clock N              from now on every frame is 1/N of a second to the game, however long it takes (0: real time again)
 * shot FILE            save the frame just drawn
 * heights              how many of the Bridge's far heights (FarHeights) are known by now
 * wash FILE            add a line to FILE with what the Bridge's AirWash gave the pack for this frame: the clock
 *                      (nanoseconds), the row of entries, then the row of columns (see lib/wash.glsl)
 * airs                 what the Bridge's AirWash knows of the things that push the air: each with its numbers, and the ships
 * reload               reload the shader pack
 * pack NAME            load another shader pack (a folder in shaderpacks), or none: pack off
 * hud on|off           the HUD and the hand
 * fov DEGREES
 * distance CHUNKS      the render distance, so the same land can be looked at as chunks and as Distant Horizons' own
 * meter on|off         the Bridge's cost meter (F10), whose log rig_cost.py reads
 * counts N             how many vertices, triangles, pixels and threads each part of a frame takes, on average over N
 *                      frames (RigCounts; the meter has to be on)
 * draws N              what each part asks of the driver and how long the game itself takes for it, on average over N frames
 *                      (RigDraws; the meter has to be on, and the game started with COUNT_GL=1)
 * idle on|off          the driver does nothing for draws, passes and copies (COUNT_GL=1): a frame then takes as long as the
 *                      processor needs for it, as beside a fast card, and the picture is empty
 * vertices FILE N      every vertex the game itself writes (mobs, items, chests, particles) during N frames (RigModels)
 * objects              what the graphics driver holds: textures and buffers with their sizes, programs (RigObjects); ask it
 *                      before and after pack switches to see what they leave behind
 * done TOKEN           writes "done TOKEN" to out.txt
 * </pre>
 */
@Mod(value = "create_galore_rigctl", dist = Dist.CLIENT)
public final class RigControl {
    private final Path in;
    private final Path out;
    private final ArrayDeque<String> orders = new ArrayDeque<>();
    private int wait;
    private boolean next; // leave the rest of the orders for the next frame
    private int chunkFrames;
    private int built;
    private final AtomicInteger commands = new AtomicInteger(); // given to the server and not answered yet

    public RigControl() throws IOException {
        Path dir = Minecraft.getInstance().gameDirectory.toPath().resolve("rigctl");
        Files.createDirectories(dir);
        in = dir.resolve("in.txt");
        out = dir.resolve("out.txt");
        Files.deleteIfExists(in);
        Files.writeString(out, "");
        NeoForge.EVENT_BUS.addListener(RenderFrameEvent.Post.class, e -> frame());
    }

    private void say(String line) {
        try {
            Files.writeString(out, line + "\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException ignored) {
            // the next line may get through
        }
    }

    private void frame() {
        RigClock.frame();
        RigModels.frame();
        try {
            if (Files.exists(in)) {
                List<String> lines = Files.readAllLines(in);
                Files.delete(in);
                orders.addAll(lines);
            }
        } catch (IOException e) {
            say("error " + e);
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.getSingleplayerServer() == null || mc.getOverlay() != null) {
            return;
        }
        if (commands.get() > 0) {
            return;
        }
        if (RigCounts.busy() || RigDraws.busy() || RigModels.busy()) {
            return;
        }
        if (wait > 0) {
            wait--;
            return;
        }
        if (chunkFrames > 0) {
            built = landLoaded(mc) && terrainBuilt() ? built + 1 : 0;
            if (--chunkFrames > 0 && built < 3) {
                return;
            }
            say("chunks " + (built >= 3 ? "built" : "NOT all built"));
            chunkFrames = 0;
        }
        next = false;
        while (!orders.isEmpty() && !next && wait == 0 && chunkFrames == 0 && commands.get() == 0 && !RigCounts.busy()
                && !RigDraws.busy() && !RigModels.busy()) {
            String order = orders.poll().strip();
            if (order.isEmpty()) {
                continue;
            }
            try {
                run(mc, order);
            } catch (Throwable t) {
                say("error in " + order + ": " + t);
            }
        }
    }

    private void run(Minecraft mc, String order) throws Exception {
        int space = order.indexOf(' ');
        String word = space < 0 ? order : order.substring(0, space);
        String rest = space < 0 ? "" : order.substring(space + 1).strip();
        switch (word) {
            case "cmd" -> command(mc, rest);
            case "use" -> {
                String[] at = rest.split(" +");
                use(mc, new BlockPos(Integer.parseInt(at[0]), Integer.parseInt(at[1]), Integer.parseInt(at[2])));
            }
            case "view" -> {
                command(mc, "tp @s " + rest);
                wait = 2;
            }
            case "frames" -> wait = Integer.parseInt(rest);
            case "next" -> next = true;
            case "chunks" -> {
                chunkFrames = Math.max(Integer.parseInt(rest), 1);
                built = 0;
            }
            case "shot" -> {
                try (NativeImage image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
                    File file = new File(rest);
                    if (file.getParentFile() != null) {
                        Files.createDirectories(file.getParentFile().toPath());
                    }
                    image.writeToFile(file);
                }
                say("shot " + rest);
            }
            case "clock" -> RigClock.set(Integer.parseInt(rest));
            case "wash" -> {
                Class<?> wash = Class.forName("dev.creategalore.bridge.grid.AirWash");
                StringBuilder line = new StringBuilder().append(RigClock.nanos());
                for (String row : new String[] {"head", "columns"}) {
                    java.lang.reflect.Field field = wash.getDeclaredField(row);
                    field.setAccessible(true);
                    for (int value : (int[]) field.get(null)) {
                        line.append(' ').append(value);
                    }
                }
                Files.writeString(Path.of(rest), line.append('\n'), StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            }
            case "airs" -> airs(mc);
            case "heights" -> {
                java.lang.reflect.Field field = Class.forName("dev.creategalore.bridge.grid.FarHeights").getDeclaredField("words");
                field.setAccessible(true);
                int[] words = (int[]) field.get(null);
                int known = 0;
                for (int value : words) {
                    known += value != 0 ? 1 : 0;
                }
                say("heights " + known + " of " + words.length + " known");
            }
            case "reload" -> {
                Class.forName("net.irisshaders.iris.Iris").getMethod("reload").invoke(null);
                wait = 2;
            }
            case "pack" -> {
                Class<?> iris = Class.forName("net.irisshaders.iris.Iris");
                Object config = iris.getMethod("getIrisConfig").invoke(null);
                boolean on = !rest.equals("off");
                config.getClass().getMethod("setShadersEnabled", boolean.class).invoke(config, on);
                if (on) {
                    config.getClass().getMethod("setShaderPackName", String.class).invoke(config, rest);
                }
                config.getClass().getMethod("save").invoke(config);
                iris.getMethod("reload").invoke(null);
                wait = 2;
            }
            case "hud" -> mc.options.hideGui = rest.equals("off");
            case "fov" -> mc.options.fov().set(Integer.parseInt(rest));
            case "distance" -> mc.options.renderDistance().set(Integer.parseInt(rest));
            case "meter" -> {
                java.lang.reflect.Field field = Class.forName("dev.creategalore.bridge.client.CostMeter").getDeclaredField("wanted");
                field.setAccessible(true);
                field.setBoolean(null, rest.equals("on"));
                wait = 2;
            }
            case "counts" -> RigCounts.ask(Integer.parseInt(rest), this::say);
            case "draws" -> RigDraws.ask(Integer.parseInt(rest), this::say);
            case "idle" -> RigDraws.idle(rest.equals("on"));
            case "vertices" -> RigModels.ask(rest.split(" ")[0], Integer.parseInt(rest.split(" ")[1]), this::say);
            case "objects" -> say(RigObjects.list());
            case "done" -> say("done " + rest);
            default -> say("unknown order: " + order);
        }
    }

    private void use(Minecraft mc, BlockPos pos) {
        IntegratedServer server = mc.getSingleplayerServer();
        commands.incrementAndGet();
        server.execute(() -> {
            try {
                ServerPlayer player = server.getPlayerList().getPlayer(mc.player.getUUID());
                ServerLevel level = player.serverLevel();
                BlockPos at = level.getBlockState(pos).isAir() ? onShip(level, pos) : pos;
                BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false);
                ItemInteractionResult with = level.getBlockState(at).useItemOn(ItemStack.EMPTY, level, player, InteractionHand.MAIN_HAND, hit);
                say("use " + level.getBlockState(at).getBlock().getName().getString() + ": "
                        + (with.consumesAction() ? with : level.getBlockState(at).useWithoutItem(level, player, hit)));
            } catch (Throwable t) {
                say("error in use: " + t);
            } finally {
                commands.decrementAndGet();
            }
        });
    }

    /** The block of a ship (Sable's) that is at a place in the world, or the place itself. */
    private static BlockPos onShip(ServerLevel level, BlockPos pos) throws ReflectiveOperationException {
        Object ships = Class.forName("dev.ryanhcode.sable.api.sublevel.SubLevelContainer").getMethod("getContainer", ServerLevel.class).invoke(null, level);
        for (Object ship : (Iterable<?>) ships.getClass().getMethod("getAllSubLevels").invoke(ships)) {
            Object pose = ship.getClass().getMethod("logicalPose").invoke(ship);
            Vector3d at = new Vector3d(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
            Class.forName("dev.ryanhcode.sable.companion.math.Pose3dc").getMethod("transformPositionInverse", Vector3d.class).invoke(pose, at);
            BlockPos there = BlockPos.containing(at.x, at.y, at.z);
            if (!level.getBlockState(there).isAir()) {
                return there;
            }
        }
        return pos;
    }

    private void airs(Minecraft mc) throws ReflectiveOperationException {
        java.lang.reflect.Field known = Class.forName("dev.creategalore.bridge.grid.AirWashSources").getDeclaredField("known");
        known.setAccessible(true);
        for (Object source : ((java.util.Map<?, ?>) known.get(null)).values()) {
            StringBuilder line = new StringBuilder("air");
            for (java.lang.reflect.Field field : source.getClass().getDeclaredFields()) {
                if (!java.lang.reflect.Modifier.isStatic(field.getModifiers()) && !field.getType().isArray()) {
                    field.setAccessible(true);
                    Object value = field.get(source);
                    line.append(' ').append(field.getName()).append('=')
                            .append(value == null || field.getType().isPrimitive() ? value : value.getClass().getSimpleName());
                }
            }
            say(line.toString());
        }
        Object ships = Class.forName("dev.ryanhcode.sable.api.sublevel.SubLevelContainer")
                .getMethod("getContainer", net.minecraft.client.multiplayer.ClientLevel.class).invoke(null, mc.level);
        for (Object ship : (Iterable<?>) ships.getClass().getMethod("getAllSubLevels").invoke(ships)) {
            Object box = ship.getClass().getMethod("boundingBox").invoke(ship);
            StringBuilder ends = new StringBuilder();
            for (String end : new String[] {"minX", "minY", "minZ", "maxX", "maxY", "maxZ"}) {
                ends.append(' ').append(box.getClass().getMethod(end).invoke(box));
            }
            say("ship " + ship.getClass().getSimpleName() + " from and to" + ends + " at "
                    + ship.getClass().getMethod("logicalPose").invoke(ship));
        }
        say("clock " + RigClock.nanos());
    }

    private void command(Minecraft mc, String command) {
        IntegratedServer server = mc.getSingleplayerServer();
        commands.incrementAndGet();
        server.execute(() -> {
            try {
                command(mc, server, command);
            } finally {
                commands.decrementAndGet();
            }
        });
    }

    private void command(Minecraft mc, IntegratedServer server, String command) {
        ServerPlayer player = server.getPlayerList().getPlayer(mc.player.getUUID());
        if (player == null) {
            return;
        }
        CommandSource answer = new CommandSource() {
            @Override
            public void sendSystemMessage(Component message) {
                say("| " + message.getString());
            }

            @Override
            public boolean acceptsSuccess() {
                return true;
            }

            @Override
            public boolean acceptsFailure() {
                return true;
            }

            @Override
            public boolean shouldInformAdmins() {
                return false;
            }
        };
        server.getCommands().performPrefixedCommand(player.createCommandSourceStack().withSource(answer).withPermission(4), command);
    }

    /** Whether every chunk in the render distance's circle has come from the server. */
    private static boolean landLoaded(Minecraft mc) {
        ChunkPos home = mc.player.chunkPosition();
        int far = mc.options.getEffectiveRenderDistance() - 1;
        for (int x = -far; x <= far; x++) {
            for (int z = -far; z <= far; z++) {
                if (x * x + z * z <= far * far && !mc.level.getChunkSource().hasChunk(home.x + x, home.z + z)) {
                    return false;
                }
            }
        }
        return true;
    }

    private static boolean terrainBuilt() {
        try {
            Class<?> type = Class.forName("net.caffeinemc.mods.sodium.client.render.SodiumWorldRenderer");
            Object renderer = type.getMethod("instanceNullable").invoke(null);
            return renderer != null && (Boolean) type.getMethod("isTerrainRenderComplete").invoke(renderer);
        } catch (ReflectiveOperationException e) {
            return false;
        }
    }
}
