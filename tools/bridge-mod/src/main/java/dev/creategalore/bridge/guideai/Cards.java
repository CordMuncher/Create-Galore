package dev.creategalore.bridge.guideai;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;

/**
 * The book's question cards (ask_player): when a request is wide open ("make me a plane"), the book puts a few
 * questions with choices on the page instead of guessing, the ones that matter most first. The player clicks choices,
 * leaves any they don't mind to the book, or types an answer of their own, which comes back as their next message on the page. A card stays open until the book has answered it.
 */
final class Cards {
    static final String TOOL = "ask_player";
    /** The book is told to ask as little as it can; this only stops a card that has turned into an exam. */
    private static final int MAX_QUESTIONS = 8, MIN_OPTIONS = 2, MAX_OPTIONS = 4;
    private static final int MAX_TOPIC = 20, MAX_ASK = 160, MAX_LABEL = 40, MAX_DETAIL = 110;
    /** What the call gets back at once; the player's choice follows it as their next message. */
    static final String SHOWN = "The card is on the page. What they choose or write comes next.";
    static final String ASKED_ALREADY = "Not shown: they have just answered a card of yours. Work from what they said, pick the "
            + "rest yourself and say in a few words what you picked.";
    static final String ONE_CARD = "Not shown: one card at a time, and one is on the page already.";

    private Cards() {
    }

    static JsonObject definition() {
        JsonObject option = new JsonObject();
        option.add("label", WorldTools.prop("string", "A few words."));
        option.add("detail", WorldTools.prop("string", "One line: what they get, what it takes."));
        option.add("icon", WorldTools.prop("string", "Id of an item for it."));
        JsonObject question = new JsonObject();
        question.add("topic", WorldTools.prop("string", "One or two words, such as Size."));
        question.add("question", WorldTools.prop("string", "The question, in one short sentence."));
        question.add("options", list(option, "2 to 4. They can always type their own, so no 'other'."));
        JsonObject props = new JsonObject();
        props.add("questions", list(question, "Mostly 1 to 3."));
        return WorldTools.tool(TOOL, "Puts a card of choices on the page and ends your turn; what they pick, or type instead, is "
                + "their next message. For a request that leaves open what would change the answer, when nothing they said on this "
                + "page, hold or built settles it: 'make me a plane' may mean one to build today or one to work towards, fast or "
                + "roomy. Also when several of their builds could be the one they mean. Never ask what they told you, what you can "
                + "look up, or for a go-ahead: a clear request gets its answer, and a small gap your own pick. Ask as little as "
                + "the build needs: what decides it first, details (seats, speed or hauling) last, as they may skip any. Give real, "
                + "different options that suit how far along they are, and write one line before the call.", props);
    }

    private static JsonObject list(JsonObject properties, String description) {
        JsonObject item = new JsonObject();
        item.addProperty("type", "object");
        item.add("properties", properties);
        JsonArray required = new JsonArray();
        properties.keySet().forEach(required::add);
        item.add("required", required);
        item.addProperty("additionalProperties", false);
        JsonObject array = WorldTools.prop("array", description);
        array.add("items", item);
        return array;
    }

    /**
     * Checks a card and trims it to what the page shows (an unknown icon is left out). Returns what is wrong with it for
     * the book to fix, or null when it can go on the page.
     */
    static String check(JsonObject card) {
        JsonArray questions = array(card, "questions");
        if (questions.isEmpty() || questions.size() > MAX_QUESTIONS)
            return "Not shown: a card has 1 to " + MAX_QUESTIONS + " questions, this one has " + questions.size() + ".";
        for (JsonElement qe : questions) {
            if (!qe.isJsonObject()) return "Not shown: each question is an object.";
            JsonObject q = qe.getAsJsonObject();
            String problem = trim(q, "topic", MAX_TOPIC);
            if (problem == null) problem = trim(q, "question", MAX_ASK);
            if (problem != null) return problem;
            JsonArray options = array(q, "options");
            if (options.size() < MIN_OPTIONS || options.size() > MAX_OPTIONS)
                return "Not shown: '" + GuideText.string(q, "question") + "' has " + options.size() + " options; give "
                        + MIN_OPTIONS + " to " + MAX_OPTIONS + ".";
            Set<String> labels = new HashSet<>();
            for (JsonElement oe : options) {
                if (!oe.isJsonObject()) return "Not shown: each option is an object.";
                JsonObject o = oe.getAsJsonObject();
                problem = trim(o, "label", MAX_LABEL);
                if (problem == null && !GuideText.string(o, "detail").isBlank()) problem = trim(o, "detail", MAX_DETAIL);
                if (problem != null) return problem;
                if (!labels.add(GuideText.string(o, "label").toLowerCase(Locale.ROOT)))
                    return "Not shown: two options are both called '" + GuideText.string(o, "label") + "'.";
                ResourceLocation icon = ResourceLocation.tryParse(GuideText.string(o, "icon"));
                if (icon == null || !BuiltInRegistries.ITEM.containsKey(icon)) o.addProperty("icon", "");
            }
        }
        return null;
    }

    /** One line of plain text, short enough for its place on the card. */
    private static String trim(JsonObject o, String key, int max) {
        String s = GuideText.string(o, key).replaceAll("[\\p{Cntrl}\\s]+", " ").replace("**", "").strip();
        if (s.isEmpty()) return "Not shown: a " + key + " is empty.";
        if (s.length() > max) return "Not shown: the " + key + " '" + s + "' is " + s.length() + " characters; " + max + " fit.";
        o.addProperty(key, s);
        return null;
    }

    private static JsonArray array(JsonObject o, String key) {
        return o.has(key) && o.get(key).isJsonArray() ? o.getAsJsonArray(key) : new JsonArray();
    }

    /**
     * Whether the page's last word from the book is a card the player hasn't had an answer to yet (a question of theirs
     * that failed leaves the card open).
     */
    public static boolean open(List<GuideAiNet.Entry> entries) {
        for (int i = entries.size() - 1; i >= 0; i--) {
            int who = entries.get(i).who();
            if (who == GuideAiNet.WHO_CARD) return true;
            if (who == GuideAiNet.WHO_BOOK) return false;
        }
        return false;
    }

    /** Whether the very last thing on the page is a card, so what the player sends now belongs to the same request. */
    static boolean justAsked(List<GuideAiNet.Entry> entries) {
        return !entries.isEmpty() && entries.get(entries.size() - 1).who() == GuideAiNet.WHO_CARD;
    }
}
