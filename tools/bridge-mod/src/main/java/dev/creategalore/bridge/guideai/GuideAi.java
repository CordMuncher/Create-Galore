package dev.creategalore.bridge.guideai;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import java.net.URL;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.slf4j.Logger;

/**
 * The Field Guide's voice: players ask the book in plain words and the server asks Claude, with the whole guide as
 * a cached prefix and read-only tools that see what the asking player sees. Runs only on a dedicated server whose
 * owner saved an API key at start (see {@link GuideAiSettings}); everywhere else the book says the voice is off.
 * The key and the raw API traffic never leave this class's worker threads and the HTTPS connection.
 */
public final class GuideAi {
    private static final Logger LOG = LogUtils.getLogger();
    /** Model rounds per question: tool calls, then one last round that must answer. */
    private static final int MAX_ROUNDS = 8;
    /**
     * Rounds once the book is building a model: a vehicle or machine takes a draft, the checks' faults and a fix per
     * round, often several times over, and a design handed over with its faults unfixed is no answer.
     */
    private static final int DESIGN_ROUNDS = 20;
    /** Drawings and models in one answer. */
    private static final int MAX_DRAWINGS = 4;
    /** Pages one player can have the book writing on at once. */
    static final int MAX_AT_ONCE = 3;
    private static final String NOTICE_OFF = "The book's voice is off on this server. It only speaks on a home server whose owner "
            + "saved an Anthropic API key when starting it. The written guide works as always.";
    private static final String NOTICE_NOT_DEDICATED = "The book's voice only speaks on a dedicated home server, not in singleplayer "
            + "or a LAN world. The written guide works as always.";

    private GuideAi() {
    }

    /** Everything the voice needs while the server runs; null while it is off. */
    private record Live(MinecraftServer server, GuideAiSettings settings, AnthropicClient.Api client, JsonArray system,
                        JsonArray customTools, JsonArray webTools, ThreadStore store, ExecutorService workers) {
    }

    private static volatile Live live;
    private static volatile String offNotice = NOTICE_OFF;
    /** The pages the book is writing on, per player. */
    private static final Map<UUID, Set<String>> pending = new HashMap<>();
    /** The page each player has open in the book, if any (server thread): its answers aren't unread. */
    private static final Map<UUID, String> viewing = new HashMap<>();
    /**
     * What the book has written so far on each page it is writing on (server thread), so a page opened halfway
     * through an answer shows it from the start.
     */
    private static final Map<String, Writing> writing = new HashMap<>();

    private static final class Writing {
        final StringBuilder text = new StringBuilder();
        final List<String> diagrams = new ArrayList<>();
        String status = "thinking";
    }
    private static final Map<UUID, Long> lastAsked = new HashMap<>();
    /** Questions asked today by everyone together (server thread), against {@code server_daily_questions}. */
    private static String serverDay = "";
    private static int serverAskedToday;
    /**
     * Book requests a client can send at will (open, list, save, delete, ask, pin, rename, move): each can answer with a whole page, so a
     * client sending them nonstop is slowed down. Far above what clicking through the book does.
     */
    private static final dev.creategalore.bridge.PlayerRateLimit REQUESTS = new dev.creategalore.bridge.PlayerRateLimit(20, 5.0);
    /** Request fields dropped after the API rejected them once (e.g. web tools on an account without them). */
    private static volatile boolean webRejected, fallbacksRejected, strictRejected, bindingRejected;

    public static void register(IEventBus modBus) {
        GuideAiNet.register(modBus);
        NeoForge.EVENT_BUS.addListener(GuideAi::onStarted);
        NeoForge.EVENT_BUS.addListener(GuideAi::onStopping);
        // Last, so a click a claim or protection mod cancelled isn't counted (cancelled events don't reach it).
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, (net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock e) -> {
            TouchedStorage s = storage;
            if (s != null && !dev.creategalore.bridge.trial.Trials.isTrial(e.getLevel())) s.onRightClick(e);
        });
        // Last, and only if nothing cancelled it, so a placement another mod refused isn't counted.
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, (net.neoforged.neoforge.event.level.BlockEvent.EntityPlaceEvent e) -> {
            PlacedBlocks p = placed;
            if (p != null && !e.isCanceled() && !inTest(e.getLevel())) p.onPlace(e);
        });
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, (net.neoforged.neoforge.event.level.BlockEvent.BreakEvent e) -> {
            PlacedBlocks p = placed;
            if (p != null && !e.isCanceled() && !inTest(e.getLevel())) p.onBreak(e);
        });
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, (net.neoforged.neoforge.event.level.PistonEvent.Pre e) -> {
            PlacedBlocks p = placed;
            if (p != null && !e.isCanceled() && !inTest(e.getLevel())) p.onPiston(e);
        });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent e) ->
                viewing.remove(e.getEntity().getUUID()));
        // Their page list on joining, so the Field Guide can show answers they haven't opened yet.
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedInEvent e) -> {
            Live l = live;
            if (l != null && e.getEntity() instanceof ServerPlayer player) sendPages(player, l.store.book(player.getUUID()), "");
        });
        NeoForge.EVENT_BUS.addListener(BuildClaims::onCommands);
        NeoForge.EVENT_BUS.addListener(BuildClaims::onTick);
        // The casebook reads and writes files anywhere on the host, so it exists only on a test server started with
        // -Dcreate_galore_bridge.casebook=true (tools/book-casebook sets it), never on a real one, even for operators.
        if (Boolean.getBoolean("create_galore_bridge.casebook")) NeoForge.EVENT_BUS.addListener(Casebook::onCommands);
        NeoForge.EVENT_BUS.addListener(Casebook::onTick);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.level.LevelEvent.Save e) -> {
            if (!(e.getLevel() instanceof net.minecraft.server.level.ServerLevel level)
                    || level.dimension() != net.minecraft.world.level.Level.OVERWORLD) return;
            TouchedStorage s = storage;
            if (s != null) s.save();
            PlacedBlocks p = placed;
            if (p != null) p.save();
        });
    }

    /** The test world is gone after a visit: nothing touched or placed there is worth remembering. */
    private static boolean inTest(net.minecraft.world.level.LevelAccessor level) {
        return level instanceof net.minecraft.world.level.Level l && dev.creategalore.bridge.trial.Trials.isTrial(l);
    }

    /** The storage players have opened; kept on a dedicated server even while the voice is off, so it is ready. */
    private static volatile TouchedStorage storage;

    static TouchedStorage storage() {
        return storage;
    }

    /** The blocks players have placed; kept on a dedicated server even while the voice is off, like storage. */
    private static volatile PlacedBlocks placed;

    static PlacedBlocks placed() {
        return placed;
    }

    /** What each player had on screen when they last asked (server thread only). */
    private static final Map<UUID, Vision.Snapshot> views = new HashMap<>();

    static Vision.Snapshot view(UUID player) {
        return views.get(player);
    }

    /** The second system block: the guide's notes and the mod list. */
    static String reference(GuideText.Guide guide) {
        return "The Create Galore Field Guide follows as compact notes: every fact of the guide, "
                + "written once, one block per entry headed '## <entry id> | <entry name>' (a section that is sent in full "
                + "instead uses '--- <entry name> (entry <entry id>) ---'). Then every mod on this server.\n\n"
                + guide.notes() + "\n\n=== Mods on this server (mod id: name version) ===\n" + GuideText.mods();
    }

    /** Takes in what a player sees now, as a question does (the casebook's stand-in player asks without a client). */
    static void see(ServerPlayer player) {
        views.put(player.getUUID(), Vision.capture(player, 70, 16 / 9f, placed));
    }

    private static void onStarted(ServerStartedEvent event) {
        MinecraftServer server = event.getServer();
        if (!FMLEnvironment.dist.isDedicatedServer()) {
            offNotice = NOTICE_NOT_DEDICATED;
            return;
        }
        storage = new TouchedStorage(server.getWorldPath(LevelResource.ROOT).resolve("create_galore_field_guide_ai"));
        placed = new PlacedBlocks(server.getWorldPath(LevelResource.ROOT).resolve("create_galore_field_guide_ai"));
        GuideAiSettings settings = GuideAiSettings.load();
        if (settings == null) {
            offNotice = NOTICE_OFF;
            LOG.info("Field Guide voice is off (no key saved for it; the updater asks at server start)");
            return;
        }
        GuideText.Guide guide = GuideText.load(server.getResourceManager());
        if (guide.notes().length() < 1000) {
            offNotice = "The book's voice is off: the server couldn't read the Field Guide.";
            LOG.warn("Field Guide voice: the Field Guide text is missing ({} characters); staying off", guide.notes().length());
            return;
        }
        if (!guide.fullSections().isEmpty()) {
            LOG.warn("Field Guide voice: the AI notes of {} are missing or older than their entries, so those sections go to "
                    + "the voice in full (tools/guide_digest.py --check says what to update)", guide.fullSections());
        }
        JsonArray system = new JsonArray();
        system.add(textBlock(GuideText.PERSONA));
        JsonObject reference = textBlock(reference(guide));
        // One cache entry for persona, tools and guide, kept for an hour so both players' questions reuse it.
        JsonObject cache = new JsonObject();
        cache.addProperty("type", "ephemeral");
        cache.addProperty("ttl", "1h");
        reference.add("cache_control", cache);
        system.add(reference);
        // Room for both players to have three pages being written at once.
        ExecutorService workers = Executors.newFixedThreadPool(2 * MAX_AT_ONCE, r -> {
            Thread t = new Thread(r, "Field Guide voice");
            t.setDaemon(true);
            return t;
        });
        live = new Live(server, settings, new AnthropicClient(settings.apiUrl, settings.key())::stream, system, WorldTools.definitions(),
                settings.webSearch ? webTools() : new JsonArray(), new ThreadStore(server.getWorldPath(LevelResource.ROOT)
                .resolve("create_galore_field_guide_ai")), workers);
        Creatures.warmUp(server);
        LOG.info("Field Guide voice is on: {} at {} effort, guide notes {} characters (the full guide is {}), web search {}",
                settings.model, settings.effort, guide.notes().length(), guide.full(), settings.webSearch ? "on" : "off");
    }

    private static void onStopping(ServerStoppingEvent event) {
        TouchedStorage s = storage;
        storage = null;
        if (s != null) s.save();
        PlacedBlocks p = placed;
        placed = null;
        if (p != null) p.save();
        views.clear();
        viewing.clear();
        writing.clear();
        Live l = live;
        live = null;
        if (l != null) l.workers.shutdownNow();
        synchronized (pending) {
            pending.clear();
        }
    }

    private static JsonObject textBlock(String text) {
        JsonObject o = new JsonObject();
        o.addProperty("type", "text");
        o.addProperty("text", text);
        return o;
    }

    /** Web search and fetch, limited to Modrinth, the Minecraft wiki and each mod's own page; sorted so the cache holds. */
    private static JsonArray webTools() {
        Set<String> domains = new TreeSet<>(List.of("modrinth.com", "minecraft.wiki"));
        Set<String> skip = Set.of("discord.gg", "discord.com", "youtube.com", "youtu.be", "patreon.com", "ko-fi.com", "twitter.com",
                "x.com", "curseforge.com", "www.curseforge.com", "legacy.curseforge.com", "reddit.com", "twitch.tv", "paypal.com");
        ModList.get().getMods().forEach(m -> m.getModURL().map(URL::getHost).ifPresent(host -> {
            String h = host.toLowerCase(Locale.ROOT);
            if (h.startsWith("www.")) h = h.substring(4);
            if (!h.matches("[a-z0-9.-]{3,80}") || !h.contains(".") || skip.contains(h)) return;
            domains.add(h);
        }));
        JsonArray allowed = new JsonArray();
        domains.stream().limit(60).forEach(allowed::add);
        JsonArray tools = new JsonArray();
        JsonObject search = new JsonObject();
        search.addProperty("type", "web_search_20260209");
        search.addProperty("name", "web_search");
        search.addProperty("max_uses", 2);
        search.add("allowed_domains", allowed);
        tools.add(search);
        JsonObject fetch = new JsonObject();
        fetch.addProperty("type", "web_fetch_20260209");
        fetch.addProperty("name", "web_fetch");
        fetch.addProperty("max_uses", 2);
        fetch.add("allowed_domains", allowed.deepCopy());
        tools.add(fetch);
        return tools;
    }

    // ---------- requests from the book screen (server thread) ----------

    static void handle(GuideAiNet.Request request, Player sender) {
        if (!(sender instanceof ServerPlayer player)) return;
        if (request.action() != GuideAiNet.AWAY && !REQUESTS.tryAcquire(player.getUUID())) return;
        Live l = live;
        if (l == null) {
            send(player, new GuideAiNet.Pages(false, offNotice, List.of(), List.of()));
            return;
        }
        ThreadStore.Book book = l.store.book(player.getUUID());
        UUID id = player.getUUID();
        switch (request.action()) {
            case GuideAiNet.LIST -> {
                viewing.remove(id);
                sendPages(player, book, "");
            }
            case GuideAiNet.AWAY -> viewing.remove(id);
            case GuideAiNet.OPEN -> {
                ThreadStore.Page page = book.page(request.pageId());
                if (page == null) {
                    viewing.remove(id);
                    sendPages(player, book, "That page is gone.");
                } else {
                    viewing.put(id, page.id);
                    if (page.unread) {
                        page.unread = false;
                        l.store.save(id);
                    }
                    sendView(player, page, "");
                    catchUp(player, page);
                }
            }
            case GuideAiNet.DELETE -> {
                ThreadStore.Page page = book.page(request.pageId());
                if (page != null && !isPending(id, page.id)) {
                    book.pages.remove(page);
                    l.store.save(id);
                }
                sendPages(player, book, "");
            }
            case GuideAiNet.ASK -> ask(l, player, book, request.pageId(), request.text(), request.fov(), request.aspect(), request.ticket(),
                    request.folder());
            case GuideAiNet.SAVE -> save(l, player, book, request.pageId(), request.text());
            case GuideAiNet.PIN, GuideAiNet.RENAME, GuideAiNet.MOVE, GuideAiNet.FOLDER_NEW, GuideAiNet.FOLDER_RENAME, GuideAiNet.FOLDER_DELETE -> {
                String notice = arrange(book, request.action(), request.pageId(), request.text());
                l.store.save(id);
                sendPages(player, book, notice);
            }
            default -> {
            }
        }
    }

    /** Pins, titles and folders; returns the line to show over the list when it can't be done, else "". */
    private static String arrange(ThreadStore.Book book, int action, String target, String text) {
        String full = "Your book keeps up to " + ThreadStore.MAX_KEPT + " pages pinned or in folders. Unpin or move one out first.";
        ThreadStore.Page page = book.page(target);
        ThreadStore.Folder folder = book.folder(target);
        // A page being kept for the first time needs room among the kept ones; saved drawings have a limit of their own.
        boolean room = page == null || page.kept() || page.kind != ThreadStore.KIND_CHAT || ThreadStore.kept(book) < ThreadStore.MAX_KEPT;
        switch (action) {
            case GuideAiNet.PIN -> {
                if (page == null) return "That page is gone.";
                if (!text.isEmpty() && !room) return full;
                page.pinned = !text.isEmpty();
            }
            case GuideAiNet.RENAME -> {
                if (page == null) return "That page is gone.";
                String title = name(text, GuideAiNet.MAX_TITLE);
                if (!title.isEmpty()) page.title = title;
            }
            case GuideAiNet.MOVE -> {
                if (page == null) return "That page is gone.";
                if (!text.isEmpty() && book.folder(text) == null) return "That folder is gone.";
                if (!text.isEmpty() && !room) return full;
                page.folder = text;
            }
            case GuideAiNet.FOLDER_NEW -> {
                String title = name(text, GuideAiNet.MAX_FOLDER_NAME);
                if (title.isEmpty()) return "";
                if (book.folders.size() >= ThreadStore.MAX_FOLDERS)
                    return "Your book holds " + ThreadStore.MAX_FOLDERS + " folders. Tear one out to make another.";
                if (!room) return full;
                ThreadStore.Folder made = ThreadStore.newFolder(book, title);
                if (page != null) page.folder = made.id;
            }
            case GuideAiNet.FOLDER_RENAME -> {
                if (folder == null) return "That folder is gone.";
                String title = name(text, GuideAiNet.MAX_FOLDER_NAME);
                if (!title.isEmpty()) folder.name = title;
            }
            case GuideAiNet.FOLDER_DELETE -> {
                if (folder != null) ThreadStore.removeFolder(book, folder);
            }
            default -> {
            }
        }
        return "";
    }

    /** A title the player typed, on one line and without control or formatting characters. */
    private static String name(String raw, int max) {
        return GuideAiNet.clip(raw.replaceAll("[\\p{Cntrl}\u00a7]", " ").replaceAll("\\s+", " ").strip(), max).strip();
    }

    private static void ask(Live l, ServerPlayer player, ThreadStore.Book book, String pageId, String rawQuestion, int fov, float aspect,
                            String ticket, String folder) {
        UUID id = player.getUUID();
        String question = GuideAiNet.clip(rawQuestion.replaceAll("[\\p{Cntrl}&&[^\n]]", " ").strip(), GuideAiNet.MAX_QUESTION);
        ThreadStore.Page page = pageId.isEmpty() ? null : book.page(pageId);
        if (question.isEmpty()) {
            if (page != null) sendView(player, page, "");
            return;
        }
        if (!pageId.isEmpty() && page == null) {
            sendPages(player, book, "That page is gone.");
            return;
        }
        // The answer to a card belongs to the request it was asked about: no wait, and not another of the day's questions.
        // The book can't answer a card with a card, so one question never buys more than one of these.
        boolean answersCard = page != null && Cards.justAsked(page.entries);
        String refusal = null;
        long now = System.currentTimeMillis();
        String today = LocalDate.now().toString();
        if (!today.equals(book.day)) {
            book.day = today;
            book.askedToday = 0;
        }
        if (!today.equals(serverDay)) {
            serverDay = today;
            serverAskedToday = 0;
        }
        if (page != null && isPending(id, page.id)) refusal = "The book is still writing its answer on this page.";
        else if (pendingCount(id) >= MAX_AT_ONCE)
            refusal = "The book is already writing " + MAX_AT_ONCE + " answers for you. Ask again when one of them is done.";
        else if (!answersCard && lastAsked.containsKey(id) && now - lastAsked.get(id) < l.settings.cooldownSeconds * 1000L)
            refusal = "Give the book a few seconds between questions.";
        else if (!player.hasPermissions(l.settings.minPermission))
            refusal = "On this server only operators can ask the book.";
        else if (!answersCard && serverAskedToday >= l.settings.serverDailyQuestions)
            refusal = "The book has answered all the questions this server allows for today. It can answer again tomorrow.";
        else if (!answersCard && book.askedToday >= l.settings.dailyQuestions)
            refusal = "The book has answered " + l.settings.dailyQuestions + " of your questions today and needs to rest until tomorrow.";
        else if (page != null && page.kind != ThreadStore.KIND_CHAT)
            refusal = "This page keeps a saved drawing. Start a new page to ask.";
        else if (page != null && page.questions >= ThreadStore.MAX_QUESTIONS)
            refusal = "This page is full. Start a new page to keep asking.";
        if (refusal != null) {
            if (page != null) sendView(player, page, refusal);
            else sendPages(player, book, refusal);
            return;
        }
        boolean fresh = page == null;
        if (page == null) {
            // Started from inside a folder, it goes in there while there is room to keep it.
            boolean fits = ThreadStore.kept(book) < ThreadStore.MAX_KEPT;
            page = l.store.newPage(book, GuideAiNet.clip(question.replace('\n', ' '), GuideAiNet.MAX_TITLE), ThreadStore.KIND_CHAT);
            if (fits && book.folder(folder) != null) page.folder = folder;
        }
        boolean cardOpen = Cards.open(page.entries);
        ThreadStore.touch(book, page);
        page.entries.add(new GuideAiNet.Entry(GuideAiNet.WHO_PLAYER, question));
        page.unread = false;
        if (!answersCard) {
            book.askedToday++;
            serverAskedToday++;
        }
        lastAsked.put(id, now);
        synchronized (pending) {
            pending.computeIfAbsent(id, k -> new HashSet<>()).add(page.id);
        }
        writing.put(page.id, new Writing());
        viewing.put(id, page.id);
        l.store.save(id);
        // What is on their screen right now; the book reads it only if it calls get_view.
        try {
            views.put(id, Vision.capture(player, fov, aspect, placed));
        } catch (RuntimeException e) {
            views.remove(id);
            LOG.warn("Field Guide voice: couldn't take in what {} sees ({})", player.getGameProfile().getName(), e.toString());
        }
        sendView(player, page, "", fresh ? GuideAiNet.clip(ticket, 64) : "");

        // The API sees the conversation so far plus this question; the page only keeps it once it has an answer.
        JsonArray messages = page.messages.deepCopy();
        unbindThinking(messages);
        // What the book can tell about them now goes with the question, so it starts from their situation.
        String snapshot;
        try {
            snapshot = PlayerSnapshot.of(player, l.server);
        } catch (RuntimeException | LinkageError e) {
            snapshot = "";
            LOG.warn("Field Guide voice: couldn't sum up {} for the book ({})", player.getGameProfile().getName(), e.toString());
        }
        say(messages, player.getGameProfile().getName() + (cardOpen ? " answers your card: " : " asks: ") + question
                + (snapshot.isEmpty() ? "" : "\n\n" + snapshot));
        String playerName = player.getGameProfile().getName();
        ThreadStore.Page target = page;
        l.workers.execute(() -> {
            Outcome outcome;
            try {
                outcome = converse(l, id, target.id, messages, !cardOpen);
            } catch (InterruptedException e) {
                return; // server stopping
            } catch (RuntimeException e) {
                LOG.warn("Field Guide voice: answering {} failed", playerName, e);
                outcome = Outcome.failed("The book lost its train of thought (an error on the server). Try again.");
            }
            Outcome done = outcome;
            l.server.execute(() -> finish(l, id, target, messages, done));
        });
    }

    /** The player's words as the next user turn; after a card they join the turn that holds its tool result. */
    private static void say(JsonArray messages, String text) {
        JsonObject last = messages.isEmpty() ? null : messages.get(messages.size() - 1).getAsJsonObject();
        if (last != null && GuideText.string(last, "role").equals("user")) {
            addText(last, text);
            return;
        }
        JsonObject user = new JsonObject();
        user.addProperty("role", "user");
        user.addProperty("content", text);
        messages.add(user);
    }

    private static void finish(Live l, UUID id, ThreadStore.Page page, JsonArray messages, Outcome outcome) {
        synchronized (pending) {
            Set<String> mine = pending.get(id);
            if (mine != null) {
                mine.remove(page.id);
                if (mine.isEmpty()) pending.remove(id);
            }
        }
        writing.remove(page.id);
        if (live != l) return;
        if (outcome.answer != null) {
            if (outcome.card == null || !outcome.answer.isBlank() || !outcome.diagrams.isEmpty())
                page.entries.add(new GuideAiNet.Entry(GuideAiNet.WHO_BOOK, GuideAiNet.clipText(outcome.answer)));
            for (String d : outcome.diagrams) page.entries.add(new GuideAiNet.Entry(GuideAiNet.WHO_DIAGRAM, d));
            if (outcome.keep) {
                dropPictures(messages);
                page.messages = messages;
                // A card is half an answer: the page counts the question once it is answered.
                if (outcome.card == null) page.questions++;
            }
        }
        if (outcome.note != null) page.entries.add(new GuideAiNet.Entry(GuideAiNet.WHO_NOTE, outcome.note));
        if (outcome.card != null) page.entries.add(new GuideAiNet.Entry(GuideAiNet.WHO_CARD, outcome.card));
        if (outcome.answer != null && outcome.card == null && page.questions == ThreadStore.SUGGEST_NEW_PAGE)
            page.entries.add(new GuideAiNet.Entry(GuideAiNet.WHO_NOTE, "This page is getting long. A new page answers faster and "
                    + "costs less; the book still knows the whole guide there."));
        ThreadStore.Book book = l.store.book(id);
        ThreadStore.touch(book, page);
        // Unread until they open it, unless it is the page they have open now.
        boolean open = page.id.equals(viewing.get(id));
        page.unread = !open && book.pages.contains(page);
        l.store.save(id);
        ServerPlayer player = l.server.getPlayerList().getPlayer(id);
        if (player == null || !book.pages.contains(page)) return;
        redesigned(player, book, page, outcome.diagrams);
        if (outcome.answer != null && outcome.diagrams.isEmpty()) dev.creategalore.bridge.trial.Trials.answered(player, chat(page), outcome.answer);
        send(player, new GuideAiNet.Answered(page.id, GuideAiNet.clip(page.title, 64), outcome.answer != null, outcome.card != null));
        if (open) sendView(player, page, "");
        else if (!viewing.containsKey(id)) sendPages(player, book, "");
    }

    // ---------- trying a build out (trial/Trials), server thread ----------

    /** A build a player may try out: its conversation, its structure file, whether that chat is paid for and what the Book said about it. */
    public record Offer(String chat, String title, net.minecraft.nbt.CompoundTag structure, boolean paid, String words) {
    }

    /** The model with this key on one of the player's pages, or null. */
    public static Offer offer(ServerPlayer player, String pageId, String key) {
        Live l = live;
        if (l == null) return null;
        ThreadStore.Book book = l.store.book(player.getUUID());
        ThreadStore.Page page = book.page(pageId);
        if (page == null) return null;
        for (GuideAiNet.Entry e : page.entries)
            if (e.who() == GuideAiNet.WHO_DIAGRAM && GuideAiNet.drawingKey(e.text()).equals(key)) return offer(book, page, e.text());
        return null;
    }

    private static Offer offer(ThreadStore.Book book, ThreadStore.Page page, String json) {
        try {
            JsonObject model = com.google.gson.JsonParser.parseString(json).getAsJsonObject();
            net.minecraft.nbt.CompoundTag structure = Models.isModel(model) ? ModelSchematic.of(model) : null;
            String chat = chat(page), title = GuideText.string(model, "title").strip();
            return structure == null ? null : new Offer(chat, title.isEmpty() ? page.title : title, structure, book.tried.contains(chat),
                    words(book.page(chat) == null ? page : book.page(chat), json));
        } catch (RuntimeException e) {
            LOG.warn("Field Guide voice: a model couldn't be read to try it out ({})", e.toString());
            return null;
        }
    }

    /** The Book's own words about a model: the answer it came with, and what was said after it until the next model. */
    private static String words(ThreadStore.Page page, String json) {
        int at = -1;
        for (int i = 0; i < page.entries.size(); i++)
            if (page.entries.get(i).who() == GuideAiNet.WHO_DIAGRAM && page.entries.get(i).text().equals(json)) at = i;
        if (at < 0) return "";
        int from = at, to = at + 1;
        while (from > 0 && page.entries.get(from - 1).who() != GuideAiNet.WHO_PLAYER) from--;
        while (to < page.entries.size() && page.entries.get(to).who() != GuideAiNet.WHO_DIAGRAM) to++;
        // The words of the next model's own answer stand before it.
        if (to < page.entries.size()) while (to > at + 1 && page.entries.get(to - 1).who() != GuideAiNet.WHO_PLAYER) to--;
        StringBuilder out = new StringBuilder();
        for (GuideAiNet.Entry e : page.entries.subList(from, to)) if (e.who() == GuideAiNet.WHO_BOOK) out.append(e.text()).append('\n');
        return out.toString();
    }

    /** The conversation a page belongs to: a saved model counts as part of the one it came from. */
    private static String chat(ThreadStore.Page page) {
        return page.kind == ThreadStore.KIND_CHAT || page.from.isEmpty() ? page.id : page.from;
    }

    /** An answer with a new model, for a player who is trying out an earlier one from the same conversation. */
    private static void redesigned(ServerPlayer player, ThreadStore.Book book, ThreadStore.Page page, List<String> diagrams) {
        if (!dev.creategalore.bridge.trial.Trials.inside(player)) return;
        for (int i = diagrams.size() - 1; i >= 0; i--) {
            if (!diagrams.get(i).startsWith("{\"type\":\"model\"")) continue;
            Offer offer = offer(book, page, diagrams.get(i));
            if (offer != null) dev.creategalore.bridge.trial.Trials.redesigned(player, offer);
            return;
        }
    }

    /** Remembers that a conversation's builds are paid for. */
    public static void pay(UUID player, String chat) {
        Live l = live;
        if (l == null) return;
        l.store.book(player).tried.add(chat);
        l.store.save(player);
    }

    /** The player's pages whose builds are paid for: conversations, and what was saved from them. */
    public static List<String> paid(UUID player) {
        Live l = live;
        if (l == null) return List.of();
        ThreadStore.Book book = l.store.book(player);
        List<String> out = new ArrayList<>();
        for (ThreadStore.Page p : book.pages) if (book.tried.contains(chat(p))) out.add(p.id);
        return out;
    }

    /** Whether the player has a page of the book open now. */
    public static boolean reading(UUID player) {
        return viewing.containsKey(player);
    }

    /** Whether the player stands on a Sable ship. */
    public static boolean onShip(ServerPlayer player) {
        return Ships.carries(player);
    }

    /** Takes every ship out of a test world. */
    public static void clearShips(net.minecraft.server.level.ServerLevel level) {
        Ships.remove(level, Ships.ids(level), null);
    }

    /** Opening a page the book is writing on: what it has written so far, as the live packets would have brought it. */
    private static void catchUp(ServerPlayer player, ThreadStore.Page page) {
        Writing w = writing.get(page.id);
        if (w == null) return;
        send(player, new GuideAiNet.Live(page.id, true, w.text.toString(), w.status, ""));
        for (String d : w.diagrams) send(player, new GuideAiNet.Live(page.id, false, "", w.status, d));
    }

    /** Copies a drawing or model from a page onto a new page of its own, so the player can find it again. */
    private static void save(Live l, ServerPlayer player, ThreadStore.Book book, String pageId, String key) {
        ThreadStore.Page page = book.page(pageId);
        if (page == null) {
            sendPages(player, book, "That page is gone.");
            return;
        }
        String found = null;
        for (GuideAiNet.Entry e : page.entries)
            if (e.who() == GuideAiNet.WHO_DIAGRAM && GuideAiNet.drawingKey(e.text()).equals(key)) found = e.text();
        String json = found;
        if (json == null || page.kind != ThreadStore.KIND_CHAT) {
            sendView(player, page, "");
            return;
        }
        for (ThreadStore.Page p : book.pages) {
            if (p.kind != ThreadStore.KIND_CHAT && p.entries.stream().anyMatch(e -> e.who() == GuideAiNet.WHO_DIAGRAM && e.text().equals(json))) {
                sendView(player, page, "Already saved as \"" + p.title + "\" in your pages.");
                return;
            }
        }
        if (ThreadStore.saved(book) >= ThreadStore.MAX_SAVED) {
            sendView(player, page, "Your book holds " + ThreadStore.MAX_SAVED + " saved drawings. Tear one out to save another.");
            return;
        }
        boolean model;
        String name;
        try {
            JsonObject o = com.google.gson.JsonParser.parseString(json).getAsJsonObject();
            model = Models.isModel(o);
            name = GuideText.string(o, "title").strip();
        } catch (RuntimeException e) {
            model = false;
            name = "";
        }
        if (name.isEmpty()) name = model ? "A model" : "A drawing";
        ThreadStore.Page saved = l.store.newPage(book, GuideAiNet.clip(name, 60), model ? ThreadStore.KIND_MODEL : ThreadStore.KIND_DRAWING);
        saved.from = page.id;
        saved.entries.add(new GuideAiNet.Entry(GuideAiNet.WHO_NOTE, "Saved from the page \"" + page.title + "\"."));
        saved.entries.add(new GuideAiNet.Entry(GuideAiNet.WHO_DIAGRAM, json));
        l.store.save(player.getUUID());
        sendView(player, page, "Saved as its own page, \"" + saved.title + "\". Find it under All pages.");
    }

    private static boolean isPending(UUID id, String pageId) {
        synchronized (pending) {
            Set<String> mine = pending.get(id);
            return mine != null && mine.contains(pageId);
        }
    }

    private static int pendingCount(UUID id) {
        synchronized (pending) {
            Set<String> mine = pending.get(id);
            return mine == null ? 0 : mine.size();
        }
    }

    private static void sendPages(ServerPlayer player, ThreadStore.Book book, String notice) {
        List<GuideAiNet.Summary> list = new ArrayList<>();
        for (ThreadStore.Page p : book.pages)
            list.add(new GuideAiNet.Summary(p.id, GuideAiNet.clip(p.title, 64), p.questions, p.updated, p.kind,
                    isPending(player.getUUID(), p.id), p.unread, Cards.open(p.entries), p.pinned, p.folder));
        List<GuideAiNet.Folder> folders = new ArrayList<>();
        for (ThreadStore.Folder f : book.folders) folders.add(new GuideAiNet.Folder(f.id, f.name));
        send(player, new GuideAiNet.Pages(true, notice, list, folders));
    }

    private static void sendView(ServerPlayer player, ThreadStore.Page page, String notice) {
        sendView(player, page, notice, "");
    }

    /** ticket: the one the screen sent with the first question of a new page, so it knows this page is that one. */
    private static void sendView(ServerPlayer player, ThreadStore.Page page, String notice, String ticket) {
        // The newest entries that fit in one packet (models make pages heavy; the game drops a player over a packet too large).
        int from = page.entries.size(), bytes = 0;
        while (from > 0 && page.entries.size() - from < 500) {
            int size = page.entries.get(from - 1).text().getBytes(java.nio.charset.StandardCharsets.UTF_8).length + 16;
            if (bytes + size > VIEW_BUDGET) break;
            bytes += size;
            from--;
        }
        List<GuideAiNet.Entry> entries = new ArrayList<>(page.entries.subList(from, page.entries.size()));
        // Drawings belong to the answer before them; don't start on one whose answer was cut off.
        while (!entries.isEmpty() && entries.get(0).who() == GuideAiNet.WHO_DIAGRAM && from > 0) {
            entries.remove(0);
            from++;
        }
        if (from > 0) entries.add(0, new GuideAiNet.Entry(GuideAiNet.WHO_NOTE, "Earlier questions on this page are too long to show here."));
        if (notice.isEmpty() && page.kind == ThreadStore.KIND_CHAT && page.edition < ThreadStore.EDITION && !page.entries.isEmpty())
            notice = "This page is from an older edition of the book. You can keep asking here; start a new page for the "
                    + "newest features.";
        send(player, new GuideAiNet.View(page.id, GuideAiNet.clip(page.title, 64), List.copyOf(entries), isPending(player.getUUID(), page.id),
                notice, page.kind, ticket));
    }

    /** Bytes of page text per view packet, well under the game's 1 MiB limit for one packet. */
    private static final int VIEW_BUDGET = 700_000;

    private static void send(ServerPlayer player, net.minecraft.network.protocol.common.custom.CustomPacketPayload payload) {
        if (player.connection != null && player.connection.hasChannel(payload.type())) PacketDistributor.sendToPlayer(player, payload);
    }

    // ---------- the conversation with the API (worker thread) ----------

    /**
     * What came of a question: the text to show, its drawings, a note under it, whether it joins the page's history, and
     * the card of choices it ends with when the book asks instead of answering (else null).
     */
    private record Outcome(String answer, List<String> diagrams, String note, boolean keep, String card) {
        Outcome(String answer, List<String> diagrams, String note, boolean keep) {
            this(answer, diagrams, note, keep, null);
        }

        static Outcome failed(String note) {
            return new Outcome(null, List.of(), note, false);
        }
    }

    /**
     * Sends the answer to the book as it is written: text in small batches (a few a second, so the screen can type it
     * out), what the book is doing while it calls tools, and each drawing as it is made. Called from the worker thread;
     * the packets go out from the server thread.
     */
    private static final class Streamer implements AnthropicClient.Listener {
        private final Live l;
        private final UUID player;
        private final String pageId;
        private final StringBuilder text = new StringBuilder();
        private boolean reset = true;
        private String status = "thinking";
        private long lastSent;

        Streamer(Live l, UUID player, String pageId) {
            this.l = l;
            this.player = player;
            this.pageId = pageId;
        }

        /** A new round: whatever the book wrote before calling its tools is replaced by what comes next. */
        void newRound() {
            text.setLength(0);
            reset = true;
            status = "thinking";
            flush("");
        }

        void status(String s) {
            status = s;
            flush("");
        }

        void diagram(String json) {
            flush(json);
        }

        @Override
        public void blockStart(JsonObject block) {
            String type = GuideText.string(block, "type");
            if (type.equals("tool_use") || type.equals("server_tool_use")) status(GuideText.string(block, "name"));
            else if (type.equals("thinking") || type.equals("redacted_thinking")) status("thinking");
            else if (type.equals("text") && !status.equals("writing")) status("writing");
        }

        @Override
        public void text(String delta) {
            text.append(delta);
            if (System.currentTimeMillis() - lastSent >= 120) flush("");
        }

        void flush(String diagram) {
            String chunk = text.toString();
            text.setLength(0);
            boolean r = reset;
            reset = false;
            lastSent = System.currentTimeMillis();
            GuideAiNet.Live packet = new GuideAiNet.Live(pageId, r, chunk, status, diagram);
            l.server.execute(() -> {
                Writing w = writing.get(pageId);
                if (w != null) {
                    // A new round starts the text over but keeps the drawings made so far (they are part of the answer).
                    if (r) w.text.setLength(0);
                    w.text.append(chunk);
                    w.status = packet.status();
                    if (!diagram.isEmpty()) w.diagrams.add(diagram);
                }
                ServerPlayer p = l.server.getPlayerList().getPlayer(player);
                // Only to the page they have open; the others catch up when opened.
                if (p != null && pageId.equals(viewing.get(player))) send(p, packet);
            });
        }
    }

    /** The card of choices of one answer: whether the book may still put one up, and the one it did. */
    private static final class Asking {
        final boolean allowed;
        String card;

        Asking(boolean allowed) {
            this.allowed = allowed;
        }
    }

    /** mayAsk: whether the book may answer with a card of choices; not when the player has just answered one. */
    private static Outcome converse(Live l, UUID playerId, String pageId, JsonArray messages, boolean mayAsk)
            throws InterruptedException {
        Asking asking = new Asking(mayAsk);
        Usage usage = new Usage();
        StringBuilder note = new StringBuilder();
        List<String> diagrams = new ArrayList<>();
        // Every model built for this answer, so the next version can start from one (build_model's from_draft).
        List<Models.Draft> drafts = new ArrayList<>();
        // The kinds of build whose design brief this answer already got (build_model hands each over once).
        Set<String> briefs = new HashSet<>();
        // A page that already copied or read a build of the player's stays about that build (no finished design in its place).
        if (ownBuildEarlier(messages)) briefs.add(Models.OWN_BUILD);
        Streamer streamer = new Streamer(l, playerId, pageId);
        boolean audited = false;
        // Turns that ended with nothing for the player, each taken back and asked again (see unanswered).
        int retakes = 0;
        // After a turn spent its whole output before answering: think less for the rest of this answer.
        boolean tight = false;
        // Turns thrown away because a tool call never fitted its schema (see schema_enforcement_failed).
        int misfits = 0;
        // Where the API runs code for the web tools; sent back so a paused or waiting lookup carries on where it was.
        String[] container = {""};
        int[] lastProblems = {0};
        int limit = MAX_ROUNDS;
        try {
            for (int round = 1; ; round++) {
                // Past the limit only for the extra rounds that ask an empty answer to be written.
                boolean last = round >= limit;
                if (round > 1) streamer.newRound();
                JsonObject response = call(l, messages, last, tight, container, streamer);
                logDropped(response);
                if (response.has("container") && response.get("container").isJsonObject())
                    container[0] = GuideText.string(response.getAsJsonObject("container"), "id");
                streamer.flush("");
                usage.add(response);
                JsonArray content = response.has("content") ? response.getAsJsonArray("content") : new JsonArray();
                String stop = GuideText.string(response, "stop_reason");
                if (stop.equals("refusal")) {
                    usage.log(playerId, round, "refused");
                    return new Outcome("The book would rather not answer that one. Ask it something else about the pack.", List.of(), null, false);
                }
                if (stop.equals("schema_enforcement_failed")) {
                    // The turn didn't fit a tool's schema: none of it counts and none of its calls may run. The same
                    // question again usually works; after that the tools close, which leaves no schema to miss.
                    LOG.warn("Field Guide voice: round {} didn't fit a tool's schema (blocks: {}); asking again", round, blockTypes(content));
                    if (last || misfits > MAX_MISFITS) {
                        usage.log(playerId, round, stop);
                        return new Outcome(diagrams.isEmpty() ? NOTHING_WRITTEN : ONLY_DRAWN, List.copyOf(diagrams), null, false);
                    }
                    if (++misfits > MAX_MISFITS || limit - round <= 1) {
                        backToQuestion(messages, WRAP_UP);
                        round = Math.max(round, limit - 1);
                    }
                    continue;
                }
                JsonObject assistant = new JsonObject();
                assistant.addProperty("role", "assistant");
                assistant.add("content", content);
                messages.add(assistant);
                switch (stop) {
                    case "tool_use" -> {
                        if (last) {
                            note.append("The book ran out of time looking things up. ");
                            usage.log(playerId, round, "rounds");
                            // Its tool calls have no results, which the API refuses on the page's next question.
                            return finishText(messages, diagrams, note, false);
                        }
                        JsonObject results = toolResults(l, playerId, content, diagrams, drafts, briefs, lastProblems, asking, streamer);
                        messages.add(results);
                        if (asking.card != null) {
                            // The player's turn: their choice joins these results, so no web lookup may be left waiting.
                            dropWaiting(messages);
                            usage.log(playerId, round, "card");
                            return new Outcome(text(content), List.copyOf(diagrams), null, true, asking.card);
                        }
                        if (limit < DESIGN_ROUNDS && calls(content, "build_model")) limit = DESIGN_ROUNDS;
                        int left = limit - round - 1;
                        if (left == 0) {
                            dropWaiting(messages);
                            addText(results, WRAP_UP);
                        } else if (!waiting(messages).isEmpty()) {
                            // A web lookup called next to these tools runs once their results are back. Any text after the
                            // results would end the turn with that lookup open, and the API refuses that.
                        } else if (!drafts.isEmpty() || left <= 3) addText(results, state(drafts.size(), lastProblems[0], diagrams.size(), left));
                    }
                    case "pause_turn" -> {
                        // A long web search paused the turn; sending the conversation back lets it carry on.
                    }
                    case "max_tokens" -> {
                        if (unanswered(content) && retakes < MAX_RETAKES) {
                            // The whole output went on thinking or on a tool call too big to finish, before a word of
                            // answer: the player would get nothing. Take the turn back and ask again, thinking less; the
                            // second time with the tools closed.
                            LOG.warn("Field Guide voice: round {} used its whole output ({} tokens) before answering (blocks: {}); "
                                    + "asking again", round, outputTokens(response), blockTypes(content));
                            retake(messages, retakes == 0 && limit - round > 2 ? OUT_OF_ROOM : OUT_OF_ROOM_CLOSED);
                            if (retakes++ > 0 || limit - round <= 2) round = Math.max(round, limit - 1);
                            tight = true;
                            continue;
                        }
                        note.append("The book ran out of page here; ask it to go on, or ask something narrower. ");
                        usage.log(playerId, round, stop);
                        if (unanswered(content)) {
                            // Nothing in it is an answer, and a cut-off tool call would make the page's next question fail.
                            messages.remove(messages.size() - 1);
                            return finishText(messages, diagrams, note, false);
                        }
                        return finishText(messages, diagrams, note, true);
                    }
                    case "model_context_window_exceeded" -> {
                        note.append("This page is too long for the book to keep in mind. Start a new page. ");
                        usage.log(playerId, round, stop);
                        return finishText(messages, diagrams, note, false);
                    }
                    default -> {
                        if (text(content).isEmpty() && retakes < MAX_RETAKES) {
                            // It stopped without writing anything (seen after a long run of drafts on the last, tool-less
                            // round). Take that turn back and ask, plainly, for the answer.
                            LOG.warn("Field Guide voice: round {} ended ({}) with no text (blocks: {}); asking for the answer",
                                    round, stop, blockTypes(content));
                            retake(messages, WRAP_UP_EMPTY);
                            retakes++;
                            round = Math.max(round, limit - 1);
                            continue;
                        }
                        // The answer's own words, checked once: a wrong id, recipe or diagram goes back to be rewritten.
                        if (!audited) {
                            audited = true;
                            String written = text(content);
                            List<String> issues;
                            try {
                                issues = l.server.submit(() -> AnswerAudit.check(written, List.copyOf(diagrams), l.server))
                                        .get(10, TimeUnit.SECONDS);
                            } catch (TimeoutException | java.util.concurrent.ExecutionException ex) {
                                issues = List.of();
                            }
                            if (!issues.isEmpty()) {
                                LOG.info("Field Guide voice: answer audit sent back {} issue(s): {}", issues.size(), issues);
                                JsonObject fix = new JsonObject();
                                fix.addProperty("role", "user");
                                fix.addProperty("content", "(Before this answer reaches the player: " + String.join("; ", issues)
                                        + ". Write the whole answer again with those fixed; everything else stays as it was.)");
                                messages.add(fix);
                                round = Math.max(round, limit - 1);
                                continue;
                            }
                        }
                        usage.log(playerId, round, stop);
                        return finishText(messages, diagrams, note, true);
                    }
                }
            }
        } catch (AnthropicClient.ApiException e) {
            LOG.warn("Field Guide voice: the API refused a request ({} {})", e.status, e.type);
            return Outcome.failed(e.getMessage());
        }
    }

    /** Turns that left the player nothing which are taken back and asked again, before the book gives up on the answer. */
    private static final int MAX_RETAKES = 2;

    /**
     * Whether a turn has left the player nothing to read: no text, or only a line before a tool call it never finished
     * (cut off by the output limit, so its call can't run and the line is no answer).
     */
    static boolean unanswered(JsonArray content) {
        if (text(content).isEmpty()) return true;
        for (int i = content.size() - 1; i >= 0; i--) {
            String type = content.get(i).isJsonObject() ? GuideText.string(content.get(i).getAsJsonObject(), "type") : "";
            if (type.equals("thinking") || type.equals("redacted_thinking")) continue;
            return !type.equals("text");
        }
        return true;
    }

    /** Resends of a turn that didn't fit a tool's schema, before the tools close. */
    private static final int MAX_MISFITS = 2;

    /** Takes the book's last turn back and adds why to the turn before it, so the next call writes it again. */
    private static void retake(JsonArray messages, String why) {
        messages.remove(messages.size() - 1);
        backToQuestion(messages, why);
    }

    /**
     * Adds a line to the last user turn. Turns of the book's after it (a web search that paused) go, since a line can't
     * follow them, and so does any web call still waiting to run, since text after it would leave it open.
     */
    private static void backToQuestion(JsonArray messages, String why) {
        while (GuideText.string(messages.get(messages.size() - 1).getAsJsonObject(), "role").equals("assistant"))
            messages.remove(messages.size() - 1);
        dropWaiting(messages);
        addText(messages.get(messages.size() - 1).getAsJsonObject(), why);
    }

    /**
     * The API's own tool calls (web search, web fetch, the code that filters them) with no result yet: called next to the
     * book's tools, they run when the book's results go back. The result comes in a later turn, matched by id.
     */
    private static Set<String> waiting(JsonArray messages) {
        Set<String> open = new HashSet<>(), done = new HashSet<>();
        for (JsonElement m : messages) {
            if (!m.getAsJsonObject().has("content") || !m.getAsJsonObject().get("content").isJsonArray()) continue;
            for (JsonElement e : m.getAsJsonObject().getAsJsonArray("content")) {
                if (!e.isJsonObject()) continue;
                JsonObject block = e.getAsJsonObject();
                if (GuideText.string(block, "type").equals("server_tool_use")) open.add(GuideText.string(block, "id"));
                else if (block.has("tool_use_id")) done.add(GuideText.string(block, "tool_use_id"));
            }
        }
        open.removeAll(done);
        return open;
    }

    /** Takes out the API's tool calls that never ran, with anything called from inside them. */
    private static void dropWaiting(JsonArray messages) {
        Set<String> gone = waiting(messages);
        if (gone.isEmpty()) return;
        for (JsonElement m : messages) {
            JsonObject o = m.getAsJsonObject();
            if (!GuideText.string(o, "role").equals("assistant") || !o.has("content") || !o.get("content").isJsonArray()) continue;
            JsonArray kept = new JsonArray();
            for (JsonElement e : o.getAsJsonArray("content")) {
                JsonObject block = e.getAsJsonObject();
                String caller = block.has("caller") && block.get("caller").isJsonObject()
                        ? GuideText.string(block.getAsJsonObject("caller"), "tool_id") : "";
                String id = GuideText.string(block, "id");
                if (gone.contains(caller) && !id.isEmpty()) gone.add(id);
                if (gone.contains(id) || gone.contains(caller) || gone.contains(GuideText.string(block, "tool_use_id"))) continue;
                kept.add(block);
            }
            o.add("content", kept);
        }
    }

    private static long outputTokens(JsonObject response) {
        try {
            return response.getAsJsonObject("usage").get("output_tokens").getAsLong();
        } catch (RuntimeException e) {
            return -1;
        }
    }

    /**
     * The casebook's replay of how an answer ends: the book's loop run against scripted API turns, with no model. Gives
     * what the player would read, the note under it, and how each call was asked (tools open or closed, effort). When it
     * ends with a card, reply is what the player answers it with, and the loop goes on from there.
     */
    static String replay(MinecraftServer server, String question, String reply, List<JsonObject> turns) throws InterruptedException {
        List<String> asked = new ArrayList<>();
        java.util.Iterator<JsonObject> next = turns.iterator();
        AnthropicClient.Api scripted = (body, listener) -> {
            asked.add((asked.size() + 1) + " tools " + (body.has("tool_choice") ? "closed" : "open") + ", effort "
                    + GuideText.string(body.getAsJsonObject("output_config"), "effort") + ", ends " + ending(body.getAsJsonArray("messages")));
            String refused = refusal(body.getAsJsonArray("messages"));
            if (refused != null) throw new AnthropicClient.ApiException(400, "invalid_request_error: " + refused, "REFUSED: " + refused);
            if (!next.hasNext()) throw new AnthropicClient.ApiException(0, "casebook", "(the case has no more turns)");
            return next.next().deepCopy();
        };
        Live l = new Live(server, GuideAiSettings.defaults(), scripted, new JsonArray(), WorldTools.definitions(), new JsonArray(),
                null, null);
        JsonArray messages = new JsonArray();
        say(messages, "Casebook asks: " + question);
        UUID tester = UUID.nameUUIDFromBytes("create_galore:casebook".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        Outcome o = converse(l, tester, "casebook", messages, true);
        String card = "";
        if (o.card() != null) {
            card = "CARD: " + o.card() + "\nBEFORE IT: " + o.answer() + "\n";
            if (!reply.isEmpty()) {
                say(messages, "Casebook answers your card: " + reply);
                o = converse(l, tester, "casebook", messages, false);
            }
        }
        return card + "ANSWER: " + (o.answer() == null || o.answer().isBlank() ? "(none)" : o.answer()) + "\nNOTE: "
                + (o.note() == null ? "(none)" : o.note()) + "\nKEPT: " + o.keep() + "\nCALLS: " + String.join("; ", asked);
    }

    /** The block types of the last turn sent, for the casebook ("user:tool_result,text"). */
    private static String ending(JsonArray messages) {
        JsonObject m = messages.get(messages.size() - 1).getAsJsonObject();
        return GuideText.string(m, "role") + ":" + (m.get("content").isJsonArray() ? blockTypes(m.getAsJsonArray("content")) : "text");
    }

    /**
     * The API's rules on tool calls and their results, for the casebook's replay: why it would refuse this conversation,
     * or null. Each of the book's calls needs its result in the next turn, results first; the API's own calls may wait
     * only while nothing but results follows them.
     */
    private static String refusal(JsonArray messages) {
        Set<String> open = waiting(messages);
        for (int i = 0; i < messages.size(); i++) {
            JsonObject m = messages.get(i).getAsJsonObject();
            if (!GuideText.string(m, "role").equals("assistant")) continue;
            JsonArray content = m.getAsJsonArray("content");
            if (content.isEmpty()) return "an assistant turn is empty";
            JsonArray next = i + 1 < messages.size() && messages.get(i + 1).getAsJsonObject().get("content").isJsonArray()
                    ? messages.get(i + 1).getAsJsonObject().getAsJsonArray("content") : new JsonArray();
            Set<String> results = new HashSet<>();
            boolean onlyResults = !next.isEmpty();
            for (JsonElement e : next) {
                if (!GuideText.string(e.getAsJsonObject(), "type").equals("tool_result")) onlyResults = false;
                else if (onlyResults) results.add(GuideText.string(e.getAsJsonObject(), "tool_use_id"));
            }
            for (JsonElement e : content) {
                String type = GuideText.string(e.getAsJsonObject(), "type"), id = GuideText.string(e.getAsJsonObject(), "id");
                if (type.equals("tool_use") && !results.contains(id)) return "tool_use ids were found without tool_result blocks";
                if (type.equals("server_tool_use") && open.contains(id) && i + 1 < messages.size()
                        && !(onlyResults && i + 2 == messages.size()))
                    return GuideText.string(e.getAsJsonObject(), "name") + " tool use was found without a corresponding result block";
            }
            if (i == messages.size() - 1 && open.isEmpty()
                    && !GuideText.string(content.get(content.size() - 1).getAsJsonObject(), "type").endsWith("_tool_result"))
                return "the conversation must end with a user message";
        }
        return null;
    }

    /** Where the answer stands after a round of tools: facts to steer by, in place of reminders. */
    private static String state(int models, int problems, int shown, int left) {
        StringBuilder out = new StringBuilder("(Where this answer stands: ");
        if (models > 0) out.append(models).append(models == 1 ? " model" : " models").append(" tried, the latest ")
                .append(problems == 0 ? "with no PROBLEM" : "with " + problems + (problems == 1 ? " PROBLEM" : " PROBLEMs") + " left")
                .append("; ");
        out.append(shown == 0 ? "nothing placed in the answer yet" : shown + " placed as [diagram 1" + (shown > 1 ? "] to [diagram " + shown : "") + "]")
                .append("; ").append(left).append(left == 1 ? " round" : " rounds").append(" of tools left.)");
        return out.toString();
    }

    /** Sent with the last round's tool results, when the tools close. */
    private static final String WRAP_UP = "(The tools are closed for this question now. Write your answer to the player from "
            + "what you have found. If a model or plan you worked on still fails a check, don't show it as finished: say "
            + "plainly what you couldn't get right and what the player would have to change or try. Models and drawings "
            + "already made can still go in with [diagram N].)";
    /** Sent once when a turn ends with no text at all. */
    private static final String WRAP_UP_EMPTY = "(Your last turn had no text, so the player saw no answer. Write the answer "
            + "to their question now, in words, from what you have found. If you couldn't make something work, say what "
            + "you tried, what stopped it, and what the player can do instead.)";

    /** Sent when a turn used its whole output before writing any answer, with rounds of tools still to come. */
    private static final String OUT_OF_ROOM = "(Your last turn used up the whole page, the output limit, before any answer "
            + "was written, so the player saw nothing. Think less and work in smaller steps: a big build goes in parts, "
            + "one model or from_draft change at a time. Then write the answer.)";
    /** The same, when the tools close with it. */
    private static final String OUT_OF_ROOM_CLOSED = "(Your last turn used up the whole page, the output limit, before any "
            + "answer was written, so the player saw nothing. The tools are closed now. Write the answer in words from what "
            + "you have found, shorter than you planned. Models and drawings already made can still go in with [diagram N]. "
            + "If a build was too big to finish, give its layout in words, station by station, and say the book can model "
            + "one part of it at a time.)";

    /** Adds a line of text to a user turn, after any tool results (a plain string turn becomes a list of blocks). */
    private static void addText(JsonObject user, String text) {
        JsonArray blocks;
        if (user.has("content") && user.get("content").isJsonArray()) {
            blocks = user.getAsJsonArray("content");
        } else {
            blocks = new JsonArray();
            JsonObject first = new JsonObject();
            first.addProperty("type", "text");
            first.addProperty("text", user.has("content") ? GuideText.string(user, "content") : "");
            blocks.add(first);
            user.add("content", blocks);
        }
        JsonObject block = new JsonObject();
        block.addProperty("type", "text");
        block.addProperty("text", text);
        blocks.add(block);
    }

    /** Whether this turn called the named tool. */
    private static boolean calls(JsonArray content, String tool) {
        for (JsonElement e : content)
            if (e.isJsonObject() && GuideText.string(e.getAsJsonObject(), "type").equals("tool_use")
                    && GuideText.string(e.getAsJsonObject(), "name").equals(tool)) return true;
        return false;
    }

    private static String blockTypes(JsonArray content) {
        List<String> types = new ArrayList<>();
        for (JsonElement e : content) types.add(e.isJsonObject() ? GuideText.string(e.getAsJsonObject(), "type") : "?");
        return String.join(",", types);
    }

    private static final String PICTURE_NOTE = "(The draft's picture was here.)";

    /**
     * Draft pictures only help while the book works on that answer; the page keeps a note in their place so later
     * questions don't send them again. The API binds each thinking block to everything before it, so the thinking
     * written after a picture no longer matches once the picture is gone, and the next question on the page would be
     * refused; those thinking blocks go too (earlier turns' thinking is optional).
     */
    private static void dropPictures(JsonArray messages) {
        for (JsonElement m : messages) {
            if (!m.isJsonObject() || !m.getAsJsonObject().has("content") || !m.getAsJsonObject().get("content").isJsonArray()) continue;
            for (JsonElement block : m.getAsJsonObject().getAsJsonArray("content")) {
                if (!block.isJsonObject() || !block.getAsJsonObject().has("content")) continue;
                JsonElement parts = block.getAsJsonObject().get("content");
                if (!parts.isJsonArray()) continue;
                JsonArray kept = new JsonArray();
                for (JsonElement part : parts.getAsJsonArray()) {
                    if (part.isJsonObject() && GuideText.string(part.getAsJsonObject(), "type").equals("image")) {
                        JsonObject note = new JsonObject();
                        note.addProperty("type", "text");
                        note.addProperty("text", PICTURE_NOTE);
                        kept.add(note);
                    } else {
                        kept.add(part);
                    }
                }
                block.getAsJsonObject().add("content", kept);
            }
        }
        unbindThinking(messages);
    }

    /**
     * Takes the thinking out of the page's earlier turns once a picture note is in them: the API binds a thinking block
     * to the whole conversation around it (its error names blocks on both sides of the note), so none can be trusted
     * to match. Thinking from earlier turns is optional. Also run on each new question, which mends pages saved
     * before this was done.
     */
    static void unbindThinking(JsonArray messages) {
        if (!messages.toString().contains(PICTURE_NOTE)) return;
        for (JsonElement m : messages) {
            if (!m.isJsonObject()) continue;
            JsonObject o = m.getAsJsonObject();
            if (!GuideText.string(o, "role").equals("assistant") || !o.has("content") || !o.get("content").isJsonArray()) continue;
            JsonArray kept = new JsonArray();
            for (JsonElement block : o.getAsJsonArray("content")) {
                String type = block.isJsonObject() ? GuideText.string(block.getAsJsonObject(), "type") : "";
                if (!type.equals("thinking") && !type.equals("redacted_thinking")) kept.add(block);
            }
            o.add("content", kept);
        }
    }

    private static boolean hasThinking(JsonArray messages) {
        for (JsonElement m : messages) {
            if (!m.isJsonObject() || !m.getAsJsonObject().has("content") || !m.getAsJsonObject().get("content").isJsonArray()) continue;
            for (JsonElement block : m.getAsJsonObject().getAsJsonArray("content")) {
                String type = block.isJsonObject() ? GuideText.string(block.getAsJsonObject(), "type") : "";
                if (type.equals("thinking") || type.equals("redacted_thinking")) return true;
            }
        }
        return false;
    }

    /** Takes every thinking block out of the page's assistant turns. */
    private static void stripThinking(JsonArray messages) {
        for (JsonElement m : messages) {
            if (!m.isJsonObject()) continue;
            JsonObject o = m.getAsJsonObject();
            if (!GuideText.string(o, "role").equals("assistant") || !o.has("content") || !o.get("content").isJsonArray()) continue;
            JsonArray kept = new JsonArray();
            for (JsonElement block : o.getAsJsonArray("content")) {
                String type = block.isJsonObject() ? GuideText.string(block.getAsJsonObject(), "type") : "";
                if (!type.equals("thinking") && !type.equals("redacted_thinking")) kept.add(block);
            }
            o.add("content", kept);
        }
    }

    /** Logs the thinking blocks the API left out of a request, and why, so whatever changed the page can be found. */
    private static void logDropped(JsonObject response) {
        if (!response.has("input_transformations") || !response.get("input_transformations").isJsonArray()) return;
        for (JsonElement e : response.getAsJsonArray("input_transformations")) {
            if (!e.isJsonObject()) continue;
            JsonObject t = e.getAsJsonObject();
            String type = GuideText.string(t, "type");
            if (!type.equals("thinking_dropped") && !type.equals("thinking_mismatch_allowed")) continue;
            LOG.warn("Field Guide voice: the API {} a thinking block of the page ({})", type.equals("thinking_dropped")
                    ? "left out" : "let through", t);
        }
    }

    /** The answer is the text of the book's last turn; earlier "let me check" lines between tool calls are dropped. */
    private static Outcome finishText(JsonArray messages, List<String> diagrams, StringBuilder note, boolean keep) {
        String answer = "";
        for (int i = messages.size() - 1; i >= 0 && answer.isEmpty(); i--) {
            JsonObject m = messages.get(i).getAsJsonObject();
            if (!GuideText.string(m, "role").equals("assistant")) break;
            answer = text(m.getAsJsonArray("content"));
        }
        if (answer.isEmpty()) {
            answer = diagrams.isEmpty() ? NOTHING_WRITTEN : ONLY_DRAWN;
            // An empty turn in the page's history would make the API refuse the next question there.
            keep = false;
        }
        String n = note.toString().strip();
        return new Outcome(answer, List.copyOf(diagrams), n.isEmpty() ? null : n, keep);
    }

    /** What the player reads when every try left the answer empty; never a blank answer. */
    static final String NOTHING_WRITTEN = "The book worked on this but couldn't get an answer onto the page. Ask for one part "
            + "of it at a time (one machine or one step of the line), and it can show each part.";

    /** The same, when it had made drawings or models for the answer: they show under it. */
    static final String ONLY_DRAWN = "The book ran out of words before it could write this up, but here is what it made for it.";

    private static String text(JsonArray content) {
        StringBuilder out = new StringBuilder();
        for (JsonElement e : content) {
            JsonObject block = e.getAsJsonObject();
            if (GuideText.string(block, "type").equals("text")) out.append(GuideText.string(block, "text"));
        }
        return out.toString().strip();
    }

    private static JsonObject call(Live l, JsonArray messages, boolean last, boolean tight, String[] container, Streamer streamer)
            throws AnthropicClient.ApiException, InterruptedException {
        try {
            JsonObject body = body(l, messages, last);
            if (tight) body.getAsJsonObject("output_config").addProperty("effort", "low");
            if (!container[0].isEmpty()) body.addProperty("container", container[0]);
            return l.client.stream(body, streamer);
        } catch (AnthropicClient.ApiException e) {
            String t = e.type.toLowerCase(Locale.ROOT);
            if (e.status != 400) throw e;
            if (t.contains("container") && !container[0].isEmpty()) {
                LOG.warn("Field Guide voice: the API no longer has the web tools' container ({}); asking without it", e.type);
                container[0] = "";
            } else if (t.contains("without a corresponding") || t.contains("were found without")) {
                // A call without its result: the conversation is wrong, not the web tools it may name.
                throw e;
            } else if (!webRejected && l.webTools.size() > 0 && (t.contains("web_") || t.contains("domain"))) {
                webRejected = true;
                LOG.warn("Field Guide voice: the API rejected the web tools ({}); asking without them from now on", e.type);
            } else if (!fallbacksRejected && t.contains("fallback")) {
                fallbacksRejected = true;
                LOG.warn("Field Guide voice: the API rejected the fallback setting ({}); asking without it from now on", e.type);
            } else if (!strictRejected && (t.contains("strict") || t.contains("schema"))) {
                strictRejected = true;
                LOG.warn("Field Guide voice: the API rejected a strict tool schema ({}); sending the tools unchecked from now on", e.type);
            } else if (!bindingRejected && (t.contains("block_binding") || t.contains("thinking-binding"))) {
                bindingRejected = true;
                LOG.warn("Field Guide voice: the API rejected the thinking binding setting ({}); asking without it from now on", e.type);
            } else if ((t.contains("signature") || t.contains("bound to a different")) && hasThinking(messages)) {
                // A thinking block the API no longer matches to this page refuses the whole question. Earlier thinking is
                // optional: take all of it out (a leading run, which keeps the rest valid) and ask again.
                LOG.warn("Field Guide voice: the API refused a page's earlier thinking ({}); asking again without it", e.type);
                stripThinking(messages);
            } else {
                throw e;
            }
            return call(l, messages, last, tight, container, streamer);
        }
    }

    static JsonObject body(Live l, JsonArray messages, boolean last) {
        JsonObject body = new JsonObject();
        body.addProperty("model", l.settings.model);
        body.addProperty("max_tokens", l.settings.maxTokens);
        if (!bindingRejected) {
            // A thinking block that no longer matches the page is left out of that request instead of refusing it.
            JsonObject binding = new JsonObject();
            binding.addProperty("prefix_mismatch_behavior", "drop_block");
            JsonObject thinking = new JsonObject();
            thinking.addProperty("type", "adaptive");
            thinking.add("block_binding", binding);
            body.add("thinking", thinking);
        }
        body.add("system", l.system);
        JsonArray tools = l.customTools.deepCopy();
        if (strictRejected) tools.forEach(t -> t.getAsJsonObject().remove("strict"));
        if (!webRejected) tools.addAll(l.webTools);
        body.add("tools", tools);
        if (last) {
            JsonObject none = new JsonObject();
            none.addProperty("type", "none");
            body.add("tool_choice", none);
        }
        body.add("messages", messages);
        JsonObject output = new JsonObject();
        output.addProperty("effort", l.settings.effort);
        body.add("output_config", output);
        // A second cache entry (five minutes) at the end of the page, so a follow-up re-reads its page cheaply too.
        JsonObject cache = new JsonObject();
        cache.addProperty("type", "ephemeral");
        body.add("cache_control", cache);
        if (!fallbacksRejected) body.addProperty("fallbacks", "default");
        return body;
    }

    /** Runs the book's tool calls on the server thread, for the player who asked, and returns them as one user turn. */
    private static JsonObject toolResults(Live l, UUID playerId, JsonArray content, List<String> diagrams,
            List<Models.Draft> drafts, Set<String> briefs, int[] lastProblems, Asking asking, Streamer streamer)
            throws InterruptedException {
        JsonArray results = new JsonArray();
        for (JsonElement e : content) {
            JsonObject block = e.getAsJsonObject();
            if (!GuideText.string(block, "type").equals("tool_use")) continue;
            String name = GuideText.string(block, "name");
            // A copy: the conversation must keep the call exactly as the API sent it, whatever a tool does with its input.
            JsonObject input = block.has("input") && block.get("input").isJsonObject() ? block.getAsJsonObject("input").deepCopy() : new JsonObject();
            streamer.status(name);
            String result;
            byte[] picture = null;
            try {
                if (name.equals("draw_diagram")) {
                    // A copy: the check fills in any models the drawing holds, and the conversation keeps the input as sent.
                    JsonObject drawing = input.deepCopy();
                    List<String> earlier = List.copyOf(diagrams);
                    String problem = l.server.submit(() -> Diagrams.check(drawing, earlier)).get(10, TimeUnit.SECONDS);
                    if (problem == null && diagrams.size() >= MAX_DRAWINGS) problem = "Not drawn: " + MAX_DRAWINGS
                            + " drawings and models per answer is the limit.";
                    if (problem == null) {
                        diagrams.add(drawing.toString());
                        streamer.diagram(drawing.toString());
                        result = "Drawn as diagram " + diagrams.size() + ". Write [diagram " + diagrams.size()
                                + "] on a line of its own in your answer where it should appear.";
                    } else {
                        result = problem;
                    }
                } else if (name.equals(Cards.TOOL)) {
                    String problem = !asking.allowed ? Cards.ASKED_ALREADY : asking.card != null ? Cards.ONE_CARD : Cards.check(input);
                    if (problem == null) asking.card = input.toString();
                    result = problem == null ? Cards.SHOWN : problem;
                } else if (name.equals("design_guide")) {
                    result = DesignBriefs.guide(GuideText.string(input, "kind"), briefs);
                } else if (name.equals("build_model")) {
                    Models.Result built = l.server.submit(() -> {
                        ServerPlayer player = l.server.getPlayerList().getPlayer(playerId);
                        PlacedBlocks placedBlocks = placed;
                        Models.Copier copier = player == null || placedBlocks == null ? null
                                : (a, b, max) -> Builds.copy(player, placedBlocks, views.get(playerId), a, b, max);
                        return Models.build(input, player != null ? player.serverLevel() : l.server.overworld(), copier, player, drafts, briefs);
                    }).get(10, TimeUnit.SECONDS);
                    LOG.info("Field Guide voice: build_model {}", buildSummary(built));
                    String said = built.problem() != null ? built.problem() : built.check();
                    lastProblems[0] = said == null ? 0 : said.split("- PROBLEM", -1).length - 1;
                    if (built.problem() != null) {
                        result = built.problem();
                    } else if (built.draft()) {
                        picture = built.picture();
                        result = "Draft only, not in the answer. " + (picture == null ? "The pictures couldn't be drawn." :
                                "The picture shows it from the front-left and back-right corners (top row) and straight from "
                                + "the front and the right side (bottom row), in each block's shape and map colour, without "
                                + "textures." + (built.model() != null && built.model().has("moving") ? " The lower half shows the "
                                + "same four views with the moving parts at the end of their motion (a bearing's part a quarter "
                                + "turn on, pistons, pulleys and gantries at the far end)." : "")
                                + " Check the shape, proportions and colours; fix what looks wrong and try again, or "
                                + "call with draft false to put it in the answer.")
                                + (built.check().isEmpty() ? "" : "\n" + built.check());
                    } else if (diagrams.size() >= MAX_DRAWINGS) {
                        result = "Not built: " + MAX_DRAWINGS + " drawings and models per answer is the limit.";
                    } else {
                        diagrams.add(built.model().toString());
                        streamer.diagram(built.model().toString());
                        result = "Built as diagram " + diagrams.size() + ". Write [diagram " + diagrams.size() + "] on a line of "
                                + "its own in your answer where it should appear, or draw it into a diagram with a shape of kind "
                                + "model and text \"" + diagrams.size() + "\"."
                                + (built.check().isEmpty() ? "" : "\n" + built.check());
                    }
                } else if (name.equals("check_pet")) {
                    // A pet trial can be long; it runs here, sending the server short slices of work, one a tick.
                    result = Pets.check(l.server, playerId, GuideText.string(input, "creature"));
                } else {
                    result = l.server.submit(() -> {
                        ServerPlayer player = l.server.getPlayerList().getPlayer(playerId);
                        return player == null ? "The player has left the server." : WorldTools.run(name, input, player, l.server);
                    }).get(10, TimeUnit.SECONDS);
                }
            } catch (TimeoutException ex) {
                result = "The server was too busy to look.";
            } catch (java.util.concurrent.ExecutionException ex) {
                result = "The tool failed on this server.";
            }
            if (readsOwnAircraft(name, result)) briefs.add(Models.OWN_BUILD);
            JsonObject r = new JsonObject();
            r.addProperty("type", "tool_result");
            r.addProperty("tool_use_id", GuideText.string(block, "id"));
            if (picture == null) {
                r.addProperty("content", GuideAiNet.clip(result, 40000));
            } else {
                JsonArray parts = new JsonArray();
                JsonObject text = new JsonObject();
                text.addProperty("type", "text");
                text.addProperty("text", GuideAiNet.clip(result, 40000));
                parts.add(text);
                JsonObject image = new JsonObject(), source = new JsonObject();
                image.addProperty("type", "image");
                source.addProperty("type", "base64");
                source.addProperty("media_type", "image/png");
                source.addProperty("data", java.util.Base64.getEncoder().encodeToString(picture));
                image.add("source", source);
                parts.add(image);
                r.add("content", parts);
            }
            results.add(r);
        }
        JsonObject user = new JsonObject();
        user.addProperty("role", "user");
        user.add("content", results);
        return user;
    }

    /**
     * Whether a trace_build or read_area result read a balloon, airship, helicopter or plane the player built (its envelope
     * blocks, a gyroscopic rotor, or a propeller among sails or wings).
     */
    static boolean readsOwnAircraft(String tool, String result) {
        if (!(tool.equals("trace_build") || tool.equals("read_area")) || result == null) return false;
        String r = result.toLowerCase(java.util.Locale.ROOT);
        return r.contains("_envelope") || r.contains("gyroscopic_propeller_bearing") || r.contains("gyroscopic propeller bearing")
                || (r.contains("wooden_propeller") || r.contains("wooden propeller") || r.contains("andesite_propeller")
                || r.contains("andesite propeller") || r.contains("propeller_bearing") || r.contains("propeller bearing"))
                && (r.contains("sail") || r.contains("wing"));
    }

    /**
     * Whether earlier turns of this page copied a build of the player's into a model (build_model with from_world) or
     * read an aircraft of theirs, so later answers on the page keep improving that build.
     */
    static boolean ownBuildEarlier(JsonArray messages) {
        Map<String, String> tools = new HashMap<>();
        for (JsonElement m : messages) {
            if (!m.isJsonObject() || !m.getAsJsonObject().has("content") || !m.getAsJsonObject().get("content").isJsonArray()) continue;
            for (JsonElement e : m.getAsJsonObject().getAsJsonArray("content")) {
                if (!e.isJsonObject()) continue;
                JsonObject b = e.getAsJsonObject();
                String type = GuideText.string(b, "type");
                if (type.equals("tool_use")) {
                    String name = GuideText.string(b, "name");
                    tools.put(GuideText.string(b, "id"), name);
                    JsonObject in = b.has("input") && b.get("input").isJsonObject() ? b.getAsJsonObject("input") : null;
                    if (name.equals("build_model") && in != null && in.has("from_world") && in.get("from_world").isJsonArray()
                            && !in.getAsJsonArray("from_world").isEmpty()) return true;
                } else if (type.equals("tool_result")) {
                    JsonElement c = b.get("content");
                    String text = c == null ? "" : c.isJsonPrimitive() ? c.getAsString() : c.toString();
                    if (readsOwnAircraft(tools.getOrDefault(GuideText.string(b, "tool_use_id"), ""), text)) return true;
                }
            }
        }
        return false;
    }

    /**
     * One line for the server log on each model the book builds: refused, or what the checks found in it, so a run of
     * models that keep failing shows which check stopped them.
     */
    private static String buildSummary(Models.Result built) {
        List<String> problems = new ArrayList<>();
        for (String line : (built.problem() != null ? built.problem() : built.check()).split("\n"))
            if (line.contains("PROBLEM")) problems.add(GuideAiNet.clip(line.strip(), 200));
        if (built.problem() != null) return "refused: " + (problems.isEmpty() ? GuideAiNet.clip(built.problem().replace('\n', ' '), 300)
                : String.join(" | ", problems));
        return (built.draft() ? "draft" : "final") + (problems.isEmpty() ? ", checks passed" : ", " + problems.size()
                + " problem" + (problems.size() == 1 ? "" : "s") + ": " + String.join(" | ", problems));
    }

    /** Token use and an estimate of what one question cost, for the server log. Never logs any text. */
    private static final class Usage {
        long input, cacheRead, cacheWrite5m, cacheWrite1h, output, searches;
        String model = "";

        void add(JsonObject response) {
            if (response.has("model")) model = GuideText.string(response, "model");
            if (!response.has("usage") || !response.get("usage").isJsonObject()) return;
            JsonObject u = response.getAsJsonObject("usage");
            input += num(u, "input_tokens");
            output += num(u, "output_tokens");
            cacheRead += num(u, "cache_read_input_tokens");
            if (u.has("cache_creation") && u.get("cache_creation").isJsonObject()) {
                JsonObject c = u.getAsJsonObject("cache_creation");
                cacheWrite5m += num(c, "ephemeral_5m_input_tokens");
                cacheWrite1h += num(c, "ephemeral_1h_input_tokens");
            } else {
                cacheWrite5m += num(u, "cache_creation_input_tokens");
            }
            if (u.has("server_tool_use") && u.get("server_tool_use").isJsonObject())
                searches += num(u.getAsJsonObject("server_tool_use"), "web_search_requests");
        }

        private static long num(JsonObject o, String key) {
            try {
                return o.has(key) && !o.get(key).isJsonNull() ? o.get(key).getAsLong() : 0;
            } catch (RuntimeException e) {
                return 0;
            }
        }

        void log(UUID player, int rounds, String stop) {
            // Dollars per million tokens: input, output, cache read, 5-minute write, 1-hour write.
            double[] p = model.contains("opus") ? new double[] {4, 20, 0.2, 5, 8}
                    : model.contains("sonnet") ? new double[] {2, 10, 0.1, 2.5, 4} : null;
            String cost = p == null ? "unknown" : String.format(Locale.ROOT, "$%.3f", (input * p[0] + output * p[1] + cacheRead * p[2]
                    + cacheWrite5m * p[3] + cacheWrite1h * p[4]) / 1e6 + searches * 0.01);
            LOG.info("Field Guide voice answered {} ({}, {} rounds, {}): input {}, cache read {}, cache write {}+{}, output {}, "
                    + "web searches {}, about {}", player, model, rounds, stop, input, cacheRead, cacheWrite5m, cacheWrite1h, output,
                    searches, cost);
        }
    }
}
