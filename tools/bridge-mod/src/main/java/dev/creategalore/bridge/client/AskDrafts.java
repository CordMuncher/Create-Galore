package dev.creategalore.bridge.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import dev.creategalore.bridge.guideai.GuideAiNet;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.fml.loading.FMLPaths;

/**
 * Questions typed but not sent yet, one for each page and one for a new page (id ""). They outlast the book being closed,
 * and the game too: config/create_galore_bridge-ask-drafts.json, a part for each world or server. They stay on this
 * computer until they are asked.
 */
final class AskDrafts {
    private static final Path FILE = FMLPaths.CONFIGDIR.get().resolve("create_galore_bridge-ask-drafts.json");
    private static final String TEXTS = "drafts", PAGE = "page", FOLDER = "folder";

    /** Every world's part of the file; null until it is read. */
    private static JsonObject all;
    /** The world the fields below belong to, or null when none is loaded. */
    private static String world;
    private static final Map<String, String> texts = new HashMap<>();
    /** The page (and folder) the book was closed on with a question half typed, or null. */
    private static String page, folder;
    private static boolean changed;
    /** Choices picked on a card with several questions but not sent, by the card's text. This session only. */
    private static final Map<String, int[]> picks = new HashMap<>();
    /** The last question sent: its draft goes once the server has put the question on its page. */
    private static String sentPage = "", sentTicket = "", sentText = "";

    private AskDrafts() {
    }

    static String get(String pageId) {
        load();
        return texts.getOrDefault(pageId, "");
    }

    static void put(String pageId, String text) {
        load();
        String old = text.isBlank() ? texts.remove(pageId) : texts.put(pageId, text);
        if (!text.equals(old == null ? "" : old)) changed = true;
    }

    /** The picks on this card, kept as the player changes them. */
    static int[] picks(String pageId, String card, int questions) {
        int[] kept = picks.get(pageId + card);
        if (kept != null && kept.length == questions) return kept;
        int[] fresh = new int[questions];
        java.util.Arrays.fill(fresh, -1);
        picks.put(pageId + card, fresh);
        return fresh;
    }

    /** The book is open or closing on this page, in this folder ("" for none); pageId null: on the list. */
    static void leave(String pageId, String inFolder) {
        load();
        String at = pageId != null && !get(pageId).isEmpty() ? pageId : null;
        if (!java.util.Objects.equals(at, page) || !java.util.Objects.equals(at == null ? null : inFolder, folder)) changed = true;
        page = at;
        folder = at == null ? null : inFolder;
        save();
    }

    /** The page to open the book on: the one it was closed on with a question half typed, or null for the list. */
    static String page() {
        load();
        return page != null && texts.containsKey(page) ? page : null;
    }

    static String folder() {
        return folder == null ? "" : folder;
    }

    static void sent(String pageId, String ticket, String text) {
        sentPage = pageId;
        sentTicket = ticket;
        sentText = text;
    }

    /** A page came from the server, whether or not the book is still open: the question asked on it needs no draft now. */
    static void arrived(GuideAiNet.View view) {
        boolean mine = sentPage.isEmpty() ? !sentTicket.isEmpty() && sentTicket.equals(view.ticket()) : sentPage.equals(view.pageId());
        if (!mine || !view.pending()) return;
        if (get(sentPage).equals(sentText)) put(sentPage, "");
        sent("", "", "");
        // With the book closed nothing else writes it down.
        if (!(Minecraft.getInstance().screen instanceof AskScreen)) save();
    }

    /** Pages that were torn out take their drafts along. */
    static void keepOnly(Set<String> pageIds) {
        load();
        if (texts.keySet().removeIf(id -> !id.isEmpty() && !pageIds.contains(id))) changed = true;
    }

    /** Leaving the world: the next one has drafts of its own. */
    static void forget() {
        save();
        world = null;
        page = folder = null;
        texts.clear();
        picks.clear();
        sent("", "", "");
    }

    private static String worldNow() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getSingleplayerServer() != null)
            return "world:" + mc.getSingleplayerServer().getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().getFileName();
        return mc.getCurrentServer() == null ? null : "server:" + mc.getCurrentServer().ip;
    }

    private static void load() {
        String now = worldNow();
        if (now == null || now.equals(world)) return;
        // Closing the book as the last thing in another world can come after that world was put away.
        if (world != null) forget();
        world = now;
        if (all == null) {
            all = new JsonObject();
            try {
                if (Files.isRegularFile(FILE)) all = JsonParser.parseString(Files.readString(FILE, StandardCharsets.UTF_8)).getAsJsonObject();
            } catch (IOException | RuntimeException e) {
                LogUtils.getLogger().warn("Ask the Book: couldn't read the unsent questions ({})", e.toString());
            }
        }
        try {
            if (!all.has(world)) return;
            JsonObject mine = all.getAsJsonObject(world);
            mine.getAsJsonObject(TEXTS).entrySet().forEach(e -> texts.put(e.getKey(), e.getValue().getAsString()));
            if (mine.has(PAGE)) page = mine.get(PAGE).getAsString();
            if (mine.has(FOLDER)) folder = mine.get(FOLDER).getAsString();
        } catch (RuntimeException e) {
            LogUtils.getLogger().warn("Ask the Book: couldn't read the unsent questions of {} ({})", world, e.toString());
        }
    }

    private static void save() {
        if (!changed || world == null || all == null) return;
        changed = false;
        all.remove(world);
        if (!texts.isEmpty()) {
            JsonObject mine = new JsonObject(), drafts = new JsonObject();
            texts.forEach(drafts::addProperty);
            mine.add(TEXTS, drafts);
            if (page != null) mine.addProperty(PAGE, page);
            if (folder != null) mine.addProperty(FOLDER, folder);
            all.add(world, mine);
        }
        try {
            Path tmp = FILE.resolveSibling(FILE.getFileName() + ".tmp");
            Files.writeString(tmp, all.toString(), StandardCharsets.UTF_8);
            Files.move(tmp, FILE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            LogUtils.getLogger().warn("Ask the Book: couldn't write down the unsent questions ({})", e.toString());
        }
    }
}
