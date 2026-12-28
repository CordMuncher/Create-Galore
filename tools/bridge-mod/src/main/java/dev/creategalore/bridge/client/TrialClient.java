package dev.creategalore.bridge.client;

import dev.creategalore.bridge.CreateGaloreBridge;
import dev.creategalore.bridge.trial.TrialMap;
import dev.creategalore.bridge.trial.TrialNet;
import dev.creategalore.bridge.trial.Trials;
import java.util.Locale;
import java.util.Set;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Trying out the Book's builds, on the client: the eyelids that close over the screen (over "Loading terrain" too)
 * whenever the test world changes behind them, and a line with height, climb and speed while in there.
 */
public final class TrialClient {
    private static final long BLINK_MS = 900;
    /** Eyes that hear nothing more from the server open by themselves. */
    private static final long LONGEST_MS = 45_000, LONGEST_OPENING_MS = 20_000;

    /** 0 open, 1 shut, and where the lids were when they last changed direction. */
    private static float from;
    private static boolean closing;
    private static long since, closedAt, openAsked;
    /** The server said to open them; they do once there is something to see. */
    private static boolean mayOpen;

    private static String page = "";
    private static Set<String> paid = Set.of();

    private static final int SAMPLES = 20;
    private static final Vec3[] path = new Vec3[SAMPLES + 1];
    private static int sampled;

    private TrialClient() {
    }

    static void init(IEventBus modBus) {
        modBus.addListener((RegisterGuiLayersEvent e) -> {
            e.registerAboveAll(ResourceLocation.fromNamespaceAndPath(CreateGaloreBridge.ID, "trial_readout"), (g, delta) -> readout(g));
            e.registerAboveAll(ResourceLocation.fromNamespaceAndPath(CreateGaloreBridge.ID, "trial_eyelids"), (g, delta) -> {
                if (Minecraft.getInstance().screen == null) lids(g, 0);
            });
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, (ScreenEvent.Render.Post e) -> lids(e.getGuiGraphics(), 5000));
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post e) -> tick());
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut e) -> {
            page = "";
            paid = Set.of();
            from = 0;
            closing = mayOpen = false;
            since = 0;
        });
    }

    // ---------- the Book's button ----------

    static boolean available() {
        var connection = Minecraft.getInstance().getConnection();
        return connection != null && connection.hasChannel(TrialNet.Act.TYPE);
    }

    static boolean paid(String pageId) {
        Minecraft mc = Minecraft.getInstance();
        return paid.contains(pageId) || mc.player != null && mc.player.hasInfiniteMaterials();
    }

    static boolean inside() {
        return !page.isEmpty();
    }

    static void tryOut(String pageId, String key) {
        PacketDistributor.sendToServer(new TrialNet.Act(TrialNet.TRY, pageId, key));
    }

    public static void onState(TrialNet.State state) {
        page = state.page();
        paid = Set.copyOf(state.paid());
        sampled = 0;
    }

    public static void onRefused(TrialNet.Refused refused) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof AskScreen ask) ask.refused(refused.why());
        else if (mc.player != null)
            mc.player.displayClientMessage(net.minecraft.network.chat.Component.literal(refused.why()).withStyle(net.minecraft.ChatFormatting.RED), true);
    }

    // ---------- the eyelids ----------

    public static void onEyes(TrialNet.Eyes eyes) {
        Minecraft mc = Minecraft.getInstance();
        long now = Util.getMillis();
        if (eyes.closed()) {
            mc.setScreen(null);
            from = shut();
            closing = true;
            mayOpen = false;
            since = closedAt = now;
        } else {
            mayOpen = true;
            openAsked = now;
        }
    }

    private static float shut() {
        float t = Math.min(1, (Util.getMillis() - since) / (float) BLINK_MS);
        t = t * t * (3 - 2 * t);
        return closing ? from + (1 - from) * t : from * (1 - t);
    }

    private static void tick() {
        Minecraft mc = Minecraft.getInstance();
        long now = Util.getMillis();
        if (closing && (now - closedAt > LONGEST_MS || mayOpen && (seen(mc, now) || now - openAsked > LONGEST_OPENING_MS))) {
            from = shut();
            closing = mayOpen = false;
            since = now;
        }
        if (page.isEmpty() || mc.player == null) return;
        Vec3 at = mc.gameRenderer.getMainCamera().getPosition();
        if (sampled > 0 && path[(sampled - 1) % path.length].distanceToSqr(at) > 30 * 30) sampled = 0;
        path[sampled++ % path.length] = at;
        if (sampled >= path.length * 1000) sampled = path.length + sampled % path.length;
    }

    /** Whether the world round the player is drawn, so the eyes don't open on an empty sky. */
    private static boolean seen(Minecraft mc, long now) {
        if (mc.screen instanceof ReceivingLevelScreen || mc.player == null || mc.level == null || now - openAsked < 1500) return false;
        BlockPos at = mc.player.blockPosition();
        for (int x = -16; x <= 16; x += 16)
            for (int z = -16; z <= 16; z += 16) if (!mc.level.hasChunk(at.getX() + x >> 4, at.getZ() + z >> 4)) return false;
        return mc.levelRenderer.isSectionCompiled(at.below());
    }

    /**
     * Two dark lids meeting across the middle, curved like eyes, with a soft edge. Over a screen they need lifting above
     * its items; the top layer of the HUD already lies so near the viewer that more would put it behind them.
     */
    private static void lids(GuiGraphics g, float lift) {
        float shut = shut();
        if (shut <= 0.001f) return;
        int w = g.guiWidth(), h = g.guiHeight();
        g.pose().pushPose();
        g.pose().translate(0, 0, lift);
        // The world dims as they come down.
        g.fill(0, 0, w, h, (int) (0xB0 * shut) << 24);
        if (shut >= 0.999f) {
            g.fill(0, 0, w, h, 0xFF000000);
        } else {
            int step = 3, soft = Math.max(6, h / 14);
            for (int x = 0; x < w; x += step) {
                float side = (x + step / 2f) / w * 2 - 1;
                // Shut already at the corners when they are half way down in the middle.
                float cover = Math.min(1, shut * (1 + 0.35f * side * side) + 0.12f * shut * side * side);
                int edge = Math.round(cover * (h / 2f + soft)), top = Math.min(h, edge - soft), right = Math.min(w, x + step);
                if (top > 0) {
                    g.fill(x, 0, right, top, 0xFF000000);
                    g.fill(x, h - top, right, h, 0xFF000000);
                }
                g.fillGradient(x, Math.max(0, top), right, Math.max(0, edge), 0xFF000000, 0);
                g.fillGradient(x, h - Math.max(0, edge), right, h - Math.max(0, top), 0, 0xFF000000);
            }
        }
        g.pose().popPose();
    }

    // ---------- height, climb and speed ----------

    private static void readout(GuiGraphics g) {
        Minecraft mc = Minecraft.getInstance();
        if (page.isEmpty() || mc.player == null || mc.getDebugOverlay().showDebugScreen() || sampled < 3 || !Trials.isTrial(mc.level)) return;
        Vec3 now = path[(sampled - 1) % path.length];
        int back = Math.min(sampled - 1, SAMPLES);
        Vec3 then = path[(sampled - 1 - back) % path.length];
        double seconds = back / 20.0, climb = (now.y - then.y) / seconds, speed = Math.hypot(now.x - then.x, now.z - then.z) / seconds;
        double up = now.y - mc.player.getEyeHeight();
        boolean sea = TrialMap.water((int) Math.floor(now.z));
        double high = up - (sea ? TrialMap.GROUND : TrialMap.GROUND + 1);
        String place = sea && high < -0.5 ? String.format(Locale.ROOT, "%.0f deep", -high) : String.format(Locale.ROOT, "%.0f up", Math.max(0, high));
        String text = String.format(Locale.ROOT, "%s (y %.0f)    climb %+.1f    speed %.1f blocks/s", place, up, Math.abs(climb) < 0.05 ? 0 : climb, speed);
        int w = mc.font.width(text), x = (g.guiWidth() - w) / 2, y = 4;
        g.fill(x - 4, y - 3, x + w + 4, y + 11, 0x80000000);
        g.drawString(mc.font, text, x, y, 0xFFFFFFFF, true);
    }
}
