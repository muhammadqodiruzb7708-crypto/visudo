package dev.visudo.web;

import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * A very small HTTP/1.1 server on plain sockets (no JDK HTTP server module needed): one request per connection, no
 * keep-alive, no chunked bodies, strict size limits and read timeouts. It is made for a control page on the same
 * computer, not for the open internet.
 */
public final class MiniHttp implements AutoCloseable {
    public record Request(String method, String path, Map<String, String> query, Map<String, String> headers, byte[] body) {
        public String header(String name) {
            return headers.get(name.toLowerCase(Locale.ROOT));
        }
    }

    public record Response(int status, String type, byte[] body, Map<String, String> headers) {
        public static Response of(int status, String type, byte[] body) {
            return new Response(status, type, body, new LinkedHashMap<>());
        }

        public static Response json(int status, String json) {
            return of(status, "application/json; charset=utf-8", json.getBytes(StandardCharsets.UTF_8));
        }

        public static Response text(int status, String text) {
            return of(status, "text/plain; charset=utf-8", text.getBytes(StandardCharsets.UTF_8));
        }

        public static Response empty(int status) {
            return of(status, "text/plain; charset=utf-8", new byte[0]);
        }

        public Response with(String name, String value) {
            headers.put(name, value);
            return this;
        }
    }

    public interface Handler {
        Response handle(Request request);
    }

    private static final int MAX_LINE = 8 * 1024, MAX_HEAD = 16 * 1024, MAX_BODY = 256 * 1024, TIMEOUT_MS = 4000;

    private static final class Bad extends Exception {
        final int status;

        Bad(int status, String message) {
            super(message);
            this.status = status;
        }
    }

    private final ServerSocket server;
    private final ThreadPoolExecutor pool;
    private final Handler handler;
    private volatile boolean closed;

    public MiniHttp(InetAddress bind, int port, Handler handler) throws IOException {
        this.handler = handler;
        this.server = new ServerSocket();
        this.server.bind(new InetSocketAddress(bind, port), 32);
        AtomicInteger n = new AtomicInteger();
        this.pool = new ThreadPoolExecutor(4, 16, 20, TimeUnit.SECONDS, new ArrayBlockingQueue<>(128), r -> {
            Thread t = new Thread(r, "visudo-web-" + n.incrementAndGet());
            t.setDaemon(true);
            return t;
        });
        Thread accept = new Thread(this::acceptLoop, "visudo-web-accept");
        accept.setDaemon(true);
        accept.start();
    }

    public int port() {
        return server.getLocalPort();
    }

    private void acceptLoop() {
        while (!closed) {
            Socket s;
            try {
                s = server.accept();
            } catch (IOException e) {
                if (closed) return;
                continue;
            }
            try {
                pool.execute(() -> serve(s));
            } catch (RejectedExecutionException e) {
                try {
                    write(s, Response.text(503, "band"), false);
                } catch (IOException ignored) {
                    // the client is gone
                }
                closeQuietly(s);
            }
        }
    }

    private void serve(Socket s) {
        try {
            s.setSoTimeout(TIMEOUT_MS);
            Request req;
            try {
                req = read(s.getInputStream());
            } catch (Bad b) {
                write(s, Response.text(b.status, b.getMessage()), false);
                return;
            } catch (SocketTimeoutException | EOFException e) {
                return;
            }
            Response res;
            try {
                res = handler.handle(req);
            } catch (RuntimeException e) {
                res = Response.text(500, "ichki xato");
            }
            write(s, res, req.method().equals("HEAD"));
        } catch (IOException ignored) {
            // the browser went away mid-answer
        } finally {
            closeQuietly(s);
        }
    }

    private static void closeQuietly(Socket s) {
        try {
            s.close();
        } catch (IOException ignored) {
            // nothing to do
        }
    }

    private static String line(InputStream in, int[] used) throws IOException, Bad {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        while (true) {
            int c = in.read();
            if (c < 0) throw new EOFException();
            used[0]++;
            if (used[0] > MAX_HEAD || b.size() > MAX_LINE) throw new Bad(431, "sarlavha juda katta");
            if (c == '\n') break;
            if (c != '\r') b.write(c);
        }
        return b.toString(StandardCharsets.ISO_8859_1);
    }

    static Request read(InputStream in) throws IOException, Bad {
        int[] used = {0};
        String first = line(in, used);
        String[] parts = first.split(" ");
        if (parts.length != 3 || !parts[2].startsWith("HTTP/1.")) throw new Bad(400, "noto'g'ri so'rov");
        String target = parts[1];
        if (!target.startsWith("/") || target.startsWith("//")) throw new Bad(400, "noto'g'ri manzil");
        Map<String, String> headers = new HashMap<>();
        while (true) {
            String h = line(in, used);
            if (h.isEmpty()) break;
            int i = h.indexOf(':');
            if (i <= 0 || headers.size() >= 64) throw new Bad(400, "noto'g'ri sarlavha");
            String name = h.substring(0, i).trim().toLowerCase(Locale.ROOT);
            if (headers.containsKey(name) && (name.equals("host") || name.equals("content-length"))) throw new Bad(400, "takroriy sarlavha");
            headers.put(name, h.substring(i + 1).trim());
        }
        if (headers.containsKey("transfer-encoding")) throw new Bad(501, "chunked qo'llab-quvvatlanmaydi");
        byte[] body = new byte[0];
        String len = headers.get("content-length");
        if (len != null) {
            int n;
            try {
                n = Integer.parseInt(len);
            } catch (NumberFormatException e) {
                throw new Bad(400, "noto'g'ri uzunlik");
            }
            if (n < 0) throw new Bad(400, "noto'g'ri uzunlik");
            if (n > MAX_BODY) throw new Bad(413, "so'rov juda katta");
            body = in.readNBytes(n);
            if (body.length != n) throw new EOFException();
        }
        String path = target, queryText = "";
        int q = target.indexOf('?');
        if (q >= 0) {
            path = target.substring(0, q);
            queryText = target.substring(q + 1);
        }
        Map<String, String> query = new HashMap<>();
        if (!queryText.isEmpty()) {
            for (String kv : queryText.split("&")) {
                int e = kv.indexOf('=');
                try {
                    String k = URLDecoder.decode(e < 0 ? kv : kv.substring(0, e), StandardCharsets.UTF_8);
                    query.put(k, e < 0 ? "" : URLDecoder.decode(kv.substring(e + 1), StandardCharsets.UTF_8));
                } catch (IllegalArgumentException ex) {
                    throw new Bad(400, "noto'g'ri so'rov qatori");
                }
            }
        }
        return new Request(parts[0].toUpperCase(Locale.ROOT), path, query, headers, body);
    }

    private static String reason(int status) {
        return switch (status) {
            case 200 -> "OK";
            case 204 -> "No Content";
            case 400 -> "Bad Request";
            case 401 -> "Unauthorized";
            case 403 -> "Forbidden";
            case 404 -> "Not Found";
            case 405 -> "Method Not Allowed";
            case 413 -> "Payload Too Large";
            case 429 -> "Too Many Requests";
            case 431 -> "Request Header Fields Too Large";
            case 501 -> "Not Implemented";
            case 503 -> "Service Unavailable";
            default -> status >= 500 ? "Server Error" : "OK";
        };
    }

    private static void write(Socket s, Response r, boolean headOnly) throws IOException {
        StringBuilder sb = new StringBuilder();
        sb.append("HTTP/1.1 ").append(r.status()).append(' ').append(reason(r.status())).append("\r\n");
        sb.append("Content-Type: ").append(r.type()).append("\r\n");
        sb.append("Content-Length: ").append(r.body().length).append("\r\n");
        sb.append("Connection: close\r\n");
        for (Map.Entry<String, String> h : r.headers().entrySet()) {
            if (h.getKey().indexOf('\r') >= 0 || h.getKey().indexOf('\n') >= 0 || h.getValue().indexOf('\r') >= 0 || h.getValue().indexOf('\n') >= 0) continue;
            sb.append(h.getKey()).append(": ").append(h.getValue()).append("\r\n");
        }
        sb.append("\r\n");
        OutputStream out = s.getOutputStream();
        out.write(sb.toString().getBytes(StandardCharsets.ISO_8859_1));
        if (!headOnly) out.write(r.body());
        out.flush();
    }

    @Override
    public void close() {
        closed = true;
        try {
            server.close();
        } catch (IOException ignored) {
            // already closed
        }
        pool.shutdownNow();
    }
}
