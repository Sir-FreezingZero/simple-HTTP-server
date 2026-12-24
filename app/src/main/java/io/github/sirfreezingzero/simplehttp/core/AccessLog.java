package io.github.sirfreezingzero.simplehttp.core;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/** The most recent requests, in memory only. */
public final class AccessLog {
    private static final int MAX = 500;

    public static final class Line {
        public final long time = System.currentTimeMillis();
        public final String source, client, text;
        public final int status;
        public final long bytes;

        Line(String source, String client, String text, int status, long bytes) {
            this.source = source;
            this.client = client;
            this.text = text;
            this.status = status;
            this.bytes = bytes;
        }
    }

    private final ArrayDeque<Line> lines = new ArrayDeque<>();
    private volatile Runnable listener;

    public void setListener(Runnable r) {
        listener = r;
    }

    /** Stops this listener, unless another has already taken its place. */
    public void removeListener(Runnable r) {
        if (listener == r) listener = null;
    }

    public void add(String source, String client, String text, int status, long bytes) {
        String safe = text.length() > 300 ? text.substring(0, 300) + "…" : text;
        synchronized (lines) {
            lines.addFirst(new Line(source, client, safe, status, bytes));
            if (lines.size() > MAX) lines.removeLast();
        }
        Runnable r = listener;
        if (r != null) r.run();
    }

    public List<Line> snapshot() {
        synchronized (lines) {
            return new ArrayList<>(lines);
        }
    }

    public void clear() {
        synchronized (lines) {
            lines.clear();
        }
        Runnable r = listener;
        if (r != null) r.run();
    }
}
