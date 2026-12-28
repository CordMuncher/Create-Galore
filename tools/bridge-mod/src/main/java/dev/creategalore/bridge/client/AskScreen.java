package dev.creategalore.bridge.client;

import dev.creategalore.bridge.guideai.GuideAiNet;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.lwjgl.glfw.GLFW;

/**
 * Asking the Field Guide, drawn as the guide itself: its dark slate background, its frame and a sheet of its paper.
 * Two views: the player's pages (each a separate conversation: pinned ones, then folders, then the rest, newest first)
 * and one open page, laid out like a chat
 * with the player's questions on the right and the book's answers on the left. While the book answers, its words are
 * typed onto the page with a soft scratch of the quill, a little cog turns, and a line says what the book is up to.
 * Answers keep their shape: headings, bullets, bold words, item icons and drawings. Everything shown comes from the
 * server.
 */
final class AskScreen extends Screen {
    private static final int TIMEOUT_MS = 4000;
    // The guide's colours: its paper, ink and headings, and the browns of its frame.
    private static final int PAPER = 0xFFF9EED2, PAPER_SHADE = 0xFFEFE0BC, INK = 0xFF2B2014, FADED = 0xFF7A6A50,
            HEAD = 0xFF6B2E12, RULE = 0xFFD6C39A, WARN = 0xFF8A2A1A, GLOW = 0x4CB43A, UNREAD_FILL = 0xFFE3EEC6, YOU_FILL = 0xFFEADAB2, YOU_EDGE = 0xFF9C8058,
            BUTTON = 0xFFEFE2C2, BUTTON_HOVER = 0xFFFFF7E2, BUTTON_EDGE = 0xFF5A4630, ROW_HOVER = 0xFFF1E4C4;
    private static final ResourceLocation FRAME = ResourceLocation.fromNamespaceAndPath("modonomicon", "textures/gui/book_frame.png");
    private static final ResourceLocation SLATE = ResourceLocation.fromNamespaceAndPath("modonomicon", "textures/gui/dark_slate_seamless.png");
    private static final int LINE = 10;
    private static final Pattern DIAGRAM_MARK = Pattern.compile("^\\s*\\[diagram (\\d+)]\\s*$");
    private static final Pattern RECIPE_MARK = Pattern.compile("^\\s*\\[recipe ([a-z0-9_.-]+:[a-z0-9_./-]+)]\\s*$");
    private static final Pattern HEADING = Pattern.compile("^\\s*#{1,4}\\s+(.*)$");
    private static final Pattern BULLET = Pattern.compile("^(\\s*)[-*•]\\s+(.*)$");
    private static final Pattern NUMBERED = Pattern.compile("^(\\s*)(\\d{1,2})[.)]\\s+(.*)$");
    private static final Pattern LEADING_ITEM = Pattern.compile("^\\{([a-z0-9_.-]+:[a-z0-9_./-]+)}\\s*(.*)$");
    private static final Pattern INLINE = Pattern.compile("\\*\\*(.+?)\\*\\*|\\{([a-z0-9_.-]+:[a-z0-9_./-]+)}|`([^`]+)`");
    private static final Random RANDOM = new Random();
    private static final Component SEND = Component.literal("Send answers");

    /** What the book says it is doing, by what it is doing. Picked at random and changed every few seconds. */
    private static final Map<String, List<String>> FLAVOR = Map.ofEntries(
            Map.entry("thinking", List.of("Mining for an answer", "Smelting your question down", "Asking a villager (he said hmm)",
                    "Spinning up the water wheel", "Checking the stress units", "Feeding the Blaze Burner",
                    "Untangling the redstone", "Reading by torchlight", "Greasing the bearings", "Counting cobblestone",
                    "Consulting the elder pages", "Waiting for the gears to mesh", "Brewing a thought potion",
                    "Shaking the Wandering Trader for gossip", "Letting the mixer stir")),
            Map.entry("writing", List.of("Inking the page", "Scribbling in the margins", "Dipping the quill", "Writing it down neatly")),
            Map.entry("look_at", List.of("Squinting at what you're looking at", "Holding up the Engineer's Goggles")),
            Map.entry("get_inventory", List.of("Rummaging through your pockets", "Peeking in your backpack")),
            Map.entry("search_storage", List.of("Opening your chests (politely)", "Counting what's in your barrels",
                    "Peering into the vault")),
            Map.entry("get_surroundings", List.of("Sniffing the weather", "Licking a finger to test the wind", "Checking the season")),
            Map.entry("get_advancements", List.of("Leafing through your achievements", "Checking how far you've come")),
            Map.entry("lookup_recipes", List.of("Flipping to the recipe pages", "Following the crafting trail")),
            Map.entry("find_items", List.of("Thumbing through the item index", "Checking every chest in the library")),
            Map.entry("ask_player", List.of("Turning the question around", "Laying out the choices")),
            Map.entry("draw_diagram", List.of("Sketching a little diagram", "Sharpening the charcoal", "Drawing it out")),
            Map.entry("web_search", List.of("Asking the wiki librarians", "Sending a parrot to the wiki")),
            Map.entry("web_fetch", List.of("Reading a page from the wiki", "Unrolling a wiki scroll")));

    private final Screen parent;
    /** null while the page list shows; "" for a new page that has no id yet. */
    private String pageId;
    private String title = "";
    private List<GuideAiNet.Entry> entries = List.of();
    private List<GuideAiNet.Summary> pages = List.of();
    private List<GuideAiNet.Folder> folders = List.of();
    /** The folder the list shows, or "" for all pages. An open page keeps it, to go back there. */
    private String folder = "";
    /** The page being put in a folder, or "": the list shows the folders to choose from. */
    private String moving = "";
    /** What is being given a name, the id of it, and the name typed so far. */
    private Naming naming = Naming.NOTHING;
    private String namingId = "", nameText = "";
    private EditBox namer;
    private int ticks;
    private BookButton nameButton;
    /** The open page's kind: a conversation, or a page keeping a saved drawing (no question line there). */
    private int kind = GuideAiNet.KIND_CHAT;
    private boolean pending, enabled = true, heard;
    private String notice = "";
    /** The question line's text; {@link AskDrafts} keeps it for when the player comes back to the page. */
    private String draft = "", lastQuestion = "";
    /** Sent with the first question on a new page; the view that comes back with it is that page. */
    private String ticket = "";
    private int listOffset, scroll;
    private boolean stickToBottom = true;
    private final long opened = Util.getMillis();
    private EditBox input;
    private BookButton askButton;

    // The answer being written: what has arrived, how much of it is typed out, and the drawings made so far.
    private final StringBuilder liveText = new StringBuilder();
    private final List<String> liveDiagrams = new ArrayList<>();
    private String status = "thinking", flavor = "";
    private long flavorSince, lastTick, lastFrame;
    private double typed;
    /** After the answer is in: the last answer keeps typing from where it was instead of appearing all at once. */
    private int typingEntry = -1;

    /** Laid-out page, rebuilt when the page or the width changes. */
    private Layout laidOut;
    private int laidOutWidth;
    private final Map<String, DiagramPainter.Drawing> drawings = new HashMap<>();
    private final Map<String, RecipeView> recipes = new HashMap<>();
    private final Map<String, ModelView> models = new HashMap<>();
    /** Drawings and models on screen this frame, for right-click saving, dragging and zooming. */
    private final List<Hot> hots = new ArrayList<>();
    private ModelView dragging;
    /** The mouse button that is dragging it: left turns, middle moves. */
    private int dragButton;

    /** The card of choices waiting for the player's answer on this page, if any, and what they picked on it. */
    private AskCard card;
    private String cardJson = "";
    private int[] picked = {};
    /** A card just came up: the page shows it from its top, the question that matters most, until they scroll. */
    private boolean toCard;
    /** Where the open card's answer starts on the page. */
    private int cardTop;
    private final Map<String, AskCard> cards = new HashMap<>();
    /** The card's choices on screen this frame. */
    private final List<Spot> spots = new ArrayList<>();

    /** A choice of the open card (question, option), its "type your own" line (option -1) or its button (question -1). */
    private record Spot(int x, int y, int w, int h, int question, int option) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private record Hot(int x, int y, int w, int h, String json, int entry, ModelView model) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    // Where things go, worked out from the window size: the frame, the paper inside it and the text area on it.
    private int frameX, frameY, frameW, frameH, paperX, paperY, paperW, paperH, textX, textW, contentTop, contentBottom, barY, inputY;

    AskScreen(Screen parent) {
        super(Component.literal("Ask the Book"));
        this.parent = parent;
        // Closed with a question half typed: back to that page, the question still on its line.
        String resume = AskDrafts.page();
        if (resume != null) {
            folder = AskDrafts.folder();
            pageId = resume;
            title = resume.isEmpty() ? newTitle() : "";
            draft = AskDrafts.get(resume);
            GuideAiClient.unread.remove(resume);
            // The list comes too: it names the folders, and says whether the book has a voice here.
            GuideAiClient.send(GuideAiNet.LIST, "", "");
            if (!resume.isEmpty()) GuideAiClient.send(GuideAiNet.OPEN, resume, "");
        }
    }

    private enum Naming {
        NOTHING, PAGE, FOLDER, NEW_FOLDER
    }

    /** One row of the list: a page, a folder, or neither (the line a new folder is named on, or "Not in a folder"). */
    private record Line(GuideAiNet.Summary page, GuideAiNet.Folder folder, boolean create) {
    }

    /** The list as it stands: all pages, one folder's, or the folders a page can go in. */
    private List<Line> lines() {
        List<Line> lines = new ArrayList<>();
        if (naming == Naming.NEW_FOLDER) lines.add(new Line(null, null, true));
        if (!moving.isEmpty()) {
            for (GuideAiNet.Folder f : folders) lines.add(new Line(null, f, false));
            GuideAiNet.Summary page = page(moving);
            if (page != null && !page.folder().isEmpty()) lines.add(new Line(null, null, false));
            return lines;
        }
        // A pinned page stays on top of the whole list even from inside a folder.
        for (GuideAiNet.Summary p : pages) if (p.pinned() && (folder.isEmpty() || p.folder().equals(folder))) lines.add(new Line(p, null, false));
        if (folder.isEmpty()) for (GuideAiNet.Folder f : folders) lines.add(new Line(null, f, false));
        for (GuideAiNet.Summary p : pages) if (!p.pinned() && p.folder().equals(folder)) lines.add(new Line(p, null, false));
        return lines;
    }

    private GuideAiNet.Summary page(String id) {
        for (GuideAiNet.Summary p : pages) if (p.id().equals(id)) return p;
        return null;
    }

    private String folderName(String id) {
        for (GuideAiNet.Folder f : folders) if (f.id().equals(id)) return f.name();
        return "";
    }

    private String newTitle() {
        String name = folderName(folder);
        return name.isEmpty() ? "New page" : "New page in " + name;
    }

    private void startNaming(Naming what, String id, String text) {
        naming = what;
        namingId = id;
        nameText = text;
        if (what == Naming.NEW_FOLDER) listOffset = 0;
        rebuildWidgets();
    }

    private void stopNaming() {
        naming = Naming.NOTHING;
        namingId = nameText = "";
        rebuildWidgets();
    }

    private void saveName() {
        String name = nameText.strip();
        if (name.isEmpty()) return;
        switch (naming) {
            case PAGE -> GuideAiClient.send(GuideAiNet.RENAME, namingId, name);
            case FOLDER -> GuideAiClient.send(GuideAiNet.FOLDER_RENAME, namingId, name);
            case NEW_FOLDER -> {
                GuideAiClient.send(GuideAiNet.FOLDER_NEW, moving, name);
                moving = "";
            }
            default -> {
            }
        }
        stopNaming();
    }

    /** The line a name is typed on, with its Save and cancel buttons ending at right. */
    private void addNamer(int x, int y, int right) {
        namer = new EditBox(font, x + 4, y + 4, right - 52 - x - 8, 10, Component.literal("Name")) {
            @Override
            public void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
                g.fill(getX() - 4, getY() - 4, getX() + width + 4, getY() + 12, BUTTON_EDGE);
                g.fill(getX() - 3, getY() - 3, getX() + width + 3, getY() + 11, 0xFF3B2E22);
                super.renderWidget(g, mouseX, mouseY, partialTick);
            }
        };
        namer.setBordered(false);
        namer.setMaxLength(naming == Naming.PAGE ? GuideAiNet.MAX_TITLE : GuideAiNet.MAX_FOLDER_NAME);
        namer.setTextColor(0xFFFFFFFF);
        namer.setHint(Component.literal(naming == Naming.PAGE ? "Name this page..." : "Name this folder...").withStyle(ChatFormatting.GRAY));
        namer.setValue(nameText);
        nameButton = addRenderableWidget(new BookButton(right - 50, y, 34, 16, Component.literal("Save"), this::saveName));
        nameButton.active = !nameText.isBlank();
        namer.setResponder(s -> {
            nameText = s;
            nameButton.active = !s.isBlank();
        });
        addRenderableWidget(namer);
        addRenderableWidget(new IconButton(right - 14, y + 1, IconButton.CROSS, "Cancel", this::stopNaming));
        setInitialFocus(namer);
    }

    private void geometry() {
        frameW = Math.min(width - 16, 440);
        frameH = height - 12;
        frameX = (width - frameW) / 2;
        frameY = (height - frameH) / 2;
        paperX = frameX + 7;
        paperY = frameY + 7;
        paperW = frameW - 14;
        paperH = frameH - 14;
        textX = paperX + 10;
        textW = paperW - 20;
        contentTop = paperY + 26;
        // Below the text: the question line (on an open page), the row of buttons and the line about the book being AI.
        // The frame covers the paper's last 7 pixels.
        barY = paperY + paperH - 38;
        inputY = barY - 20;
        contentBottom = (pageId == null || kind != GuideAiNet.KIND_CHAT ? barY : inputY) - 4;
    }

    @Override
    protected void init() {
        geometry();
        findCard();
        namer = null;
        if (!heard && pages.isEmpty() && pageId == null) GuideAiClient.send(GuideAiNet.LIST, "", "");
        if (pageId == null) {
            input = null;
            askButton = null;
            boolean voice = enabled && GuideAiClient.serverHasVoice();
            int bx = textX;
            if (!moving.isEmpty()) {
                addRenderableWidget(new BookButton(bx, barY, 66, 16, Component.literal("Cancel"), () -> {
                    moving = "";
                    stopNaming();
                }));
                bx += 70;
            } else {
                if (!folder.isEmpty()) {
                    BookButton all = addRenderableWidget(new BookButton(bx, barY, 66, 16, Component.literal("All pages"), () -> {
                        folder = "";
                        listOffset = 0;
                        stopNaming();
                    }));
                    all.glow = GuideAiClient.unread.stream().map(this::page).anyMatch(p -> p != null && !p.folder().equals(folder));
                    bx += 70;
                }
                addRenderableWidget(new BookButton(bx, barY, 66, 16, Component.literal("New page"), this::openNew)).active = voice;
                bx += 70;
            }
            if (folder.isEmpty() || !moving.isEmpty())
                addRenderableWidget(new BookButton(bx, barY, 66, 16, Component.literal("New folder"),
                        () -> startNaming(Naming.NEW_FOLDER, "", ""))).active = voice;
            Component back = Component.literal(parent == null ? "Close" : "Back to the guide");
            int bw = font.width(back) + 16;
            addRenderableWidget(new BookButton(textX + textW - bw, barY, bw, 16, back, this::onClose));
            int rows = listRows();
            List<Line> lines = lines();
            listOffset = Math.max(0, Math.min(listOffset, lines.size() - rows));
            for (int i = 0; i < rows && listOffset + i < lines.size(); i++) addLine(lines.get(listOffset + i), contentTop + 16 + i * 24);
        } else if (kind != GuideAiNet.KIND_CHAT) {
            input = null;
            askButton = null;
            allPages();
            addRenderableWidget(new BookButton(textX + 70, barY, 66, 16, Component.literal("New page"), this::openNew));
            addTitle();
        } else {
            input = new EditBox(font, textX + 4, inputY + 4, textW - 48, 10, Component.literal("Your question"));
            input.setBordered(false);
            input.setMaxLength(500);
            input.setTextColor(0xFFFFFFFF);
            input.setHint(Component.literal(card == null ? "Ask the book about the pack..." : "Or type your own answer...").withStyle(ChatFormatting.GRAY));
            input.setValue(draft);
            input.setResponder(s -> {
                setDraft(s);
                updateAsk();
            });
            addRenderableWidget(input);
            setInitialFocus(input);
            askButton = addRenderableWidget(new BookButton(textX + textW - 38, inputY + 1, 38, 16, Component.literal(card == null ? "Ask" : "Send"), this::ask));
            allPages();
            addRenderableWidget(new BookButton(textX + 70, barY, 66, 16, Component.literal("New page"), this::openNew));
            BookButton sound = addRenderableWidget(new BookButton(textX + 140, barY, 70, 16, soundLabel(), null));
            sound.action = () -> {
                AskSettings.setSound(!AskSettings.sound());
                sound.setMessage(soundLabel());
            };
            sound.setTooltip(Tooltip.create(Component.literal("The quill's scratching while the book writes")));
            updateAsk();
            addTitle();
        }
    }

    /** Over an open page: a pencil beside its title, or the line to type a new one on. */
    private void addTitle() {
        if (pageId.isEmpty() || title.isEmpty()) return;
        if (naming == Naming.PAGE) addNamer(textX, paperY + 6, textX + textW);
        else addRenderableWidget(new IconButton(textX + textW - 14, paperY + 7, IconButton.PENCIL, "Rename this page",
                () -> startNaming(Naming.PAGE, pageId, title)));
    }

    /** One row of the list with its little buttons. */
    private void addLine(Line line, int y) {
        int right = textX + textW, by = y + 4;
        GuideAiNet.Summary p = line.page;
        GuideAiNet.Folder f = line.folder;
        if (!moving.isEmpty() && !line.create) {
            String page = moving, to = f == null ? "" : f.id();
            addRenderableWidget(new FolderRow(textX, y, textW, 22, f, () -> {
                GuideAiClient.send(GuideAiNet.MOVE, page, to);
                moving = "";
                stopNaming();
            }));
        } else if (line.create || naming != Naming.NOTHING && namingId.equals(p != null ? p.id() : f.id())) {
            addNamer(textX + 22, y + 3, right);
        } else if (p != null) {
            addRenderableWidget(new PageRow(textX, y, textW - 60, 22, p));
            IconButton pin = addRenderableWidget(new IconButton(right - 56, by, IconButton.PIN, p.pinned() ? "Unpin" : "Pin to the top",
                    () -> GuideAiClient.send(GuideAiNet.PIN, p.id(), p.pinned() ? "" : "1")));
            pin.on = p.pinned();
            addRenderableWidget(new IconButton(right - 42, by, IconButton.FOLDER, "Put in a folder", () -> {
                moving = p.id();
                listOffset = 0;
                stopNaming();
                // No folder yet: straight to naming the first one.
                if (folders.isEmpty()) startNaming(Naming.NEW_FOLDER, "", "");
            }));
            addRenderableWidget(new IconButton(right - 28, by, IconButton.PENCIL, "Rename", () -> startNaming(Naming.PAGE, p.id(), p.title())));
            IconButton tear = addRenderableWidget(new IconButton(right - 14, by, IconButton.CROSS, "Tear out this page",
                    () -> GuideAiClient.send(GuideAiNet.DELETE, p.id(), "")));
            tear.confirm = "Click again to tear out this page for good";
        } else {
            addRenderableWidget(new FolderRow(textX, y, textW - 32, 22, f, () -> {
                folder = f.id();
                listOffset = 0;
                stopNaming();
            }));
            addRenderableWidget(new IconButton(right - 28, by, IconButton.PENCIL, "Rename", () -> startNaming(Naming.FOLDER, f.id(), f.name())));
            IconButton tear = addRenderableWidget(new IconButton(right - 14, by, IconButton.CROSS, "Remove this folder",
                    () -> GuideAiClient.send(GuideAiNet.FOLDER_DELETE, f.id(), "")));
            tear.confirm = "Click again to remove this folder. Its pages stay in the book.";
        }
    }

    private void setDraft(String text) {
        draft = text;
        if (pageId != null) AskDrafts.put(pageId, text);
    }

    /** "All pages" (or back to the folder), glowing while another page has an answer waiting. */
    private void allPages() {
        BookButton all = addRenderableWidget(new BookButton(textX, barY, 66, 16,
                Component.literal(folder.isEmpty() ? "All pages" : "Folder"), this::backToList));
        all.glow = GuideAiClient.unread.stream().anyMatch(id -> !id.equals(pageId));
        if (all.glow) all.setTooltip(Tooltip.create(Component.literal("The book has answered on another page")));
    }

    /** True while this page is open here, so its answer shows on it rather than as a notice. */
    boolean isShowing(String id) {
        return pageId != null && pageId.equals(id);
    }

    void unreadChanged() {
        rebuildWidgets();
    }

    private static Component soundLabel() {
        return Component.literal(AskSettings.sound() ? "Sound: on" : "Sound: off");
    }

    private int listRows() {
        return Math.max(1, (contentBottom - contentTop - 16) / 24);
    }

    private void updateAsk() {
        if (askButton != null) askButton.active = enabled && !pending && !toSend().isEmpty();
    }

    /** The card still waiting for an answer: the book's last word on the page. Picks made on it before are still there. */
    private void findCard() {
        String json = "";
        if (pageId != null && kind == GuideAiNet.KIND_CHAT && !pending) {
            for (int i = entries.size() - 1; i >= 0 && json.isEmpty(); i--) {
                if (entries.get(i).who() == GuideAiNet.WHO_BOOK) break;
                if (entries.get(i).who() == GuideAiNet.WHO_CARD) json = entries.get(i).text();
            }
        }
        if (json.equals(cardJson)) return;
        cardJson = json;
        card = json.isEmpty() ? null : cards.computeIfAbsent(json, AskCard::parse);
        if (card != null && card.questions().isEmpty()) card = null;
        picked = card == null ? new int[0] : AskDrafts.picks(pageId, json, card.questions().size());
        toCard = card != null;
    }

    /** What the question line and the card's picks come to; empty when there is nothing to send yet. */
    private String toSend() {
        return card == null ? draft.strip() : card.answer(picked, draft.strip());
    }

    /** A click on the open card: one question sends its choice at once, more wait for the button. */
    private void press(Spot spot) {
        if (minecraft != null) minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1f));
        if (spot.question < 0) {
            ask();
        } else if (spot.option < 0) {
            if (input != null) setFocused(input);
        } else if (card.questions().size() == 1) {
            picked[0] = spot.option;
            ask();
        } else {
            picked[spot.question] = picked[spot.question] == spot.option ? -1 : spot.option;
            updateAsk();
        }
    }

    private void clearLive() {
        liveText.setLength(0);
        liveDiagrams.clear();
        typed = 0;
        typingEntry = -1;
        status = "thinking";
        flavor = "";
    }

    private void openNew() {
        GuideAiClient.send(GuideAiNet.AWAY, "", "");
        ticket = "";
        pageId = "";
        kind = GuideAiNet.KIND_CHAT;
        title = newTitle();
        draft = AskDrafts.get("");
        naming = Naming.NOTHING;
        entries = List.of();
        pending = false;
        notice = "";
        stickToBottom = true;
        clearLive();
        laidOut = null;
        rebuildWidgets();
    }

    private void open(String id, int pageKind) {
        pageId = id;
        kind = pageKind;
        pending = false;
        ticket = "";
        GuideAiClient.unread.remove(id);
        title = "";
        draft = AskDrafts.get(id);
        naming = Naming.NOTHING;
        entries = List.of();
        notice = "";
        stickToBottom = true;
        clearLive();
        laidOut = null;
        GuideAiClient.send(GuideAiNet.OPEN, id, "");
        rebuildWidgets();
    }

    private void backToList() {
        pageId = null;
        naming = Naming.NOTHING;
        pending = false;
        ticket = "";
        notice = "";
        GuideAiClient.send(GuideAiNet.LIST, "", "");
        rebuildWidgets();
    }

    private void ask() {
        String question = toSend();
        if (!enabled || pending || question.isEmpty()) return;
        lastQuestion = draft;
        if (pageId == null || pageId.isEmpty()) ticket = Long.toHexString(RANDOM.nextLong());
        AskDrafts.sent(pageId == null ? "" : pageId, ticket, draft);
        GuideAiClient.send(GuideAiNet.ASK, pageId == null ? "" : pageId, question, ticket, folder);
        pending = true;
        notice = "";
        clearLive();
        laidOut = null;
        stickToBottom = true;
        rebuildWidgets();
    }

    void showPages(GuideAiNet.Pages update) {
        heard = true;
        enabled = update.enabled();
        pages = update.pages();
        folders = update.folders();
        // Gone since: the folder shown here, or whatever was being moved or named.
        if (folderName(folder).isEmpty()) folder = "";
        if (page(moving) == null) moving = "";
        if (naming == Naming.PAGE && page(namingId) == null || naming == Naming.FOLDER && folderName(namingId).isEmpty()) naming = Naming.NOTHING;
        GuideAiClient.syncUnread(pages);
        if (pageId != null) GuideAiClient.unread.remove(pageId);
        laidOut = null;
        if (!enabled) pageId = null;
        // A page that was torn out elsewhere goes back to the list.
        if (pageId != null && !pageId.isEmpty() && pages.stream().noneMatch(p -> p.id().equals(pageId))) pageId = null;
        if (pageId == null) {
            notice = update.notice();
            pending = false;
        } else if (pageId.isEmpty() && !update.notice().isEmpty()) {
            // The question on a new page was refused; it keeps the notice and the question to retry.
            notice = update.notice();
            pending = false;
            ticket = "";
        } else if (pageId.isEmpty()) {
            title = newTitle();
        } else {
            title = page(pageId).title();
        }
        rebuildWidgets();
    }

    void showView(GuideAiNet.View view) {
        heard = true;
        // The page already open, or the new page that just got its id with the first question asked on it. Answers on
        // other pages don't take the player there; they come as a notice.
        boolean adopt = pageId != null && pageId.isEmpty() && !ticket.isEmpty() && ticket.equals(view.ticket());
        if (pageId == null || !(adopt || pageId.equals(view.pageId()))) return;
        ticket = "";
        // The question is on the page now, so the line it was typed on can clear; a refused one stays to retry.
        if (view.pending() && draft.equals(lastQuestion)) setDraft("");
        if (adopt) {
            // Whatever they typed since belongs to the page the question made.
            String more = draft;
            setDraft("");
            pageId = view.pageId();
            setDraft(more);
        }
        GuideAiClient.unread.remove(pageId);
        title = view.title();
        boolean kindChanged = kind != view.kind();
        kind = view.kind();
        if (kindChanged) geometry();
        boolean finished = pending && !view.pending();
        entries = view.entries();
        if (finished) {
            // Keep typing the answer that just arrived from where the live text had got to.
            int last = -1;
            for (int i = entries.size() - 1; i >= 0; i--) {
                if (entries.get(i).who() == GuideAiNet.WHO_BOOK) {
                    last = i;
                    break;
                }
                if (entries.get(i).who() == GuideAiNet.WHO_PLAYER) break;
            }
            typingEntry = last;
            if (last >= 0 && !entries.get(last).text().startsWith(liveText.substring(0, (int) Math.min(typed, liveText.length()))))
                typed = 0;
            if (last < 0) typed = 0;
            liveText.setLength(0);
            liveDiagrams.clear();
            if (last >= 0) pageTurn();
        }
        pending = view.pending();
        notice = view.notice();
        laidOut = null;
        rebuildWidgets();
    }

    void showLive(GuideAiNet.Live live) {
        if (pageId == null || !pending || !pageId.equals(live.pageId())) return;
        if (live.reset()) {
            liveText.setLength(0);
            typed = 0;
        }
        if (liveText.isEmpty() && !live.text().isEmpty() && typed == 0) pageTurn();
        liveText.append(live.text());
        if (!live.diagram().isEmpty()) liveDiagrams.add(live.diagram());
        if (!live.status().equals(status)) {
            status = live.status();
            flavor = "";
        }
    }

    // ---------- sound ----------

    private void pageTurn() {
        if (minecraft != null && AskSettings.sound())
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.BOOK_PAGE_TURN, 0.9f + RANDOM.nextFloat() * 0.2f, 0.35f));
    }

    /** A soft quill tick for each few words typed; quiet, varied in pitch, and never faster than about 12 a second. */
    private void quillTick() {
        long now = Util.getMillis();
        if (minecraft == null || !AskSettings.sound() || now - lastTick < 85) return;
        lastTick = now;
        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.WOODEN_BUTTON_CLICK_ON, 1.7f + RANDOM.nextFloat() * 0.4f, 0.06f));
    }

    // ---------- input ----------

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (namer != null && namer.isFocused() && (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER)) {
            saveName();
            return true;
        }
        if (key == GLFW.GLFW_KEY_ESCAPE && (naming != Naming.NOTHING || pageId == null && !moving.isEmpty())) {
            // Out of the naming or the choosing, not out of the book.
            if (naming == Naming.NOTHING || folders.isEmpty()) moving = "";
            stopNaming();
            return true;
        }
        if (input != null && pageId != null && input.isFocused() && (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER)) {
            ask();
            return true;
        }
        return super.keyPressed(key, scanCode, modifiers);
    }

    private Hot hotAt(double mouseX, double mouseY) {
        if (pageId == null || mouseY < contentTop || mouseY > contentBottom) return null;
        for (Hot h : hots) if (h.contains(mouseX, mouseY)) return h;
        return null;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && card != null && pageId != null && mouseY >= contentTop && mouseY <= contentBottom) {
            for (Spot s : spots) {
                if (!s.contains(mouseX, mouseY)) continue;
                press(s);
                return true;
            }
        }
        Hot hot = hotAt(mouseX, mouseY);
        if (hot != null && button == GLFW.GLFW_MOUSE_BUTTON_RIGHT && canSave(hot.entry)) {
            GuideAiClient.send(GuideAiNet.SAVE, pageId, GuideAiNet.drawingKey(hot.json));
            pageTurn();
            return true;
        }
        if (hot != null && hot.model != null && button == GLFW.GLFW_MOUSE_BUTTON_LEFT && hot.model.overTryButton(mouseX, mouseY)) {
            tryOut(hot);
            return true;
        }
        if (hot != null && hot.model != null && button == GLFW.GLFW_MOUSE_BUTTON_LEFT && hot.model.overSchematicButton(mouseX, mouseY)) {
            String file = BookSchematics.save(hot.model);
            if (file != null) {
                hot.model.showSaved(file);
                pageTurn();
            }
            return true;
        }
        if (hot != null && hot.model != null && button == GLFW.GLFW_MOUSE_BUTTON_LEFT && hot.model.overMoveButton(mouseX, mouseY)) {
            hot.model.togglePlaying();
            return true;
        }
        if (hot != null && hot.model != null && (button == GLFW.GLFW_MOUSE_BUTTON_LEFT || button == GLFW.GLFW_MOUSE_BUTTON_MIDDLE)) {
            dragging = hot.model;
            dragButton = button;
            return true;
        }
        boolean handled = super.mouseClicked(mouseX, mouseY, button);
        // A button that switched views was replaced, but the screen still focuses it: typing went nowhere and Space
        // pressed it again. Focus the question line instead.
        if (getFocused() != null && !children().contains(getFocused())) setFocused(namer != null ? namer : pageId != null ? input : null);
        return handled;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (dragging != null) {
            if (dragButton == GLFW.GLFW_MOUSE_BUTTON_MIDDLE) dragging.pan(dragX, dragY);
            else dragging.turn(dragX, dragY);
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (dragging != null && button == dragButton) {
            dragging = null;
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        Hot hot = hotAt(mouseX, mouseY);
        if (hot != null && hot.model != null) {
            hot.model.zoom(scrollY);
            return true;
        }
        if (pageId == null) {
            int max = Math.max(0, lines().size() - listRows());
            int next = Math.max(0, Math.min(max, listOffset - (int) Math.signum(scrollY)));
            if (next != listOffset) {
                listOffset = next;
                rebuildWidgets();
            }
        } else {
            scroll = Math.max(0, scroll - (int) (scrollY * 3 * LINE));
            stickToBottom = false;
            toCard = false;
        }
        return true;
    }

    // ---------- the book around it all ----------

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        // The guide's slate, tiled, then its frame around a sheet of its paper.
        g.blit(SLATE, 0, 0, 0, 0f, 0f, width, height, 512, 512);
        g.fill(0, 0, width, height, 0x40000000);
        // The paper runs under the frame's edges so no gap shows between them.
        g.fill(frameX + 3, frameY + 3, frameX + frameW - 3, frameY + frameH - 3, PAPER);
        g.fill(paperX, paperY, paperX + paperW, paperY + 2, PAPER_SHADE);
        g.fill(paperX, paperY + paperH - 2, paperX + paperW, paperY + paperH, PAPER_SHADE);
        g.fill(paperX, paperY, paperX + 2, paperY + paperH, PAPER_SHADE);
        g.fill(paperX + paperW - 2, paperY, paperX + paperW, paperY + paperH, PAPER_SHADE);
        nineSlice(g, FRAME, frameX, frameY, frameW, frameH, 140, 50);
        // The heading, the way the guide titles its pages: dark ink over a rule.
        String heading = pageId != null ? (title.isEmpty() ? "..." : title) : !moving.isEmpty() ? "Put in which folder?"
                : !folder.isEmpty() ? folderName(folder) : "Ask the Book";
        if (pageId == null || naming != Naming.PAGE) {
            // Bold letters are a pixel wider; the pencil sits at the end of an open page's title.
            Component h = Component.literal(heading).withStyle(ChatFormatting.BOLD);
            int room = textW - (pageId == null ? 0 : 32);
            while (font.width(h) > room && !heading.isEmpty()) {
                heading = heading.substring(0, heading.length() - 1);
                h = Component.literal(heading.stripTrailing() + "...").withStyle(ChatFormatting.BOLD);
            }
            g.drawString(font, h, paperX + (paperW - font.width(h)) / 2, paperY + 9, INK, false);
        }
        g.fill(textX + 10, paperY + 20, textX + textW - 10, paperY + 21, RULE);
        g.fill(textX + 10, paperY + 21, textX + textW - 10, paperY + 22, PAPER_SHADE);
        if (pageId != null && kind == GuideAiNet.KIND_CHAT) {
            // The question line: a strip of the frame's dark leather to write on.
            int y = inputY;
            g.fill(textX - 1, y, textX + textW - 42, y + 18, BUTTON_EDGE);
            g.fill(textX, y + 1, textX + textW - 43, y + 17, 0xFF3B2E22);
        }
        String note = font.plainSubstrByWidth("Ask the Book is AI and can make mistakes.", textW);
        g.drawString(font, note, paperX + (paperW - font.width(note)) / 2, paperY + paperH - 18, FADED, false);
    }

    /** A 9-slice of a square frame texture: corners as drawn, edges and middle stretched. */
    private static void nineSlice(GuiGraphics g, ResourceLocation tex, int x, int y, int w, int h, int size, int border) {
        int b = Math.min(border, Math.min(w, h) / 2), mid = size - 2 * border;
        int iw = w - 2 * b, ih = h - 2 * b;
        g.blit(tex, x, y, b, b, 0, 0, b, b, 256, 256);
        g.blit(tex, x + w - b, y, b, b, size - b, 0, b, b, 256, 256);
        g.blit(tex, x, y + h - b, b, b, 0, size - b, b, b, 256, 256);
        g.blit(tex, x + w - b, y + h - b, b, b, size - b, size - b, b, b, 256, 256);
        if (iw > 0) {
            g.blit(tex, x + b, y, iw, b, border, 0, mid, b, 256, 256);
            g.blit(tex, x + b, y + h - b, iw, b, border, size - b, mid, b, 256, 256);
        }
        if (ih > 0) {
            g.blit(tex, x, y + b, b, ih, 0, border, b, mid, 256, 256);
            g.blit(tex, x + w - b, y + b, b, ih, size - b, border, b, mid, 256, 256);
        }
    }

    // ---------- drawing the page ----------

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        boolean noServer = !heard && Util.getMillis() - opened > TIMEOUT_MS;
        if (!GuideAiClient.serverHasVoice() || noServer) {
            centered(g, contentTop + 10, "This server can't give the book a voice (its Create Galore Bridge is missing or older "
                    + "than yours). The written guide works as always.", FADED);
            return;
        }
        if (pageId == null) {
            if (!notice.isEmpty()) centered(g, contentTop + 2, notice, enabled ? WARN : FADED);
            else if (heard && enabled && !moving.isEmpty()) {
                GuideAiNet.Summary p = page(moving);
                g.drawString(font, font.plainSubstrByWidth("Moving: " + (p == null ? "" : p.title()), textW), textX, contentTop + 2, FADED, false);
            } else if (heard && enabled && !folder.isEmpty() && lines().isEmpty())
                centered(g, contentTop + 20, "Nothing in this folder yet. Start a new page here, or use the folder button beside "
                        + "any page to put it in.", FADED);
            else if (heard && pages.isEmpty() && folders.isEmpty() && naming == Naming.NOTHING && enabled)
                centered(g, contentTop + 20, "No pages yet. Start a new page and ask the book anything about the pack: how "
                        + "something is made, what to do next, or why a machine won't run.", FADED);
            else g.drawString(font, folder.isEmpty() ? "Your pages" : "Pages in this folder", textX, contentTop + 2, FADED, false);
            return;
        }
        advanceTyping();
        if (laidOut == null || laidOutWidth != textW || typingEntry >= 0) {
            laidOut = layout(textW, false);
            laidOutWidth = textW;
        }
        Layout page = pending ? layoutWithLive(textW) : laidOut;
        int view = contentBottom - contentTop, maxScroll = Math.max(0, page.height - view);
        if (toCard && card != null) {
            scroll = Math.min(maxScroll, cardTop);
            stickToBottom = false;
            toCard = typingEntry >= 0;
        } else {
            if (stickToBottom || scroll > maxScroll) scroll = maxScroll;
            if (scroll >= maxScroll) stickToBottom = true;
        }
        hots.clear();
        spots.clear();
        g.enableScissor(paperX, contentTop, paperX + paperW, contentBottom);
        ItemStack hovered = page.paint(g, textX, contentTop - scroll, mouseX, mouseY, contentTop, contentBottom);
        g.disableScissor();
        if (maxScroll > 0) {
            int barH = Math.max(12, view * view / page.height), barY = contentTop + (view - barH) * scroll / maxScroll;
            g.fill(paperX + paperW - 5, barY, paperX + paperW - 3, barY + barH, RULE);
        }
        if (!hovered.isEmpty()) g.renderTooltip(font, hovered, mouseX, mouseY);
    }

    private void centered(GuiGraphics g, int y, String text, int color) {
        for (FormattedCharSequence s : font.split(Component.literal(text), textW - 20)) {
            g.drawString(font, s, paperX + (paperW - font.width(s)) / 2, y, color, false);
            y += LINE;
        }
    }

    /** Types the answer out at a steady pace that speeds up when a lot is waiting, ticking the quill as it goes. */
    private void advanceTyping() {
        long now = Util.getMillis();
        double dt = lastFrame == 0 ? 0 : Math.min(0.1, (now - lastFrame) / 1000.0);
        lastFrame = now;
        String target = typingTarget();
        if (target == null) return;
        double backlog = target.length() - typed;
        if (backlog <= 0) {
            if (!pending && typingEntry >= 0) {
                typingEntry = -1;
                laidOut = null;
            }
            return;
        }
        int before = (int) typed;
        typed = Math.min(target.length(), typed + dt * (45 + backlog * 2.5));
        for (int i = before; i < (int) typed; i++) {
            if (target.charAt(i) == ' ' || target.charAt(i) == '\n') {
                quillTick();
                break;
            }
        }
    }

    private String typingTarget() {
        if (pending) return liveText.toString();
        if (typingEntry >= 0 && typingEntry < entries.size()) return entries.get(typingEntry).text();
        return null;
    }

    // ---------- layout ----------

    /** One thing on the page at a fixed spot (relative to the top of the conversation). */
    private sealed interface Piece permits Text, Icon, Box, Face, Drawn, Spinner, Shown, Model, Choice {
    }

    private record Text(int x, int y, FormattedCharSequence text, int color) implements Piece {
    }

    private record Icon(int x, int y, ItemStack stack) implements Piece {
    }

    private record Box(int x, int y, int w, int h, int fill, int edge) implements Piece {
    }

    private record Face(int x, int y) implements Piece {
    }

    /** A drawing; entry is its place in the page's entries, or -1 while the answer is still being written. */
    private record Drawn(int x, int y, int w, DiagramPainter.Drawing drawing, String json, int entry) implements Piece {
    }

    private record Model(int x, int y, int w, ModelView view, String json, int entry) implements Piece {
    }

    private record Spinner(int x, int y) implements Piece {
    }

    private record Shown(int x, int y, int w, RecipeView recipe) implements Piece {
    }

    /** The plate of a card's choice, "type your own" line or button; its words and icon are pieces of their own on top. */
    private record Choice(int x, int y, int w, int h, int question, int option) implements Piece {
    }

    private final class Layout {
        final List<Piece> pieces = new ArrayList<>();
        int height;

        /** Paints everything at the given origin; returns the item under the mouse, if any. */
        ItemStack paint(GuiGraphics g, int ox, int oy, int mouseX, int mouseY, int clipTop, int clipBottom) {
            ItemStack hovered = ItemStack.EMPTY;
            int scale = DiagramPainter.scale(textW - 24);
            boolean mouseIn = mouseY >= clipTop && mouseY <= clipBottom;
            for (Piece p : pieces) {
                switch (p) {
                    case Box b -> {
                        if (oy + b.y > clipBottom || oy + b.y + b.h < clipTop) continue;
                        plate(g, ox + b.x, oy + b.y, b.w, b.h, b.fill, b.edge);
                    }
                    case Choice c -> {
                        if (oy + c.y > clipBottom || oy + c.y + c.h < clipTop) continue;
                        Spot spot = new Spot(ox + c.x, oy + c.y, c.w, c.h, c.question, c.option);
                        boolean over = mouseIn && spot.contains(mouseX, mouseY);
                        boolean on = c.question >= 0 && c.option >= 0 && c.question < picked.length && picked[c.question] == c.option;
                        boolean off = c.question < 0 && toSend().isEmpty();
                        plate(g, spot.x, spot.y, c.w, c.h, on ? UNREAD_FILL : over && !off ? BUTTON_HOVER : BUTTON,
                                on ? 0xFF000000 | GLOW : off || c.question >= 0 && c.option < 0 && !over ? RULE : BUTTON_EDGE);
                        if (c.question < 0)
                            g.drawString(font, SEND, spot.x + (c.w - font.width(SEND)) / 2, spot.y + (c.h - 8) / 2, off ? FADED : INK, false);
                        spots.add(spot);
                    }
                    case Text t -> {
                        if (oy + t.y > clipBottom || oy + t.y + LINE < clipTop) continue;
                        g.drawString(font, t.text, ox + t.x, oy + t.y, t.color, false);
                    }
                    case Icon i -> {
                        int x = ox + i.x, y = oy + i.y;
                        if (y > clipBottom || y + 12 < clipTop) continue;
                        g.pose().pushPose();
                        g.pose().translate(x, y, 0);
                        g.pose().scale(0.75f, 0.75f, 1f);
                        g.renderItem(i.stack, 0, 0);
                        g.pose().popPose();
                        if (mouseIn && mouseX >= x && mouseX < x + 12 && mouseY >= y && mouseY < y + 12) hovered = i.stack;
                    }
                    case Face f -> {
                        if (minecraft != null && minecraft.player != null)
                            PlayerFaceRenderer.draw(g, minecraft.player.getSkin(), ox + f.x, oy + f.y, 8);
                    }
                    case Drawn d -> {
                        int dh = d.drawing.screenHeight(font, d.w, scale);
                        if (oy + d.y > clipBottom || oy + d.y + dh < clipTop) continue;
                        ItemStack h = d.drawing.paint(g, font, ox + d.x, oy + d.y, d.w, scale, mouseX, mouseY);
                        if (!h.isEmpty() && mouseIn) hovered = h;
                        Hot hot = new Hot(ox + d.x, oy + d.y, d.w, dh, d.json, d.entry, null);
                        hots.add(hot);
                        if (mouseIn && hot.contains(mouseX, mouseY) && canSave(d.entry)) saveHint(g, hot);
                    }
                    case Model m -> {
                        int mh = m.view.screenHeight(font, m.w);
                        if (oy + m.y > clipBottom || oy + m.y + mh < clipTop) continue;
                        Hot hot = new Hot(ox + m.x, oy + m.y, m.w, mh, m.json, m.entry, m.view);
                        boolean over = mouseIn && hot.contains(mouseX, mouseY);
                        m.view.tryLabel = tryLabel(m.view, m.entry);
                        m.view.paint(g, font, ox + m.x, oy + m.y, m.w, over || dragging == m.view
                                ? (canSave(m.entry) ? "Drag to turn, middle-drag to move, scroll to zoom, right-click to keep as a page"
                                        : "Drag to turn, middle-drag to move, scroll to zoom")
                                : null);
                        hots.add(hot);
                    }
                    case Spinner s -> drawSpinner(g, ox + s.x, oy + s.y);
                    case Shown r -> {
                        ItemStack h = r.recipe.paint(g, font, ox + r.x, oy + r.y, r.w, mouseX, mouseY);
                        if (!h.isEmpty() && mouseIn) hovered = h;
                    }
                }
            }
            return hovered;
        }
    }

    // ---------- trying a build out ----------

    /** The model whose button was pressed once and asks to be pressed again before a diamond goes, and until when. */
    private ModelView paying;
    private long payingUntil;
    /** The model whose button was pressed last, to show the server's answer on. */
    private ModelView trying;

    /** What the button on a model says; null while there is no trying it out (another server, an answer still being written). */
    private String tryLabel(ModelView view, int entry) {
        if (entry < 0 || pageId == null || pageId.isEmpty() || !TrialClient.available()) return null;
        if (TrialClient.paid(pageId)) return TrialClient.inside() ? "Set this one up here" : "Imagine it";
        if (view == paying && Util.getMillis() < payingUntil) return "Click again to pay 1 diamond";
        return "Imagine it (1 diamond)";
    }

    private void tryOut(Hot hot) {
        trying = hot.model;
        if (!TrialClient.paid(pageId) && !(hot.model == paying && Util.getMillis() < payingUntil)) {
            paying = hot.model;
            payingUntil = Util.getMillis() + 5000;
            pageTurn();
            return;
        }
        paying = null;
        TrialClient.tryOut(pageId, GuideAiNet.drawingKey(hot.json));
        // Already in there: closing the book lets the server set it up.
        if (TrialClient.inside() && minecraft != null) minecraft.setScreen(null);
    }

    void refused(String why) {
        if (trying != null) trying.refused(why);
    }

    private boolean canSave(int entry) {
        return entry >= 0 && kind == GuideAiNet.KIND_CHAT && pageId != null && !pageId.isEmpty();
    }

    /** "Right-click to save" in the drawing's bottom corner while the mouse is over it. */
    private void saveHint(GuiGraphics g, Hot hot) {
        String hint = "Right-click to save as a page";
        int hw = font.width(hint) + 6, x = hot.x + hot.w - hw - 4, y = hot.y + hot.h - 13;
        g.pose().pushPose();
        g.pose().translate(0, 0, 300);
        g.fill(x, y, x + hw, y + 10, 0xEEF9EED2);
        g.drawString(font, hint, x + 3, y + 1, FADED, false);
        g.pose().popPose();
    }

    /** A box with its corners cut, the way the guide draws its little plates. */
    private static void plate(GuiGraphics g, int x, int y, int w, int h, int fill, int edge) {
        g.fill(x + 1, y, x + w - 1, y + h, edge);
        g.fill(x, y + 1, x + w, y + h - 1, edge);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, fill);
    }

    private Layout layoutWithLive(int w) {
        Layout page = layout(w, true);
        String shown = liveText.substring(0, (int) Math.min(typed, liveText.length()));
        int y = page.height;
        if (!shown.isEmpty() || !liveDiagrams.isEmpty()) y = addBook(page, y, shown, liveDiagrams, List.of(), w, true);
        page.pieces.add(new Spinner(0, y));
        page.height = y + 18;
        return page;
    }

    private Layout layout(int w, boolean live) {
        Layout page = new Layout();
        int y = 2;
        boolean afterAnswer = false;
        for (int i = 0; i < entries.size(); i++) {
            GuideAiNet.Entry e = entries.get(i);
            if (e.who() == GuideAiNet.WHO_DIAGRAM) {
                // Drawn with the answer before it; on a saved page it stands on its own.
                if (!afterAnswer) y = addDrawing(page, y + 2, e.text(), 0, w - 12, i) + 8;
                continue;
            }
            afterAnswer = e.who() == GuideAiNet.WHO_BOOK;
            // A card stands under the line the book wrote before it, if any.
            if (afterAnswer || e.who() == GuideAiNet.WHO_CARD && (i == 0 || entries.get(i - 1).who() == GuideAiNet.WHO_PLAYER)) cardTop = y;
            switch (e.who()) {
                case GuideAiNet.WHO_PLAYER -> y = addPlayer(page, y, e.text(), w);
                case GuideAiNet.WHO_BOOK -> {
                    List<String> diagrams = new ArrayList<>();
                    List<Integer> at = new ArrayList<>();
                    for (int j = i + 1; j < entries.size() && entries.get(j).who() == GuideAiNet.WHO_DIAGRAM; j++) {
                        diagrams.add(entries.get(j).text());
                        at.add(j);
                    }
                    String text = e.text();
                    boolean typing = i == typingEntry;
                    if (typing) text = text.substring(0, (int) Math.min(typed, text.length()));
                    y = addBook(page, y, text, diagrams, at, w, typing);
                }
                case GuideAiNet.WHO_CARD -> y = addCard(page, y, cards.computeIfAbsent(e.text(), AskCard::parse),
                        card != null && e.text().equals(cardJson) && i == lastCard(), i == 0 || entries.get(i - 1).who() == GuideAiNet.WHO_PLAYER, w);
                default -> y = addNote(page, y, e.text(), w, FADED);
            }
        }
        if (entries.isEmpty() && !pending && !live)
            y = addNote(page, y + 6, "Ask anything about the pack: how something is made, what to do next, why a machine won't "
                    + "run, or what you're looking at. The book sees what you see and carry and the chests you've opened nearby, "
                    + "never the map, and draws a diagram or builds a little 3D model when a picture helps.", w, FADED);
        if (!notice.isEmpty()) y = addNote(page, y, notice, w, notice.startsWith("Saved as") ? FADED : WARN);
        page.height = y;
        return page;
    }

    /** The player's question: a tan note on the right with their face beside it. */
    private int addPlayer(Layout page, int y, String text, int w) {
        int maxW = Math.max(60, w * 7 / 10);
        List<FormattedCharSequence> lines = font.split(Component.literal(text), maxW - 12);
        int inner = 0;
        for (FormattedCharSequence l : lines) inner = Math.max(inner, font.width(l));
        int bw = inner + 12, bh = lines.size() * LINE + 7, right = w - 12, x = right - bw;
        page.pieces.add(new Box(x, y, bw, bh, YOU_FILL, YOU_EDGE));
        for (int i = 0; i < lines.size(); i++) page.pieces.add(new Text(x + 6, y + 4 + i * LINE, lines.get(i), INK));
        page.pieces.add(new Face(w - 8, y + bh - 9));
        return y + bh + 10;
    }

    private int lastCard() {
        for (int i = entries.size() - 1; i >= 0; i--) if (entries.get(i).who() == GuideAiNet.WHO_CARD) return i;
        return -1;
    }

    /**
     * A card of choices: each question over its options, two to a row where they fit, then a line for an answer of the
     * player's own. One question sends on the click; more get a button. Once answered only its questions stay, since the
     * player's note under it says what they chose. alone: nothing of the book's stands before it, so it gets the picture.
     */
    private int addCard(Layout page, int y, AskCard c, boolean open, boolean alone, int w) {
        if (alone) page.pieces.add(new Icon(0, y, fieldGuide()));
        int x = 16, aw = w - 16 - 12;
        if (!open) {
            for (AskCard.Question q : c.questions()) {
                for (FormattedCharSequence s : font.split(Component.literal(q.question()).withStyle(ChatFormatting.ITALIC), aw)) {
                    page.pieces.add(new Text(x, y, s, FADED));
                    y += LINE;
                }
            }
            return y + 10;
        }
        int columns = aw >= 260 ? 2 : 1, cw = (aw - (columns - 1) * 4) / columns;
        for (int qi = 0; qi < c.questions().size(); qi++) {
            AskCard.Question q = c.questions().get(qi);
            for (FormattedCharSequence s : font.split(Component.literal(q.question()).withStyle(ChatFormatting.BOLD), aw)) {
                page.pieces.add(new Text(x, y, s, HEAD));
                y += LINE;
            }
            y += 2;
            for (int from = 0; from < q.options().size(); from += columns) {
                int to = Math.min(q.options().size(), from + columns), rowH = 0;
                List<List<FormattedCharSequence>> labels = new ArrayList<>(), details = new ArrayList<>();
                for (int oi = from; oi < to; oi++) {
                    AskCard.Option o = q.options().get(oi);
                    int tw = cw - 10 - (stackOf(o.icon()).isEmpty() ? 0 : 15);
                    labels.add(font.split(Component.literal(o.label()).withStyle(ChatFormatting.BOLD), tw));
                    details.add(o.detail().isEmpty() ? List.of() : font.split(Component.literal(o.detail()), tw));
                    rowH = Math.max(rowH, (labels.get(oi - from).size() + details.get(oi - from).size()) * LINE + 8);
                }
                for (int oi = from; oi < to; oi++) {
                    int cx = x + (oi - from) * (cw + 4), ty = y + 5;
                    page.pieces.add(new Choice(cx, y, cw, rowH, qi, oi));
                    ItemStack icon = stackOf(q.options().get(oi).icon());
                    if (!icon.isEmpty()) page.pieces.add(new Icon(cx + 5, y + 4, icon));
                    int tx = cx + 5 + (icon.isEmpty() ? 0 : 15);
                    for (FormattedCharSequence s : labels.get(oi - from)) {
                        page.pieces.add(new Text(tx, ty, s, INK));
                        ty += LINE;
                    }
                    for (FormattedCharSequence s : details.get(oi - from)) {
                        page.pieces.add(new Text(tx, ty, s, FADED));
                        ty += LINE;
                    }
                }
                y += rowH + 4;
            }
            y += 4;
        }
        boolean button = c.questions().size() > 1;
        Component own = Component.literal(button ? "Skip any you don't mind, or type your own answer below."
                : "None of these? Type your own answer below.").withStyle(ChatFormatting.ITALIC);
        int bw = button ? font.width(SEND) + 16 : 0, ow = aw - (button ? bw + 4 : 0);
        List<FormattedCharSequence> lines = font.split(own, ow - 10);
        int h = Math.max(16, lines.size() * LINE + 6);
        page.pieces.add(new Choice(x, y, ow, h, 0, -1));
        for (int i = 0; i < lines.size(); i++) page.pieces.add(new Text(x + 5, y + 4 + i * LINE, lines.get(i), FADED));
        if (button) page.pieces.add(new Choice(x + ow + 4, y, bw, h, -1, -1));
        return y + h + 10;
    }

    private int addNote(Layout page, int y, String text, int w, int color) {
        for (FormattedCharSequence s : font.split(Component.literal(text).withStyle(ChatFormatting.ITALIC), w - 30)) {
            page.pieces.add(new Text((w - font.width(s)) / 2, y, s, color));
            y += LINE;
        }
        return y + 8;
    }

    private static ItemStack fieldGuide() {
        return new ItemStack(BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath("modonomicon", "modonomicon_red"))
                .orElse(Items.BOOK));
    }

    /**
     * The book's answer on the left, under a small picture of the guide, in the shape it was written: headings,
     * bullets (with item icons where the book named an item), bold words and drawings. Each [diagram N] line becomes
     * drawing N; drawings it never placed go at the end.
     */
    private int addBook(Layout page, int y, String text, List<String> diagrams, List<Integer> at, int w, boolean partial) {
        page.pieces.add(new Icon(0, y, fieldGuide()));
        int x = 16, aw = w - 16 - 12;
        if (partial) text = hideUnfinished(text);
        boolean[] placed = new boolean[diagrams.size()];
        String[] lines = text.strip().split("\n", -1);
        boolean first = true, gap = false;
        int top = y;
        for (int li = 0; li < lines.length; li++) {
            String line = lines[li];
            if (line.isBlank()) {
                gap = true;
                continue;
            }
            if (!first && gap) y += 5;
            gap = false;
            Matcher m = DIAGRAM_MARK.matcher(line);
            if (m.matches()) {
                int n = Integer.parseInt(m.group(1)) - 1;
                if (n >= 0 && n < diagrams.size()) {
                    y = addDrawing(page, y + 2, diagrams.get(n), x, aw, n < at.size() ? at.get(n) : -1) + 4;
                    placed[n] = true;
                    first = false;
                }
                continue;
            }
            Matcher rm = RECIPE_MARK.matcher(line);
            if (rm.matches()) {
                RecipeView r = recipes.computeIfAbsent(rm.group(1), RecipeView::of);
                page.pieces.add(new Shown(x, y, aw, r));
                y += r.height(font) + 2;
                first = false;
                continue;
            }
            // While typing, a half-typed "[diagram" line stays hidden until it is complete.
            if (partial && li == lines.length - 1 && line.stripLeading().startsWith("[")) continue;
            Matcher hd = HEADING.matcher(line);
            Matcher bl = BULLET.matcher(line);
            Matcher nm = NUMBERED.matcher(line);
            if (hd.matches()) {
                if (!first) y += 4;
                MutableComponent c = rich(hd.group(1).replace("**", "")).withStyle(s -> s.withBold(true));
                for (FormattedCharSequence s : font.split(c, aw)) {
                    page.pieces.add(new Text(x, y, s, HEAD));
                    y += LINE;
                }
                page.pieces.add(new Box(x, y, Math.min(aw, 120), 1, RULE, RULE));
                y += 4;
            } else if (bl.matches() || nm.matches()) {
                int level = Math.min(2, (bl.matches() ? bl.group(1) : nm.group(1)).replace("\t", "  ").length() / 2);
                String body = bl.matches() ? bl.group(2) : nm.group(3);
                int bx = x + level * 10;
                Matcher item = LEADING_ITEM.matcher(body);
                ItemStack icon = item.matches() ? stackOf(item.group(1)) : ItemStack.EMPTY;
                int tx;
                if (!icon.isEmpty()) {
                    page.pieces.add(new Icon(bx, y - 2, icon));
                    // The icon's name leads the line, unless the book already wrote it there.
                    String name = itemName(item.group(1)), rest = item.group(2);
                    body = rest.toLowerCase(java.util.Locale.ROOT).replace("**", "").startsWith(name.toLowerCase(java.util.Locale.ROOT))
                            ? rest : name + (rest.isEmpty() ? "" : " " + rest);
                    tx = bx + 14;
                } else if (bl.matches()) {
                    page.pieces.add(new Text(bx + 2, y, Component.literal("•").getVisualOrderText(), FADED));
                    tx = bx + 9;
                } else {
                    String label = nm.group(2) + ".";
                    page.pieces.add(new Text(bx, y, Component.literal(label).getVisualOrderText(), FADED));
                    tx = bx + Math.max(9, font.width(label) + 3);
                }
                for (FormattedCharSequence s : font.split(rich(body), x + aw - tx)) {
                    page.pieces.add(new Text(tx, y, s, INK));
                    y += LINE;
                }
                y += 1;
            } else {
                for (FormattedCharSequence s : font.split(rich(line.strip()), aw)) {
                    page.pieces.add(new Text(x, y, s, INK));
                    y += LINE;
                }
            }
            first = false;
        }
        if (!partial)
            for (int i = 0; i < diagrams.size(); i++)
                if (!placed[i]) y = addDrawing(page, y + 2, diagrams.get(i), x, aw, i < at.size() ? at.get(i) : -1) + 4;
        return Math.max(y, top + 14) + 10;
    }

    private int addDrawing(Layout page, int y, String json, int x, int w, int entry) {
        if (ModelView.isModel(json)) {
            ModelView m = models.computeIfAbsent(json, ModelView::parse);
            page.pieces.add(new Model(x, y, w, m, json, entry));
            return y + m.screenHeight(font, w);
        }
        DiagramPainter.Drawing d = drawings.computeIfAbsent(json, DiagramPainter::parse);
        page.pieces.add(new Drawn(x, y, w, d, json, entry));
        return y + d.screenHeight(font, w, DiagramPainter.scale(textW - 24));
    }

    /** While typing, a half-written **bold** or {item} at the very end stays hidden until it is complete. */
    private static String hideUnfinished(String text) {
        int brace = text.lastIndexOf('{');
        if (brace >= 0 && text.indexOf('}', brace) < 0) text = text.substring(0, brace);
        int stars = 0;
        for (int i = text.indexOf("**"); i >= 0; i = text.indexOf("**", i + 2)) stars++;
        if (stars % 2 == 1) {
            int last = text.lastIndexOf("**");
            text = text.substring(0, last) + text.substring(last + 2);
        }
        return text;
    }

    /**
     * Inline markup: **bold** (which may hold item ids), {item ids} as the item's name, `code` as plain words. An id written
     * with its name straight after it ("{create:attribute_filter} Attribute Filter") shows the name once.
     */
    private static MutableComponent rich(String text) {
        MutableComponent out = Component.empty();
        Matcher m = INLINE.matcher(text);
        int at = 0;
        while (m.find()) {
            if (m.start() < at) continue;
            if (m.start() > at) out.append(Component.literal(text.substring(at, m.start())));
            at = m.end();
            if (m.group(1) != null) out.append(rich(m.group(1)).withStyle(Style.EMPTY.withBold(true)));
            else if (m.group(2) != null) {
                String name = itemName(m.group(2));
                out.append(Component.literal(name).withStyle(Style.EMPTY.withBold(true)));
                int skip = at;
                while (skip < text.length() && text.charAt(skip) == ' ') skip++;
                if (text.regionMatches(true, skip, name, 0, name.length())) at = skip + name.length();
            } else out.append(Component.literal(m.group(3)));
        }
        if (at < text.length()) out.append(Component.literal(text.substring(at)));
        return out;
    }

    private static ItemStack stackOf(String id) {
        ResourceLocation rl = ResourceLocation.tryParse(id);
        if (rl == null) return ItemStack.EMPTY;
        return BuiltInRegistries.ITEM.getOptional(rl).map(ItemStack::new).orElse(ItemStack.EMPTY);
    }

    private static String itemName(String id) {
        ItemStack s = stackOf(id);
        if (!s.isEmpty()) return s.getHoverName().getString();
        String path = id.substring(id.indexOf(':') + 1).replace('_', ' ');
        return path.isEmpty() ? id : Character.toUpperCase(path.charAt(0)) + path.substring(1);
    }

    private void drawSpinner(GuiGraphics g, int x, int y) {
        long now = Util.getMillis();
        if (flavor.isEmpty() || now - flavorSince > 3200) {
            List<String> words = FLAVOR.getOrDefault(status, FLAVOR.get("thinking"));
            String next = words.get(RANDOM.nextInt(words.size()));
            if (words.size() > 1) while (next.equals(flavor)) next = words.get(RANDOM.nextInt(words.size()));
            flavor = next;
            flavorSince = now;
        }
        drawCog(g, x, y, 0.75f);
        String dots = ".".repeat((int) (now / 400 % 4));
        g.drawString(font, Component.literal(flavor + dots).withStyle(ChatFormatting.ITALIC), x + 16, y + 2, FADED, false);
    }

    /** A turning cog, the way a Create machine shows it is working; 1 is an item's full 16 pixels. */
    private static void drawCog(GuiGraphics g, int x, int y, float size) {
        ItemStack cog = new ItemStack(BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath("create", "cogwheel"))
                .orElse(Items.CLOCK));
        float half = 8 * size;
        g.pose().pushPose();
        g.pose().translate(x + half, y + half, 0);
        g.pose().mulPose(com.mojang.math.Axis.ZP.rotationDegrees((Util.getMillis() % 3600) / 10f));
        g.pose().scale(size, size, 1f);
        g.pose().translate(-8, -8, 0);
        g.renderItem(cog, 0, 0);
        g.pose().popPose();
    }

    /** A soft green glow that breathes around something with an unread answer. */
    private static void glowAround(GuiGraphics g, int x, int y, int w, int h) {
        double breath = 0.5 + 0.5 * Math.sin(Util.getMillis() / 450.0);
        for (int i = 3; i >= 1; i--) {
            int alpha = (int) ((40 + 60 * breath) / i);
            g.fill(x - i, y - i, x + w + i, y + h + i, alpha << 24 | GLOW);
        }
    }

    @Override
    public void onClose() {
        if (minecraft != null) minecraft.setScreen(parent);
    }

    /** Every two seconds what they typed is written down, so a crash costs a few words at most. */
    @Override
    public void tick() {
        super.tick();
        if (++ticks % 40 == 0) AskDrafts.leave(pageId, folder);
    }

    /** Closed or left for another screen: answers from now on are unread and come as a notice. */
    @Override
    public void removed() {
        GuideAiClient.send(GuideAiNet.AWAY, "", "");
        AskDrafts.leave(pageId, folder);
        super.removed();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // ---------- widgets in the guide's style ----------

    /** A small plate of the guide's paper with a brown edge and ink lettering. */
    private final class BookButton extends AbstractButton {
        Runnable action;
        boolean glow;

        BookButton(int x, int y, int w, int h, Component label, Runnable action) {
            super(x, y, w, h, label);
            this.action = action;
        }

        @Override
        public void onPress() {
            if (action != null) action.run();
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            boolean lit = active && (isHovered() || isFocused());
            if (glow) glowAround(g, getX(), getY(), width, height);
            plate(g, getX(), getY(), width, height, glow ? UNREAD_FILL : lit ? BUTTON_HOVER : BUTTON, active ? BUTTON_EDGE : RULE);
            if (lit) g.fill(getX() + 1, getY() + height - 2, getX() + width - 1, getY() + height - 1, RULE);
            Component label = getMessage();
            g.drawString(font, label, getX() + (width - font.width(label)) / 2, getY() + (height - 8) / 2, active ? INK : FADED, false);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }
    }

    /** A tiny button with a picture on it, for the ends of the list's rows. */
    private final class IconButton extends AbstractButton {
        static final String[] PIN = {"..###..", "..###..", "..###..", ".#####.", "...#...", "...#...", "...#..."};
        static final String[] FOLDER = {"###....", "#######", "#.....#", "#.....#", "#.....#", "#######", "......."};
        static final String[] PENCIL = {".....#.", "....###", "...###.", "..###..", ".###...", "###....", "##....."};
        static final String[] CROSS = {".......", ".#...#.", "..#.#..", "...#...", "..#.#..", ".#...#.", "......."};
        private final String[] picture;
        private final String hint;
        private final Runnable action;
        /** Pressed in: what it does is on now. */
        boolean on;
        /** Asks for a second click, with this hint, before it does what can't be undone. */
        String confirm = "";
        private boolean armed;

        IconButton(int x, int y, String[] picture, String hint, Runnable action) {
            super(x, y, 13, 13, Component.literal(hint));
            this.picture = picture;
            this.hint = hint;
            this.action = action;
            setTooltip(Tooltip.create(Component.literal(hint)));
        }

        @Override
        public void onPress() {
            if (confirm.isEmpty() || armed) action.run();
            else arm(true);
        }

        private void arm(boolean now) {
            armed = now;
            setMessage(Component.literal(now ? confirm : hint));
            setTooltip(Tooltip.create(getMessage()));
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            if (armed && !isHovered() && !isFocused()) arm(false);
            boolean lit = isHovered() || isFocused();
            plate(g, getX(), getY(), width, height, armed ? WARN : on ? HEAD : lit ? BUTTON_HOVER : BUTTON, lit || on ? BUTTON_EDGE : RULE);
            int ink = armed || on ? PAPER : lit ? INK : FADED;
            for (int row = 0; row < picture.length; row++)
                for (int col = 0; col < picture[row].length(); col++)
                    if (picture[row].charAt(col) == '#') g.fill(getX() + 3 + col, getY() + 3 + row, getX() + 4 + col, getY() + 4 + row, ink);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }
    }

    /** A folder in the list, or (with none) the line that takes a page out of its folder. */
    private final class FolderRow extends AbstractButton {
        private final Runnable action;
        private final boolean none, unread;
        private final String meta;

        FolderRow(int x, int y, int w, int h, GuideAiNet.Folder folder, Runnable action) {
            super(x, y, w, h, Component.literal(folder == null ? "Not in a folder" : folder.name()));
            this.action = action;
            this.none = folder == null;
            int held = 0, fresh = 0;
            for (GuideAiNet.Summary p : pages) {
                if (none || !p.folder().equals(folder.id())) continue;
                held++;
                if (GuideAiClient.unread.contains(p.id())) fresh++;
            }
            this.unread = fresh > 0 && moving.isEmpty();
            this.meta = none ? "Back among all your pages" : (held == 0 ? "Empty" : held + (held == 1 ? " page" : " pages"))
                    + (unread ? fresh == 1 ? ", a new answer" : ", " + fresh + " new answers" : "");
        }

        @Override
        public void onPress() {
            action.run();
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            if (unread) glowAround(g, getX(), getY(), width, height);
            if (unread) plate(g, getX(), getY(), width, height, UNREAD_FILL, 0xFF000000 | GLOW);
            else if (isHovered() || isFocused()) plate(g, getX(), getY(), width, height, ROW_HOVER, RULE);
            g.renderItem(new ItemStack(none ? Items.PAPER : Items.BOOK), getX() + 3, getY() + 3);
            g.drawString(font, font.plainSubstrByWidth(getMessage().getString(), width - 28), getX() + 24, getY() + 3, INK, false);
            g.drawString(font, meta, getX() + 24, getY() + 12, unread ? 0xFF2F6B22 : FADED, false);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }
    }

    /** One of the player's pages in the list, like a line in the guide's table of contents. */
    private final class PageRow extends AbstractButton {
        private final GuiGraphicsSummary summary;

        PageRow(int x, int y, int w, int h, GuideAiNet.Summary p) {
            super(x, y, w, h, Component.literal(p.title()));
            this.summary = new GuiGraphicsSummary(p);
        }

        @Override
        public void onPress() {
            open(summary.page.id(), summary.page.kind());
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            boolean unread = GuideAiClient.unread.contains(summary.page.id());
            if (unread) {
                glowAround(g, getX(), getY(), width, height);
                plate(g, getX(), getY(), width, height, UNREAD_FILL, 0xFF000000 | GLOW);
            } else if (isHovered() || isFocused()) {
                plate(g, getX(), getY(), width, height, ROW_HOVER, RULE);
            }
            if (summary.page.writing()) drawCog(g, getX() + 3, getY() + 3, 1f);
            else g.renderItem(icon(summary.page.kind()), getX() + 3, getY() + 3);
            int tx = getX() + 24, tw = width - 28;
            g.drawString(font, font.plainSubstrByWidth(summary.page.title(), tw), tx, getY() + 3, INK, false);
            String unsent = AskDrafts.get(summary.page.id()), in = folder.isEmpty() ? folderName(summary.page.folder()) : "";
            String meta = summary.page.writing() ? "The book is writing" + ".".repeat((int) (Util.getMillis() / 400 % 4))
                    : summary.page.asks() ? "The book is waiting for your choice"
                    : unread ? "New answer, " + summary.meta
                    : !unsent.isEmpty() ? "Not sent yet: " + unsent : (in.isEmpty() ? "" : "In " + in + ", ") + summary.meta;
            g.drawString(font, font.plainSubstrByWidth(meta, tw), tx, getY() + 12, unread ? 0xFF2F6B22 : FADED, false);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }
    }

    private static ItemStack icon(int kind) {
        return switch (kind) {
            case GuideAiNet.KIND_DRAWING -> new ItemStack(Items.PAINTING);
            case GuideAiNet.KIND_MODEL -> new ItemStack(BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath("create", "schematic"))
                    .orElse(Items.MAP));
            default -> new ItemStack(Items.PAPER);
        };
    }

    private record GuiGraphicsSummary(GuideAiNet.Summary page, String meta) {
        GuiGraphicsSummary(GuideAiNet.Summary page) {
            this(page, (switch (page.kind()) {
                case GuideAiNet.KIND_DRAWING -> "Saved drawing";
                case GuideAiNet.KIND_MODEL -> "Saved 3D model";
                default -> page.questions() + (page.questions() == 1 ? " question" : " questions");
            }) + ", last used " + DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(new Date(page.updated())));
        }
    }
}
