package dev.creategalore.bridge.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.List;

/** A card of choices as the server sent it (guideai/Cards checked it), and the words an answer to it is sent as. */
record AskCard(List<Question> questions) {
    record Option(String label, String detail, String icon) {
    }

    record Question(String topic, String question, List<Option> options) {
    }

    /** A card that can't be read has no questions, and the page just shows the question line. */
    static AskCard parse(String json) {
        List<Question> questions = new ArrayList<>();
        try {
            for (JsonElement qe : JsonParser.parseString(json).getAsJsonObject().getAsJsonArray("questions")) {
                JsonObject q = qe.getAsJsonObject();
                List<Option> options = new ArrayList<>();
                for (JsonElement oe : q.getAsJsonArray("options")) {
                    JsonObject o = oe.getAsJsonObject();
                    options.add(new Option(text(o, "label"), text(o, "detail"), text(o, "icon")));
                }
                questions.add(new Question(text(q, "topic"), text(q, "question"), List.copyOf(options)));
            }
        } catch (RuntimeException e) {
            return new AskCard(List.of());
        }
        return new AskCard(List.copyOf(questions));
    }

    private static String text(JsonObject o, String key) {
        return o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsString() : "";
    }

    /**
     * The player's answer in words: their pick, or one "Topic: pick" line per question on a longer card, then what they
     * typed. Questions they left alone go to the book. Empty while nothing is picked or typed.
     */
    String answer(int[] picked, String typed) {
        List<String> lines = new ArrayList<>();
        int left = 0;
        for (int i = 0; i < questions.size(); i++) {
            Question q = questions.get(i);
            if (i >= picked.length || picked[i] < 0 || picked[i] >= q.options.size()) left++;
            else lines.add((questions.size() > 1 ? q.topic + ": " : "") + q.options.get(picked[i]).label);
        }
        if (!typed.isEmpty()) lines.add(typed);
        else if (!lines.isEmpty() && left > 0) lines.add("The rest: you choose");
        return String.join("\n", lines);
    }
}
