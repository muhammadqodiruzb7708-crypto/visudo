package dev.visudo.core;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;

/**
 * Failure handling for modules. A module that throws is reported and, if it fails {@value #LIMIT} times within
 * {@value #WINDOW_MS} ms, switched off, so one broken module cannot crash the game or flood the log.
 */
public final class Safe {
    /** The game side: where messages and log lines go, and what time it is. */
    public interface Host {
        void say(String text);

        void log(String text, Throwable t);

        long now();
    }

    static final int LIMIT = 3;
    static final long WINDOW_MS = 5000;

    private static final Host FALLBACK = new Host() {
        public void say(String text) {
            System.err.println("[visudo] " + text);
        }

        public void log(String text, Throwable t) {
            System.err.println("[visudo] " + text);
            if (t != null) t.printStackTrace();
        }

        public long now() {
            return System.currentTimeMillis();
        }
    };

    private static volatile Host host = FALLBACK;
    private static final Map<Module, Deque<Long>> FAILS = new HashMap<>();

    private Safe() {
    }

    public static void install(Host h) {
        host = h == null ? FALLBACK : h;
        synchronized (FAILS) {
            FAILS.clear();
        }
    }

    /** Called by {@link Modules} when a hook threw. */
    static void failed(Module m, String where, Throwable t) {
        Host h = host;
        boolean off;
        long now = h.now();
        synchronized (FAILS) {
            Deque<Long> q = FAILS.computeIfAbsent(m, k -> new ArrayDeque<>());
            q.addLast(now);
            while (!q.isEmpty() && now - q.peekFirst() > WINDOW_MS) q.pollFirst();
            off = q.size() >= LIMIT;
            if (off) q.clear();
        }
        try {
            h.log(m.name + "." + where + " failed", t);
            if (off && m.isEnabled()) {
                Modules.setEnabled(m, false);
                h.say(m.name + " ketma-ket xato berdi va o'chirildi: " + t);
            }
        } catch (Throwable ignored) {
        }
    }

    static void forget(Module m) {
        synchronized (FAILS) {
            FAILS.remove(m);
        }
    }
}
