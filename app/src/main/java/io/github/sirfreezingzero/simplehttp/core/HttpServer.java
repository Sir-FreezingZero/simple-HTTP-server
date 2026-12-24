package io.github.sirfreezingzero.simplehttp.core;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.Closeable;
import java.io.FilterInputStream;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;

/**
 * A small HTTP/1.1 server. It binds to exactly one address, caps connections, headers and time,
 * and refuses any request it can't parse without guessing.
 */
public final class HttpServer implements Closeable {
    public interface Handler {
        void handle(Request q, Response r) throws IOException;
    }

    private static final int MAX_CONNECTIONS = 64, MAX_PER_CLIENT = 16, MAX_HEAD = 16 * 1024;

    private final InetAddress address;
    private final int port;
    private final SSLContext tls;
    private final Handler handler;
    private final AccessLog log;
    private final String source;
    private final Set<Conn> conns = Collections.newSetFromMap(new ConcurrentHashMap<>());
    private final ExecutorService pool = new ThreadPoolExecutor(0, MAX_CONNECTIONS, 20, TimeUnit.SECONDS, new SynchronousQueue<>());
    private ServerSocket server;
    private volatile boolean closed;

    /** Milliseconds allowed for a handshake plus headers plus sign-in, and between bytes once signed in. */
    long headTimeout = 15_000, stallTimeout = 60_000;

    /** @param tls null for plain HTTP */
    public HttpServer(InetAddress address, int port, SSLContext tls, Handler handler, AccessLog log, String source) {
        this.address = address;
        this.port = port;
        this.tls = tls;
        this.handler = handler;
        this.log = log;
        this.source = source;
    }

    public void start() throws IOException {
        server = new ServerSocket();
        server.setReuseAddress(true);
        try {
            server.bind(new InetSocketAddress(address, port), 50);
        } catch (IOException e) {
            server.close();
            throw e;
        }
        daemon(this::acceptLoop, "http-accept");
        daemon(this::sweepLoop, "http-sweep");
    }

    private static void daemon(Runnable r, String name) {
        Thread t = new Thread(r, name);
        t.setDaemon(true);
        t.start();
    }

    public int port() {
        return server.getLocalPort();
    }

    public int connections() {
        return conns.size();
    }

    @Override public void close() {
        closed = true;
        quiet(server);
        for (Conn c : conns) c.kill();
        pool.shutdownNow();
    }

    private void acceptLoop() {
        while (!closed) {
            Socket s;
            try {
                s = server.accept();
            } catch (IOException e) {
                if (closed) return;
                try {
                    Thread.sleep(100); // out of descriptors, most likely
                } catch (InterruptedException x) {
                    return;
                }
                continue;
            }
            if (s.getInetAddress() == null) { // already gone
                quiet(s);
                continue;
            }
            Conn c = new Conn(s);
            int same = 0;
            for (Conn o : conns) if (o.client.equals(c.client)) same++;
            if (conns.size() >= MAX_CONNECTIONS || same >= MAX_PER_CLIENT) {
                quiet(s);
                continue;
            }
            conns.add(c);
            if (closed) {
                c.kill();
                return;
            }
            try {
                pool.execute(c);
            } catch (RejectedExecutionException | OutOfMemoryError e) { // the latter is what a failed thread start throws
                c.kill();
            }
        }
    }

    /** Socket timeouts only cover reads, one at a time; this also stops slow drips and stuck writes. */
    private void sweepLoop() {
        while (!closed) {
            long now = System.nanoTime();
            for (Conn c : conns) if (now - c.deadline > 0) c.kill();
            try {
                Thread.sleep(500);
            } catch (InterruptedException e) {
                return;
            }
        }
    }

    static void quiet(Closeable c) {
        try {
            if (c != null) c.close();
        } catch (IOException ignored) {
        }
    }

    private final class Conn implements Runnable {
        final Socket raw;
        final String client;
        volatile long deadline;
        private boolean trusted;

        Conn(Socket raw) {
            this.raw = raw;
            this.client = raw.getInetAddress().getHostAddress();
            limit(headTimeout);
        }

        void limit(long ms) {
            deadline = System.nanoTime() + ms * 1_000_000;
        }

        void kill() {
            quiet(raw); // the raw socket: closing an SSLSocket can block behind a stuck writer
            conns.remove(this);
        }

        @Override public void run() {
            try {
                raw.setTcpNoDelay(true);
                Socket s = raw;
                if (tls != null) {
                    SSLSocket ssl = (SSLSocket) tls.getSocketFactory().createSocket(raw, client, raw.getPort(), true);
                    ssl.setUseClientMode(false);
                    ssl.setEnabledProtocols(Tls.protocols(ssl.getSupportedProtocols()));
                    ssl.startHandshake();
                    s = ssl;
                }
                InputStream in = new BufferedInputStream(new FilterInputStream(s.getInputStream()) {
                    @Override public int read(byte[] b, int off, int len) throws IOException {
                        int n = super.read(b, off, len);
                        if (trusted) limit(stallTimeout);
                        return n;
                    }
                }, 16 * 1024);
                OutputStream out = new BufferedOutputStream(new FilterOutputStream(s.getOutputStream()) {
                    @Override public void write(byte[] b, int off, int len) throws IOException {
                        // Small pieces, so a slow but live client keeps resetting the deadline.
                        while (len > 0) {
                            int n = Math.min(len, 16 * 1024);
                            this.out.write(b, off, n);
                            if (trusted) limit(stallTimeout);
                            off += n;
                            len -= n;
                        }
                    }
                }, 16 * 1024);
                while (!closed && serve(in, out)) {
                    trusted = false;
                    limit(headTimeout);
                }
                out.flush();
                if (s != raw) quiet(s);
            } catch (IOException | RuntimeException ignored) {
                // hung up, failed handshake or timed out
            } finally {
                kill();
            }
        }

        /** Handles one request. Returns whether the connection can carry another. */
        private boolean serve(InputStream in, OutputStream out) throws IOException {
            Request q = null;
            HttpError bad = null;
            String[] line = {"?"};
            try {
                q = parse(in, out, line);
                if (q == null) return false;
            } catch (HttpError e) {
                bad = e;
                q = new Request("GET", client, Collections.emptyList(), true, Collections.emptyMap(),
                        Collections.singletonMap("connection", "close"), -1, tls != null, true, in, () -> {}, () -> {});
            }
            Response r = new Response(out, q);
            try {
                if (bad != null) throw bad;
                handler.handle(q, r);
            } catch (HttpError e) {
                fail(r, e.status, e.getMessage());
            } catch (IOException | RuntimeException e) {
                fail(r, 500, "Server error"); // never leak details to the client
            }
            log.add(source, client, line[0], r.status, r.sent);
            out.flush();
            // Swallow a small refused body, so the client reads our answer and not a reset.
            if (q.bodyLeft > 0 && q.bodyLeft <= 1 << 20 && bad == null) {
                byte[] sink = new byte[8192];
                limit(5_000);
                trusted = false;
                while (q.readBody(sink) > 0) { }
            }
            return !r.close;
        }

        private void fail(Response r, int status, String message) throws IOException {
            if (r.started) {
                r.close = true; // truncated on purpose: no closing chunk, so the client sees an error
                throw new IOException("response aborted");
            }
            r.header("Cache-Control", "no-store").header("X-Content-Type-Options", "nosniff")
                    .send(status, "text/plain; charset=utf-8", message + "\n");
        }

        private Request parse(InputStream in, OutputStream out, String[] line) throws IOException {
            int[] left = {MAX_HEAD};
            String start = readLine(in, left);
            if (start == null) return null;
            if (start.isEmpty()) start = readLine(in, left);
            if (start == null) return null;
            String[] p = start.split(" ", -1);
            if (p.length != 3 || !p[2].equals("HTTP/1.1") && !p[2].equals("HTTP/1.0") || !token(p[0])) {
                throw new HttpError(400, "Bad request");
            }
            String target = p[1];
            int cut = target.indexOf('?');
            line[0] = p[0] + " " + (cut < 0 ? target : target.substring(0, cut)); // queries can hold secrets
            if (!target.startsWith("/")) throw new HttpError(400, "Bad request");

            Map<String, String> h = new HashMap<>();
            while (true) {
                String s = readLine(in, left);
                if (s == null) throw new IOException("closed in headers");
                if (s.isEmpty()) break;
                int colon = s.indexOf(':');
                if (colon < 1 || !token(s.substring(0, colon))) throw new HttpError(400, "Bad header");
                String k = s.substring(0, colon).toLowerCase(java.util.Locale.ROOT), v = s.substring(colon + 1).trim();
                String old = h.get(k);
                if (old != null) {
                    if (k.equals("cookie")) v = old + "; " + v;
                    else if (k.equals("content-length") || k.equals("host") || k.equals("authorization") || k.equals("origin")) {
                        throw new HttpError(400, "Repeated header");
                    } else v = old + ", " + v;
                }
                h.put(k, v);
            }
            // One way to frame a body means no room for request smuggling.
            if (h.containsKey("transfer-encoding")) throw new HttpError(501, "Send a Content-Length instead");
            long length = -1;
            String cl = h.get("content-length");
            if (cl != null) {
                if (!cl.matches("[0-9]{1,18}")) throw new HttpError(400, "Bad length");
                length = Long.parseLong(cl);
            }
            boolean http11 = p[2].equals("HTTP/1.1");
            if (http11 && !h.containsKey("host")) throw new HttpError(400, "Missing host");
            String path = cut < 0 ? target : target.substring(0, cut);
            List<String> names = Names.parsePath(path);
            Map<String, String> query = Names.parseQuery(cut < 0 ? "" : target.substring(cut + 1));
            boolean expect = http11 && "100-continue".equalsIgnoreCase(h.get("expect"));
            return new Request(p[0], client, names, path.endsWith("/"), query, h, length, tls != null, http11, in, () -> {
                if (!expect) return;
                try {
                    out.write("HTTP/1.1 100 Continue\r\n\r\n".getBytes(StandardCharsets.ISO_8859_1));
                    out.flush();
                } catch (IOException ignored) {
                    // the read that follows reports it
                }
            }, () -> {
                trusted = true;
                limit(stallTimeout);
            });
        }

        private String readLine(InputStream in, int[] left) throws IOException {
            StringBuilder b = new StringBuilder();
            while (true) {
                int c = in.read();
                if (c < 0) {
                    if (b.length() == 0) return null;
                    throw new IOException("closed in line");
                }
                if (--left[0] < 0) throw new HttpError(431, "Headers too large");
                if (c == '\n') return b.toString();
                if (c == '\r') {
                    if (in.read() != '\n') throw new HttpError(400, "Bad line ending");
                    left[0]--;
                    return b.toString();
                }
                if (c < 0x20 && c != '\t' || c == 0x7f) throw new HttpError(400, "Bad character");
                b.append((char) c);
            }
        }
    }

    private static boolean token(String s) {
        if (s.isEmpty()) return false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (!(c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c >= '0' && c <= '9' || "!#$%&'*+-.^_`|~".indexOf(c) >= 0)) return false;
        }
        return true;
    }
}
