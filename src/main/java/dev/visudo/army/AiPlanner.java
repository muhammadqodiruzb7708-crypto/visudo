package dev.visudo.army;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Turns a sentence into a plan with an AI. The agents are tried one after the other (the Agent Hub fallback idea):
 * the first answer that is valid JSON and a usable plan wins. Agents speak the OpenAI chat-completions protocol, which
 * hosted services and local servers (Ollama, LM Studio) both offer. The key is read from an environment variable and
 * never written to a file; the request goes over HTTP only, never through a shell.
 */
public final class AiPlanner {
    private AiPlanner() {
    }

    public record Agent(String name, String url, String model, String keyEnv, int timeoutSec) {
    }

    public interface Http {
        String post(String url, Map<String, String> headers, String body, int timeoutMs) throws IOException;
    }

    public record Result(Plan plan, String agent, List<String> warnings, List<String> tried) {
    }

    public static final class PlanException extends RuntimeException {
        private final List<String> tried;

        public PlanException(String message, List<String> tried) {
            super(message);
            this.tried = List.copyOf(tried);
        }

        public List<String> tried() {
            return tried;
        }
    }

    static final String SYSTEM = """
        You command a small army in a Minecraft world. Turn the player's request into a plan.
        Reply with ONE JSON object and nothing else (no explanation, no code fence):
        {"title": string, "jobs": [ {"id": string, "title": string,
          "kind": "mine" | "build" | "move" | "attack_move" | "guard",
          "role": "worker" | "soldier" | "archer" (optional),
          "box": [x1,y1,z1,x2,y2,z2]   (mine and build; integer block coordinates, both corners included),
          "shape": "solid" | "hollow" | "walls" | "floor" | "roof" (mine and build; default solid),
          "block": "minecraft:stone"   (build only),
          "at": [x,y,z]                (move, attack_move, guard),
          "radius": number, "seconds": number (guard only),
          "parts": integer             (split the job between that many units, at most 8),
          "dependsOn": [ids of jobs that must finish first] } ] }
        Rules: workers do mine and build, soldiers and archers do move, attack_move and guard. Use absolute integer
        coordinates close to the player. Mine before you build when the place is not empty. Keep the plan short.
        """;

    public static Result plan(List<Agent> agents, Http http, Function<String, String> env, String request,
                              String context, Limits limits) {
        List<String> tried = new ArrayList<>();
        if (agents.isEmpty()) throw new PlanException("AI agent sozlanmagan (visudo/army.json)", tried);
        for (Agent a : agents) {
            try {
                String key = "";
                if (a.keyEnv() != null && !a.keyEnv().isBlank()) {
                    key = env.apply(a.keyEnv());
                    if (key == null || key.isBlank()) {
                        tried.add(a.name() + ": " + a.keyEnv() + " o'zgaruvchisi yo'q");
                        continue;
                    }
                }
                if (a.url() == null || !(a.url().startsWith("http://") || a.url().startsWith("https://"))) {
                    tried.add(a.name() + ": manzil http(s) bilan boshlanishi kerak");
                    continue;
                }
                Map<String, String> headers = new LinkedHashMap<>();
                headers.put("Content-Type", "application/json");
                if (!key.isEmpty()) headers.put("Authorization", "Bearer " + key);
                String answer = http.post(a.url(), headers, body(a, request, context, limits), Math.max(5, a.timeoutSec()) * 1000);
                String content = contentOf(answer);
                PlanJson.Parsed p = PlanJson.parse(content, limits);
                return new Result(p.plan(), a.name(), p.warnings(), tried);
            } catch (IOException | RuntimeException e) {
                tried.add(a.name() + ": " + shorten(String.valueOf(e.getMessage())));
            }
        }
        throw new PlanException("hech bir AI agent yaroqli reja bermadi", tried);
    }

    static String body(Agent a, String request, String context, Limits limits) {
        JsonObject o = new JsonObject();
        o.addProperty("model", a.model());
        o.addProperty("temperature", 0.2);
        JsonArray msgs = new JsonArray();
        msgs.add(message("system", SYSTEM + "At most " + limits.maxJobs() + " jobs. Blocks must be normal building blocks."));
        msgs.add(message("user", (context == null || context.isBlank() ? "" : context + "\n") + "Request: " + request));
        o.add("messages", msgs);
        return o.toString();
    }

    private static JsonObject message(String role, String text) {
        JsonObject m = new JsonObject();
        m.addProperty("role", role);
        m.addProperty("content", text);
        return m;
    }

    /** The text of the first choice of an OpenAI-style answer. */
    static String contentOf(String answer) {
        JsonElement root;
        try {
            root = JsonParser.parseString(answer);
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("javob JSON emas");
        }
        if (!root.isJsonObject()) throw new IllegalArgumentException("javob JSON obyekt emas");
        JsonObject o = root.getAsJsonObject();
        if (o.has("error")) throw new IllegalArgumentException("xizmat xato qaytardi");
        JsonElement choices = o.get("choices");
        if (choices == null || !choices.isJsonArray() || choices.getAsJsonArray().isEmpty()) throw new IllegalArgumentException("javobda choices yo'q");
        JsonElement first = choices.getAsJsonArray().get(0);
        if (!first.isJsonObject()) throw new IllegalArgumentException("choices noto'g'ri");
        JsonElement msg = first.getAsJsonObject().get("message");
        if (msg == null || !msg.isJsonObject() || !msg.getAsJsonObject().has("content") || !msg.getAsJsonObject().get("content").isJsonPrimitive()) {
            throw new IllegalArgumentException("javobda matn yo'q");
        }
        return msg.getAsJsonObject().get("content").getAsString();
    }

    private static String shorten(String s) {
        String t = s.replace('\n', ' ').trim();
        return t.length() > 120 ? t.substring(0, 120) + "..." : t;
    }
}
