package dev.visudo.army;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** The army settings that do not fit in the menu: AI agents and plan limits (visudo/army.json). */
public record ArmyConfig(List<AiPlanner.Agent> agents, int maxDistance, int maxVolume) {
    public static final String SAMPLE = """
        {
          "ai": {
            "agents": []
          },
          "limits": { "maxDistance": 160, "maxVolume": 20000 },
          "_misol": {
            "agents": [
              { "name": "mahalliy", "url": "http://127.0.0.1:11434/v1/chat/completions", "model": "llama3.1", "keyEnv": "", "timeoutSec": 60 },
              { "name": "bulut", "url": "https://api.openai.com/v1/chat/completions", "model": "gpt-4o-mini", "keyEnv": "VISUDO_LLM_KEY", "timeoutSec": 60 }
            ]
          }
        }
        """;

    public static ArmyConfig defaults() {
        return new ArmyConfig(List.of(), 160, 20000);
    }

    public static ArmyConfig load(Path file) {
        if (!Files.exists(file)) return defaults();
        try {
            return parse(Files.readString(file, StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException e) {
            return defaults();
        }
    }

    public static ArmyConfig parse(String text) {
        JsonObject o = JsonParser.parseString(text).getAsJsonObject();
        List<AiPlanner.Agent> agents = new ArrayList<>();
        JsonElement ai = o.get("ai");
        if (ai != null && ai.isJsonObject() && ai.getAsJsonObject().get("agents") instanceof JsonArray arr) {
            for (JsonElement e : arr) {
                if (!e.isJsonObject()) continue;
                JsonObject a = e.getAsJsonObject();
                String url = s(a, "url", "");
                String model = s(a, "model", "");
                if (url.isBlank() || model.isBlank()) continue;
                agents.add(new AiPlanner.Agent(s(a, "name", "agent" + (agents.size() + 1)), url, model, s(a, "keyEnv", ""),
                    Math.max(5, Math.min(300, n(a, "timeoutSec", 60)))));
            }
        }
        int dist = 160, vol = 20000;
        JsonElement l = o.get("limits");
        if (l != null && l.isJsonObject()) {
            dist = Math.max(16, Math.min(512, n(l.getAsJsonObject(), "maxDistance", 160)));
            vol = Math.max(100, Math.min(200000, n(l.getAsJsonObject(), "maxVolume", 20000)));
        }
        return new ArmyConfig(List.copyOf(agents), dist, vol);
    }

    private static String s(JsonObject o, String k, String def) {
        JsonElement e = o.get(k);
        return e != null && e.isJsonPrimitive() ? e.getAsString().trim() : def;
    }

    private static int n(JsonObject o, String k, int def) {
        JsonElement e = o.get(k);
        return e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isNumber() ? e.getAsInt() : def;
    }
}
