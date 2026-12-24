package io.github.sirfreezingzero.simplehttp.core;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Map;

public final class Request {
    public final String method, client;
    public final List<String> path;
    /** Whether the URL ended with a slash. */
    public final boolean slash;
    public final Map<String, String> query;
    final Map<String, String> headers;
    /** Body length, or -1 when the client sent none. */
    public final long length;
    public final boolean secure;
    final boolean http11;
    private final InputStream body;
    private final Runnable beforeRead;
    private final Runnable onTrusted;
    boolean bodyTouched;
    long bodyLeft;

    Request(String method, String client, List<String> path, boolean slash, Map<String, String> query,
            Map<String, String> headers, long length, boolean secure, boolean http11, InputStream in, Runnable beforeRead, Runnable onTrusted) {
        this.method = method;
        this.client = client;
        this.path = path;
        this.slash = slash;
        this.query = query;
        this.headers = headers;
        this.length = length;
        this.secure = secure;
        this.http11 = http11;
        this.body = in;
        this.bodyLeft = Math.max(0, length);
        this.beforeRead = beforeRead;
        this.onTrusted = onTrusted;
    }

    /** Call once the client has signed in. Until then the whole exchange has one short, fixed deadline. */
    void trust() {
        onTrusted.run();
    }

    public String header(String lowerName) {
        return headers.get(lowerName);
    }

    public String cookie(String name) {
        String h = headers.get("cookie");
        if (h == null) return null;
        for (String part : h.split(";")) {
            int eq = part.indexOf('=');
            if (eq > 0 && part.substring(0, eq).trim().equals(name)) return part.substring(eq + 1).trim();
        }
        return null;
    }

    /** Reads body bytes; -1 at the declared end. Throws if the client hangs up early. */
    public int readBody(byte[] buf) throws IOException {
        if (bodyLeft == 0) return -1;
        if (!bodyTouched) {
            bodyTouched = true;
            beforeRead.run();
        }
        int n = body.read(buf, 0, (int) Math.min(buf.length, bodyLeft));
        if (n < 0) throw new IOException("client closed early");
        bodyLeft -= n;
        return n;
    }

    public String readForm(int max) throws IOException {
        if (length < 0) return "";
        if (length > max) throw new HttpError(413, "Too large");
        StringBuilder b = new StringBuilder();
        byte[] buf = new byte[1024];
        for (int n; (n = readBody(buf)) > 0; ) {
            for (int i = 0; i < n; i++) b.append((char) (buf[i] & 0xff));
        }
        return b.toString();
    }
}
