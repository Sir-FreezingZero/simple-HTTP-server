package io.github.sirfreezingzero.simplehttp.core;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

public final class Response {
    private final OutputStream out;
    private final Request req;
    private final Map<String, String> headers = new LinkedHashMap<>();
    int status;
    long sent;
    boolean started, close;

    Response(OutputStream out, Request req) {
        this.out = out;
        this.req = req;
    }

    public Response header(String name, String value) {
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c < 0x20 || c > 0x7e) throw new IllegalArgumentException("bad header value");
        }
        headers.put(name, value);
        return this;
    }

    public void send(int code, String type, String body) throws IOException {
        byte[] b = body.getBytes(StandardCharsets.UTF_8);
        header("Content-Type", type);
        OutputStream o = begin(code, b.length);
        o.write(b);
        o.close();
    }

    public void empty(int code) throws IOException {
        begin(code, 0).close();
    }

    /** Writes the head. Returns a stream for the body; a negative length means unknown. */
    public OutputStream begin(int code, long length) throws IOException {
        if (started) throw new IllegalStateException();
        started = true;
        status = code;
        boolean noBody = code == 304 || code == 204;
        boolean chunked = length < 0 && req.http11 && !noBody;
        if (length < 0 && !chunked) close = true;
        if (req.bodyLeft > 0) close = true; // unread upload: don't parse it as the next request
        String c = req.header("connection");
        if (!req.http11 || c != null && c.toLowerCase(java.util.Locale.ROOT).contains("close")) close = true;

        StringBuilder h = new StringBuilder("HTTP/1.1 ").append(code).append(' ').append(reason(code)).append("\r\n");
        for (Map.Entry<String, String> e : headers.entrySet()) {
            h.append(e.getKey()).append(": ").append(e.getValue()).append("\r\n");
        }
        if (chunked) h.append("Transfer-Encoding: chunked\r\n");
        else if (length >= 0 && !noBody) h.append("Content-Length: ").append(length).append("\r\n");
        h.append("Connection: ").append(close ? "close" : "keep-alive").append("\r\n\r\n");
        out.write(h.toString().getBytes(StandardCharsets.ISO_8859_1));
        return new Body(chunked, noBody || req.method.equals("HEAD"), noBody ? 0 : length);
    }

    private final class Body extends OutputStream {
        private final boolean chunked, discard;
        private final long length;
        private boolean done;

        Body(boolean chunked, boolean discard, long length) {
            this.chunked = chunked;
            this.discard = discard;
            this.length = length;
        }

        @Override public void write(int b) throws IOException {
            write(new byte[]{(byte) b}, 0, 1);
        }

        @Override public void write(byte[] b, int off, int len) throws IOException {
            if (len == 0 || discard) return;
            if (chunked) out.write((Integer.toHexString(len) + "\r\n").getBytes(StandardCharsets.ISO_8859_1));
            out.write(b, off, len);
            if (chunked) out.write(new byte[]{13, 10});
            sent += len;
        }

        @Override public void flush() throws IOException {
            out.flush();
        }

        @Override public void close() throws IOException {
            if (done) return;
            done = true;
            if (chunked && !discard) out.write("0\r\n\r\n".getBytes(StandardCharsets.ISO_8859_1));
            if (!discard && length >= 0 && sent != length) close = true;
            out.flush();
        }
    }

    static String reason(int c) {
        switch (c) {
            case 200: return "OK";
            case 201: return "Created";
            case 204: return "No Content";
            case 206: return "Partial Content";
            case 302: return "Found";
            case 303: return "See Other";
            case 304: return "Not Modified";
            case 400: return "Bad Request";
            case 401: return "Unauthorized";
            case 403: return "Forbidden";
            case 404: return "Not Found";
            case 405: return "Method Not Allowed";
            case 409: return "Conflict";
            case 411: return "Length Required";
            case 413: return "Content Too Large";
            case 416: return "Range Not Satisfiable";
            case 421: return "Misdirected Request";
            case 429: return "Too Many Requests";
            case 431: return "Request Header Fields Too Large";
            case 501: return "Not Implemented";
            case 507: return "Insufficient Storage";
            default: return c < 500 ? "Error" : "Server Error";
        }
    }
}
