package dev.visudo.web;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

public class WebTest {
    private WebConsole web;
    private final List<JsonObject> commands = new ArrayList<>();
    private int mapVersion = 3;

    private final ArmyApi.Backend backend = new ArmyApi.Backend() {
        @Override
        public String state() {
            return "{\"units\":[]}";
        }

        @Override
        public String map(int known) {
            return known == mapVersion ? null : "{\"ver\":" + mapVersion + "}";
        }

        @Override
        public String submit(JsonObject c) {
            if (c.has("bad")) throw new IllegalArgumentException("yomon buyruq");
            commands.add(c);
            return "qabul qilindi";
        }
    };

    private static final Map<String, byte[]> FILES = Map.of(
        "/index.html", "<html>salom</html>".getBytes(StandardCharsets.UTF_8),
        "/app.js", "console.log(1)".getBytes(StandardCharsets.UTF_8));

    @Before
    public void start() throws IOException {
        web = WebConsole.start(backend, 0, false, FILES::get);
    }

    @After
    public void stop() {
        web.close();
    }

    private record Reply(int status, String body, HttpURLConnection c) {
    }

    private Reply call(String method, String path, String token, String body, Map<String, String> extra) throws IOException {
        HttpURLConnection c = (HttpURLConnection) URI.create("http://127.0.0.1:" + web.port() + path).toURL().openConnection();
        c.setRequestMethod(method);
        c.setConnectTimeout(3000);
        c.setReadTimeout(5000);
        if (token != null) c.setRequestProperty("X-Token", token);
        for (Map.Entry<String, String> e : extra.entrySet()) c.setRequestProperty(e.getKey(), e.getValue());
        if (body != null) {
            c.setDoOutput(true);
            try (OutputStream o = c.getOutputStream()) {
                o.write(body.getBytes(StandardCharsets.UTF_8));
            }
        }
        int code = c.getResponseCode();
        InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
        String text = in == null ? "" : new String(in.readAllBytes(), StandardCharsets.UTF_8);
        return new Reply(code, text, c);
    }

    private Reply get(String path, String token) throws IOException {
        return call("GET", path, token, null, Map.of());
    }

    /** One raw request with the exact text given, returning the status line. */
    private String raw(String request) throws IOException {
        try (Socket s = new Socket("127.0.0.1", web.port())) {
            s.setSoTimeout(5000);
            s.getOutputStream().write(request.getBytes(StandardCharsets.ISO_8859_1));
            s.getOutputStream().flush();
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            s.getInputStream().transferTo(b);
            String all = b.toString(StandardCharsets.ISO_8859_1);
            return all.isEmpty() ? "" : all.substring(0, all.indexOf("\r\n"));
        }
    }

    @Test
    public void pageIsServedWithSecurityHeaders() throws IOException {
        Reply r = get("/", null);
        assertEquals(200, r.status());
        assertEquals("<html>salom</html>", r.body());
        assertEquals("nosniff", r.c().getHeaderField("X-Content-Type-Options"));
        assertTrue(r.c().getHeaderField("Content-Security-Policy").contains("default-src 'self'"));
        assertEquals("no-store", r.c().getHeaderField("Cache-Control"));
        assertTrue(r.c().getHeaderField("Content-Type").startsWith("text/html"));
        assertEquals(200, get("/app.js", null).status());
        assertTrue(get("/app.js", null).c().getHeaderField("Content-Type").startsWith("text/javascript"));
        assertEquals(404, get("/nope.js", null).status());
        assertEquals(404, get("/../secret", null).status());
    }

    @Test
    public void apiNeedsTheToken() throws IOException {
        assertEquals(401, get("/api/state", null).status());
        assertEquals(401, get("/api/state", "wrong").status());
        Reply ok = get("/api/state", web.token());
        assertEquals(200, ok.status());
        assertEquals("{\"units\":[]}", ok.body());
    }

    @Test
    public void tooManyWrongTokensAreThrottled() throws IOException {
        for (int i = 0; i < 21; i++) get("/api/state", "wrong" + i);
        assertEquals(429, get("/api/state", web.token()).status());
    }

    @Test
    public void commandsReachTheBackendAndRefusalsBecomeMessages() throws IOException {
        Reply r = call("POST", "/api/command", web.token(), "{\"type\":\"spawn\",\"role\":\"soldier\"}", Map.of());
        assertEquals(200, r.status());
        JsonObject o = JsonParser.parseString(r.body()).getAsJsonObject();
        assertTrue(o.get("ok").getAsBoolean());
        assertEquals("qabul qilindi", o.get("msg").getAsString());
        assertEquals("spawn", commands.get(0).get("type").getAsString());

        Reply bad = call("POST", "/api/command", web.token(), "{\"bad\":1}", Map.of());
        assertEquals(400, bad.status());
        assertEquals("yomon buyruq", JsonParser.parseString(bad.body()).getAsJsonObject().get("error").getAsString());
        assertFalse(JsonParser.parseString(bad.body()).getAsJsonObject().get("ok").getAsBoolean());

        assertEquals(400, call("POST", "/api/command", web.token(), "not json", Map.of()).status());
        assertEquals(400, call("POST", "/api/command", web.token(), "[1,2]", Map.of()).status());
        assertEquals(405, get("/api/command", web.token()).status());
        assertEquals(401, call("POST", "/api/command", null, "{}", Map.of()).status());
        assertEquals(1, commands.size());
    }

    @Test
    public void foreignOriginIsRefusedButOwnOriginWorks() throws IOException {
        // HttpURLConnection may not set Origin by default; go through a raw socket for the foreign one.
        String body = "{\"type\":\"cancel\",\"mission\":1}";
        String req = "POST /api/command HTTP/1.1\r\nHost: 127.0.0.1:" + web.port() + "\r\nOrigin: http://evil.example\r\nX-Token: " + web.token()
            + "\r\nContent-Length: " + body.length() + "\r\n\r\n" + body;
        assertTrue(raw(req).contains("403"));
        String own = "POST /api/command HTTP/1.1\r\nHost: 127.0.0.1:" + web.port() + "\r\nOrigin: http://127.0.0.1:" + web.port() + "\r\nX-Token: " + web.token()
            + "\r\nContent-Length: " + body.length() + "\r\n\r\n" + body;
        assertTrue(raw(own).contains("200"));
        assertEquals(1, commands.size());
    }

    @Test
    public void foreignHostIsRefusedAgainstDnsRebinding() throws IOException {
        assertTrue(raw("GET / HTTP/1.1\r\nHost: evil.example:" + web.port() + "\r\n\r\n").contains("403"));
        assertTrue(raw("GET /api/state HTTP/1.1\r\nHost: evil.example\r\nX-Token: " + web.token() + "\r\n\r\n").contains("403"));
        assertTrue(raw("GET / HTTP/1.1\r\nHost: localhost:" + web.port() + "\r\n\r\n").contains("200"));
        assertTrue(raw("GET / HTTP/1.1\r\n\r\n").contains("403"));
    }

    @Test
    public void mapIsSentOnlyWhenItChanged() throws IOException {
        assertEquals(204, get("/api/map?v=3", web.token()).status());
        Reply r = get("/api/map?v=2", web.token());
        assertEquals(200, r.status());
        assertEquals("{\"ver\":3}", r.body());
        assertEquals(200, get("/api/map", web.token()).status());
        assertEquals(200, get("/api/map?v=abc", web.token()).status());
    }

    @Test
    public void malformedAndOversizedRequestsAreRefused() throws IOException {
        assertTrue(raw("BREW / HTTP/1.1\r\nHost: 127.0.0.1:" + web.port() + "\r\n\r\n").contains("405"));
        assertTrue(raw("GARBAGE\r\n\r\n").contains("400"));
        assertTrue(raw("GET http://x/ HTTP/1.1\r\nHost: 127.0.0.1:" + web.port() + "\r\n\r\n").contains("400"));
        assertTrue(raw("POST /api/command HTTP/1.1\r\nHost: 127.0.0.1:" + web.port() + "\r\nContent-Length: 99999999\r\n\r\n").contains("413"));
        assertTrue(raw("POST /api/command HTTP/1.1\r\nHost: 127.0.0.1:" + web.port() + "\r\nTransfer-Encoding: chunked\r\n\r\n").contains("501"));
        assertTrue(raw("GET / HTTP/1.1\r\nHost: a\r\nHost: b\r\n\r\n").contains("400"));
        assertTrue(raw("GET /" + "a".repeat(9000) + " HTTP/1.1\r\n\r\n").contains("431"));
        assertTrue(raw("HEAD / HTTP/1.1\r\nHost: 127.0.0.1:" + web.port() + "\r\n\r\n").contains("200"));
    }

    @Test
    public void anIdleConnectionDoesNotBlockOthers() throws Exception {
        try (Socket idle1 = new Socket("127.0.0.1", web.port()); Socket idle2 = new Socket("127.0.0.1", web.port())) {
            assertNotNull(idle1);
            assertNotNull(idle2);
            assertEquals(200, get("/", null).status());
        }
    }

    @Test
    public void tokensAreRandomAndLongEnough() {
        String a = ArmyApi.newToken(), b = ArmyApi.newToken();
        assertTrue(a.length() >= 20);
        assertFalse(a.equals(b));
        assertTrue(a.matches("[A-Za-z0-9_-]+"));
    }

    @Test
    public void startingTwiceOnTheSamePortPicksTheNextFreeOne() throws IOException {
        int p = web.port();
        try (WebConsole second = WebConsole.start(backend, p, false, FILES::get)) {
            assertTrue(second.port() > p && second.port() < p + 10);
        }
    }
}
