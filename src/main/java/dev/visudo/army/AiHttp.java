package dev.visudo.army;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/** The real transport for {@link AiPlanner}: one HTTP POST, with timeouts and a size limit. */
public final class AiHttp implements AiPlanner.Http {
    private static final int MAX_ANSWER = 1 << 20;

    @Override
    public String post(String url, Map<String, String> headers, String body, int timeoutMs) throws IOException {
        HttpURLConnection c = (HttpURLConnection) URI.create(url).toURL().openConnection();
        try {
            c.setRequestMethod("POST");
            c.setConnectTimeout(Math.min(timeoutMs, 10000));
            c.setReadTimeout(timeoutMs);
            c.setInstanceFollowRedirects(false);
            c.setDoOutput(true);
            for (Map.Entry<String, String> h : headers.entrySet()) c.setRequestProperty(h.getKey(), h.getValue());
            byte[] data = body.getBytes(StandardCharsets.UTF_8);
            c.setFixedLengthStreamingMode(data.length);
            try (OutputStream out = c.getOutputStream()) {
                out.write(data);
            }
            int code = c.getResponseCode();
            InputStream in = code >= 200 && code < 300 ? c.getInputStream() : c.getErrorStream();
            String text = in == null ? "" : read(in);
            if (code < 200 || code >= 300) throw new IOException("HTTP " + code);
            return text;
        } finally {
            c.disconnect();
        }
    }

    private static String read(InputStream in) throws IOException {
        try (in) {
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] chunk = new byte[8192];
            int n;
            while ((n = in.read(chunk)) > 0) {
                buf.write(chunk, 0, n);
                if (buf.size() > MAX_ANSWER) throw new IOException("javob juda katta");
            }
            return buf.toString(StandardCharsets.UTF_8);
        }
    }
}
