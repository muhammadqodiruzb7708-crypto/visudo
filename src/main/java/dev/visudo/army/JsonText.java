package dev.visudo.army;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

/** Pulls a JSON object out of text that may have prose or a code fence around it (AI answers do). */
public final class JsonText {
    private JsonText() {
    }

    public static JsonObject extractObject(String text) {
        if (text == null || text.isBlank()) throw new IllegalArgumentException("javob bo'sh");
        int from = 0;
        while (true) {
            int start = text.indexOf('{', from);
            if (start < 0) throw new IllegalArgumentException("javobda JSON topilmadi");
            int end = balancedEnd(text, start);
            if (end > 0) {
                try {
                    JsonElement e = JsonParser.parseString(text.substring(start, end + 1));
                    if (e.isJsonObject()) return e.getAsJsonObject();
                } catch (JsonParseException ignored) {
                    // not JSON after all (a brace in prose): try the next brace
                }
            }
            from = start + 1;
        }
    }

    /** Index of the brace that closes the one at {@code start}, ignoring braces inside strings; -1 if none. */
    static int balancedEnd(String s, int start) {
        int depth = 0;
        boolean inString = false;
        for (int i = start; i < s.length(); i++) {
            char c = s.charAt(i);
            if (inString) {
                if (c == '\\') i++;
                else if (c == '"') inString = false;
            } else if (c == '"') {
                inString = true;
            } else if (c == '{') {
                depth++;
            } else if (c == '}') {
                if (--depth == 0) return i;
            }
        }
        return -1;
    }
}
