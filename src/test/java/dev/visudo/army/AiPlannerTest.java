package dev.visudo.army;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.Test;

public class AiPlannerTest {
    private static final Limits LIM = Limits.defaults(0, 0);

    private static String answer(String content) {
        JsonObject msg = new JsonObject();
        msg.addProperty("role", "assistant");
        msg.addProperty("content", content);
        JsonObject choice = new JsonObject();
        choice.add("message", msg);
        JsonObject o = new JsonObject();
        o.add("choices", JsonParser.parseString("[" + choice + "]"));
        return o.toString();
    }

    private static final String GOOD = "Mana reja: {\"title\":\"Qazish\",\"jobs\":[{\"id\":\"a\",\"kind\":\"mine\",\"box\":[0,64,0,3,66,3],\"parts\":2}]}";

    @Test
    public void firstWorkingAgentWins() throws Exception {
        List<String> urls = new ArrayList<>();
        AiPlanner.Http http = (url, headers, body, timeout) -> {
            urls.add(url);
            return answer(GOOD);
        };
        AiPlanner.Result r = AiPlanner.plan(List.of(new AiPlanner.Agent("one", "http://x/1", "m", "", 30), new AiPlanner.Agent("two", "http://x/2", "m", "", 30)),
            http, k -> null, "uch blok qaz", "o'yinchi: 0 64 0", LIM);
        assertEquals("one", r.agent());
        assertEquals("Qazish", r.plan().title());
        assertEquals(List.of("http://x/1"), urls);
    }

    @Test
    public void fallsBackWhenAnAgentFailsOrAnswersNonsense() {
        AiPlanner.Http http = (url, headers, body, timeout) -> {
            if (url.endsWith("/1")) throw new IOException("HTTP 500");
            if (url.endsWith("/2")) return answer("Kechirasiz, bilmayman");
            return answer(GOOD);
        };
        List<AiPlanner.Agent> agents = List.of(new AiPlanner.Agent("a", "http://x/1", "m", "", 30),
            new AiPlanner.Agent("b", "http://x/2", "m", "", 30), new AiPlanner.Agent("c", "http://x/3", "m", "", 30));
        AiPlanner.Result r = AiPlanner.plan(agents, http, k -> null, "x", "", LIM);
        assertEquals("c", r.agent());
        assertEquals(2, r.tried().size());
    }

    @Test
    public void everyAgentFailingGivesAnErrorListingWhatWasTried() {
        AiPlanner.Http http = (url, headers, body, timeout) -> {
            throw new IOException("ulanib bo'lmadi");
        };
        AiPlanner.PlanException e = assertThrows(AiPlanner.PlanException.class,
            () -> AiPlanner.plan(List.of(new AiPlanner.Agent("a", "http://x/1", "m", "", 30)), http, k -> null, "x", "", LIM));
        assertEquals(1, e.tried().size());
        assertTrue(e.tried().get(0).contains("ulanib"));
        assertThrows(AiPlanner.PlanException.class, () -> AiPlanner.plan(List.of(), http, k -> null, "x", "", LIM));
    }

    @Test
    public void keyComesFromTheEnvironmentAndIsSentAsBearer() throws Exception {
        List<Map<String, String>> seen = new ArrayList<>();
        AiPlanner.Http http = (url, headers, body, timeout) -> {
            seen.add(headers);
            return answer(GOOD);
        };
        AiPlanner.Agent a = new AiPlanner.Agent("cloud", "https://api.example/v1/chat/completions", "m", "MY_KEY", 30);
        AiPlanner.plan(List.of(a), http, k -> k.equals("MY_KEY") ? "sekret" : null, "x", "", LIM);
        assertEquals("Bearer sekret", seen.get(0).get("Authorization"));
        // no key in the environment: the agent is skipped without a request
        seen.clear();
        assertThrows(AiPlanner.PlanException.class, () -> AiPlanner.plan(List.of(a), http, k -> null, "x", "", LIM));
        assertTrue(seen.isEmpty());
    }

    @Test
    public void requestBodyCarriesTheModelAndTheRequest() {
        AiPlanner.Agent a = new AiPlanner.Agent("a", "http://x", "my-model", "", 30);
        JsonObject o = JsonParser.parseString(AiPlanner.body(a, "qasr qur", "o'yinchi: 1 2 3", LIM)).getAsJsonObject();
        assertEquals("my-model", o.get("model").getAsString());
        assertEquals(2, o.getAsJsonArray("messages").size());
        String user = o.getAsJsonArray("messages").get(1).getAsJsonObject().get("content").getAsString();
        assertTrue(user.contains("qasr qur") && user.contains("1 2 3"));
    }

    @Test
    public void refusesNonHttpUrlsAndBadAnswers() {
        AiPlanner.Http http = (url, headers, body, timeout) -> "{\"error\":{}}";
        assertThrows(AiPlanner.PlanException.class, () -> AiPlanner.plan(List.of(new AiPlanner.Agent("f", "file:///etc/passwd", "m", "", 30)), http, k -> null, "x", "", LIM));
        assertThrows(AiPlanner.PlanException.class, () -> AiPlanner.plan(List.of(new AiPlanner.Agent("f", "http://x", "m", "", 30)), http, k -> null, "x", "", LIM));
        assertThrows(IllegalArgumentException.class, () -> AiPlanner.contentOf("[]"));
        assertThrows(IllegalArgumentException.class, () -> AiPlanner.contentOf("{\"choices\":[]}"));
    }

    @Test
    public void realTransportTalksToALocalServer() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        String[] gotAuth = new String[1];
        server.createContext("/v1/chat/completions", ex -> {
            gotAuth[0] = ex.getRequestHeaders().getFirst("Authorization");
            byte[] req = ex.getRequestBody().readAllBytes();
            boolean ok = new String(req, StandardCharsets.UTF_8).contains("\"model\":\"llama\"");
            byte[] out = (ok ? answer(GOOD) : "{}").getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(ok ? 200 : 400, out.length);
            ex.getResponseBody().write(out);
            ex.close();
        });
        server.start();
        try {
            String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/v1/chat/completions";
            AiPlanner.Result r = AiPlanner.plan(List.of(new AiPlanner.Agent("local", url, "llama", "K", 10)), new AiHttp(),
                k -> "tok", "x", "", LIM);
            assertEquals("Qazish", r.plan().title());
            assertEquals("Bearer tok", gotAuth[0]);
            assertFalse(r.plan().jobs().isEmpty());
            assertThrows(AiPlanner.PlanException.class,
                () -> AiPlanner.plan(List.of(new AiPlanner.Agent("local", url, "other", "", 10)), new AiHttp(), k -> null, "x", "", LIM));
        } finally {
            server.stop(0);
        }
    }

    @Test
    public void configReadsAgentsAndLimitsAndIgnoresJunk() {
        ArmyConfig c = ArmyConfig.parse("{\"ai\":{\"agents\":[{\"name\":\"a\",\"url\":\"http://h\",\"model\":\"m\",\"timeoutSec\":9999},{\"url\":\"\"},5]},\"limits\":{\"maxDistance\":99999,\"maxVolume\":5}}");
        assertEquals(1, c.agents().size());
        assertEquals(300, c.agents().get(0).timeoutSec());
        assertEquals(512, c.maxDistance());
        assertEquals(100, c.maxVolume());
        assertTrue(ArmyConfig.parse(ArmyConfig.SAMPLE).agents().isEmpty());
        assertTrue(ArmyConfig.defaults().agents().isEmpty());
    }
}
