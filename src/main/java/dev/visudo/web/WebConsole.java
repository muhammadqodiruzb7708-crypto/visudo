package dev.visudo.web;

import java.io.IOException;
import java.net.BindException;
import java.net.InetAddress;
import java.util.Set;
import java.util.function.Function;

/** Starts the army web console: the HTTP server, the routes and the secret token. */
public final class WebConsole implements AutoCloseable {
    private final MiniHttp http;
    private final String token;
    private final boolean lan;

    private WebConsole(MiniHttp http, String token, boolean lan) {
        this.http = http;
        this.token = token;
        this.lan = lan;
    }

    /**
     * Binds to 127.0.0.1 (or all interfaces in LAN mode) on the first free port from {@code port} up to nine higher;
     * port 0 lets the system pick. LAN mode needs the token just the same, but cannot check Host.
     */
    public static WebConsole start(ArmyApi.Backend backend, int port, boolean lan, Function<String, byte[]> assets) throws IOException {
        String token = ArmyApi.newToken();
        InetAddress bind = lan ? InetAddress.getByName("0.0.0.0") : InetAddress.getLoopbackAddress();
        IOException last = null;
        for (int i = 0; i < (port == 0 ? 1 : 10); i++) {
            int p = port == 0 ? 0 : port + i;
            try {
                // The Host check needs the real port, so the handler learns it after the socket exists.
                Set<String> hosts = java.util.concurrent.ConcurrentHashMap.newKeySet();
                ArmyApi api = new ArmyApi(token, lan ? null : hosts, backend, assets);
                MiniHttp http = new MiniHttp(bind, p, api);
                if (!lan) {
                    hosts.add("127.0.0.1:" + http.port());
                    hosts.add("localhost:" + http.port());
                }
                return new WebConsole(http, token, lan);
            } catch (BindException e) {
                last = e;
            }
        }
        throw last == null ? new IOException("port topilmadi") : last;
    }

    public int port() {
        return http.port();
    }

    public String token() {
        return token;
    }

    public boolean lan() {
        return lan;
    }

    public String localUrl() {
        return "http://127.0.0.1:" + port() + "/";
    }

    @Override
    public void close() {
        http.close();
    }
}
