package io.github.sirfreezingzero.simplehttp.core;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.function.Consumer;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Serves one Store: listings, files, ranges, ZIP, uploads and changes, all behind the same checks. */
public final class SiteHandler implements HttpServer.Handler {
    private final Store store;
    private final Options opt;
    private final Auth auth;
    private final String host, scheme;
    private final Consumer<List<String>> onMissing;
    private volatile String origin, cookie;

    /**
     * @param host      the only host name or address clients may use
     * @param onMissing told about each path that was not found; may be null
     */
    public SiteHandler(Store store, Options opt, Auth auth, String host, boolean tls, Consumer<List<String>> onMissing) {
        this.store = store;
        this.opt = opt;
        this.auth = auth;
        this.host = host;
        this.scheme = tls ? "https" : "http";
        this.onMissing = onMissing;
    }

    /** Must be called once the port is known, before the address is given out. */
    public void bound(int port) {
        // __Host- makes browsers refuse a cookie planted over plain HTTP. Cookies ignore ports, so the name has it.
        cookie = (scheme.equals("https") ? "__Host-shs" : "shs") + port;
        origin = scheme + "://" + host + ":" + port;
    }

    public String origin() {
        return origin;
    }

    @Override public void handle(Request q, Response r) throws IOException {
        r.header("X-Content-Type-Options", "nosniff").header("Referrer-Policy", "same-origin")
                .header("X-Frame-Options", "SAMEORIGIN").header("Cross-Origin-Resource-Policy", "same-origin")
                .header("Cache-Control", "no-store").header("X-DNS-Prefetch-Control", "off");
        if (!opt.runsPages()) {
            r.header("Cross-Origin-Opener-Policy", "same-origin")
                    .header("Permissions-Policy", "camera=(), microphone=(), geolocation=(), usb=(), payment=()");
        } else if (opt.pagePolicy != null) {
            // On every reply, not just pages: workers obey the policy that came with their own script.
            r.header("Content-Security-Policy", opt.pagePolicy);
        }
        String o = origin;
        if (o == null) throw new HttpError(500, "Starting");
        // Stops DNS rebinding: a hostile site can point its own name here, but not change this header.
        if (!o.substring(scheme.length() + 3).equalsIgnoreCase(q.header("host"))) {
            throw new HttpError(421, "Open this server by its address: " + o);
        }
        boolean read = q.method.equals("GET") || q.method.equals("HEAD");
        if (!read) checkSameOrigin(q);
        if (!authorize(q, r)) return;
        q.trust();

        if (read) get(q, r);
        else if (q.method.equals("PUT")) upload(q, r);
        else if (q.method.equals("DELETE")) delete(q, r);
        else if (q.method.equals("POST")) post(q, r);
        else {
            r.header("Allow", "GET, HEAD, PUT, POST, DELETE");
            throw new HttpError(405, "Not supported");
        }
    }

    /** Stops other sites from using a visitor's session (CSRF). */
    private void checkSameOrigin(Request q) throws HttpError {
        String from = q.header("origin"), site = q.header("sec-fetch-site");
        if (from != null && !from.equals(origin) || site != null && !site.equals("same-origin") && !site.equals("none")) {
            throw new HttpError(403, "Request came from another site");
        }
    }

    private boolean authorize(Request q, Response r) throws IOException {
        String c = q.cookie(cookie);
        if (opt.local) {
            String link = q.query.get("shs-open");
            String made = link == null ? null : auth.openLink(link);
            if (made != null) {
                r.header("Set-Cookie", cookie + "=" + made + "; Path=/; HttpOnly; SameSite=Strict");
                redirect(r, 302, q.path, q.slash);
                return false;
            }
            if (auth.isSession(c, null)) return true;
            throw new HttpError(403, "Open this page from the app");
        }
        if (auth.isSession(c, q.client)) {
            if (q.method.equals("POST") && q.query.containsKey("logout")) {
                auth.end(c);
                r.header("Set-Cookie", cookie + "=; Path=/; Max-Age=0; HttpOnly; SameSite=Strict");
                redirect(r, 303, Collections.emptyList(), true);
                return false;
            }
            return true;
        }
        String basic = q.header("authorization");
        if (basic != null && basic.regionMatches(true, 0, "Basic ", 0, 6)) {
            String given;
            try {
                given = new String(java.util.Base64.getDecoder().decode(basic.substring(6).trim()), java.nio.charset.StandardCharsets.UTF_8);
            } catch (IllegalArgumentException e) {
                throw new HttpError(400, "Bad authorization");
            }
            if (auth.check(q.client, given.substring(given.indexOf(':') + 1), opt.password)) return true;
            throw new HttpError(401, "Wrong password");
        }
        String error = null;
        int status = 401;
        if (q.method.equals("POST") && q.query.containsKey("login")) {
            String given = Names.parseQuery(q.readForm(4096)).get("password");
            try {
                String made = given == null ? null : auth.signIn(q.client, given.trim(), opt);
                if (made != null) {
                    r.header("Set-Cookie", cookie + "=" + made + "; Path=/; HttpOnly; SameSite=Strict"
                            + (q.secure ? "; Secure" : ""));
                    redirect(r, 303, q.path, q.slash);
                    return false;
                }
                error = "Wrong password";
            } catch (HttpError e) {
                error = e.getMessage();
                status = e.status;
            }
        }
        String nonce = Auth.token();
        r.header("Content-Security-Policy", Pages.policy(nonce));
        r.send(status, "text/html; charset=utf-8", Pages.login(error, nonce));
        return false;
    }

    private static void redirect(Response r, int code, List<String> path, boolean dir) throws IOException {
        r.header("Location", Names.href(path, dir || path.isEmpty())).empty(code);
    }

    private Store.Entry find(List<String> path) throws IOException {
        Store.Entry e = null;
        boolean visible = true;
        for (String s : path) if (s.startsWith(".") && !opt.hidden) visible = false;
        if (visible) e = store.find(path);
        if (e == null) {
            if (onMissing != null) onMissing.accept(path);
            throw new HttpError(404, "Not found");
        }
        return e;
    }

    private List<Store.Entry> list(Store.Entry dir) throws IOException {
        List<Store.Entry> out = new ArrayList<>();
        for (Store.Entry e : store.list(dir)) {
            if (Names.isSafe(e.name) && (opt.hidden || !e.name.startsWith("."))) out.add(e);
        }
        out.sort((a, b) -> a.dir != b.dir ? (a.dir ? -1 : 1) : a.name.compareToIgnoreCase(b.name));
        return out;
    }

    // ---- reading

    private void get(Request q, Response r) throws IOException {
        Store.Entry e = find(q.path);
        if (!e.dir) {
            if (q.slash && !q.path.isEmpty()) throw new HttpError(404, "Not found");
            file(q, r, e);
            return;
        }
        if (q.query.containsKey("zip") && !opt.local) {
            zip(q, r, e);
            return;
        }
        if (!q.slash) {
            redirect(r, 302, q.path, true);
            return;
        }
        List<Store.Entry> items = list(e);
        if (opt.runsPages()) {
            for (String name : new String[]{"index.html", "index.htm"}) {
                for (Store.Entry i : items) {
                    if (!i.dir && i.name.equalsIgnoreCase(name)) {
                        file(q, r, i);
                        return;
                    }
                }
            }
        }
        String nonce = Auth.token();
        r.header("Content-Security-Policy", Pages.policy(nonce));
        r.send(200, "text/html; charset=utf-8", Pages.listing(opt, q.path, items, nonce));
    }

    private void file(Request q, Response r, Store.Entry e) throws IOException {
        String type = Mime.of(e.name);
        boolean active = Mime.isActive(type);
        if (q.query.containsKey("dl")) {
            r.header("Content-Disposition", "attachment; filename*=UTF-8''" + Names.encode(e.name));
        } else if (active && !opt.runsPages()) {
            // A shared page must not run scripts as this site: it could act with the visitor's session.
            r.header("Content-Security-Policy", "sandbox; default-src 'none'; style-src 'unsafe-inline'; img-src data:");
        }
        // Pages declare their own charset; other text is taken as UTF-8.
        boolean text = type.startsWith("text/") && !type.equals("text/html") && !type.equals("text/xml");
        r.header("Content-Type", text ? type + "; charset=utf-8" : type);
        r.header("Cache-Control", "private, no-cache");

        String tag = null;
        if (e.size >= 0 && e.modified > 0) {
            tag = "\"" + Long.toHexString(e.size) + "-" + Long.toHexString(e.modified) + "\"";
            r.header("ETag", tag).header("Last-Modified", httpDate().format(new Date(e.modified)));
            String none = q.header("if-none-match"), since = q.header("if-modified-since");
            if (none != null ? none.contains(tag) : since != null && e.modified / 1000 <= parseDate(since) / 1000) {
                r.empty(304);
                return;
            }
        }
        long from = 0, length = e.size;
        int code = 200;
        if (e.size >= 0) {
            r.header("Accept-Ranges", "bytes");
            String range = q.header("range"), when = q.header("if-range");
            if (range != null && (when == null || when.equals(tag))) {
                long[] part = parseRange(range, e.size);
                if (part != null) {
                    if (part.length == 0) {
                        r.header("Content-Range", "bytes */" + e.size);
                        throw new HttpError(416, "Bad range");
                    }
                    from = part[0];
                    length = part[1] - part[0] + 1;
                    code = 206;
                    r.header("Content-Range", "bytes " + part[0] + "-" + part[1] + "/" + e.size);
                }
            }
        }
        if (q.method.equals("HEAD")) {
            r.begin(code, length).close();
            return;
        }
        try (InputStream in = store.open(e, from); OutputStream out = r.begin(code, length)) {
            byte[] buf = new byte[64 * 1024];
            for (long left = length < 0 ? Long.MAX_VALUE : length; left > 0; ) {
                int n = in.read(buf, 0, (int) Math.min(buf.length, left));
                if (n < 0) break;
                out.write(buf, 0, n);
                left -= n;
            }
        }
    }

    /** One range as {first, last}; an empty array if it can't be met; null to ignore the header. */
    static long[] parseRange(String h, long size) {
        if (!h.matches("bytes=(\\d{1,18}-\\d{0,18}|-\\d{1,18})")) return null;
        String s = h.substring(6);
        int dash = s.indexOf('-');
        long first, last = size - 1;
        if (dash == 0) {
            long n = Long.parseLong(s.substring(1));
            if (n == 0) return new long[0];
            first = Math.max(0, size - n);
        } else {
            first = Long.parseLong(s.substring(0, dash));
            if (dash < s.length() - 1) {
                long end = Long.parseLong(s.substring(dash + 1));
                if (end < first) return null;
                last = Math.min(last, end);
            }
        }
        return first >= size ? new long[0] : new long[]{first, last};
    }

    private void zip(Request q, Response r, Store.Entry dir) throws IOException {
        String name = q.path.isEmpty() ? opt.title : dir.name;
        r.header("Content-Type", "application/zip")
                .header("Content-Disposition", "attachment; filename*=UTF-8''" + Names.encode(name + ".zip"));
        OutputStream out = r.begin(200, -1);
        if (q.method.equals("HEAD")) {
            out.close();
            return;
        }
        // Not try-with-resources: after a failure the stream must stay visibly cut off.
        ZipOutputStream z = new ZipOutputStream(out);
        z.setLevel(Deflater.BEST_SPEED);
        zipInto(z, dir, "", 0, new byte[64 * 1024]);
        z.close();
    }

    private void zipInto(ZipOutputStream z, Store.Entry dir, String prefix, int depth, byte[] buf) throws IOException {
        if (depth > 64) throw new IOException("too deep");
        for (Store.Entry e : list(dir)) {
            ZipEntry ze = new ZipEntry(prefix + e.name + (e.dir ? "/" : ""));
            if (e.modified > 0) ze.setTime(e.modified);
            z.putNextEntry(ze);
            if (!e.dir) {
                try (InputStream in = store.open(e, 0)) {
                    for (int n; (n = in.read(buf)) >= 0; ) z.write(buf, 0, n);
                }
            }
            z.closeEntry();
            if (e.dir) zipInto(z, e, prefix + e.name + "/", depth + 1, buf);
        }
    }

    // ---- changing

    private void upload(Request q, Response r) throws IOException {
        if (!opt.canUpload()) throw new HttpError(403, "Uploads are off");
        if (q.path.isEmpty() || q.slash) throw new HttpError(400, "Missing name");
        if (q.length < 0) throw new HttpError(411, "Length needed");
        String name = Names.checkNew(q.path.get(q.path.size() - 1), opt.hidden);
        Store.Entry dir = find(q.path.subList(0, q.path.size() - 1));
        if (!dir.dir) throw new HttpError(409, "Not a folder");
        long free = store.freeBytes();
        if (q.length > free - (100L << 20)) throw new HttpError(507, "Not enough space on the phone");

        Store.Entry f;
        synchronized (store) {
            f = store.createFile(dir, unused(dir, name));
        }
        boolean ok = false;
        try {
            try (OutputStream out = store.write(f)) {
                byte[] buf = new byte[64 * 1024];
                for (int n; (n = q.readBody(buf)) > 0; ) out.write(buf, 0, n);
            }
            ok = true;
        } finally {
            if (!ok) {
                try {
                    store.delete(f);
                } catch (IOException ignored) {
                    // the first failure is the one that matters
                }
            }
        }
        r.send(201, "text/plain; charset=utf-8", f.name + "\n");
    }

    /** Uploads never replace a file: "a.txt" becomes "a (1).txt". */
    private String unused(Store.Entry dir, String name) throws IOException {
        List<String> taken = new ArrayList<>();
        for (Store.Entry e : store.list(dir)) taken.add(e.name.toLowerCase(Locale.ROOT));
        int dot = name.lastIndexOf('.');
        String stem = dot > 0 ? name.substring(0, dot) : name, ext = dot > 0 ? name.substring(dot) : "";
        String n = name;
        for (int i = 1; taken.contains(n.toLowerCase(Locale.ROOT)); i++) n = stem + " (" + i + ")" + ext;
        return n;
    }

    private void delete(Request q, Response r) throws IOException {
        if (!opt.canModify()) throw new HttpError(403, "Changes are off");
        if (q.path.isEmpty()) throw new HttpError(403, "Can't delete the shared folder");
        store.delete(find(q.path));
        r.empty(204);
    }

    private void post(Request q, Response r) throws IOException {
        // A custom header can't be sent cross-site without permission we never give.
        if (q.header("x-shs") == null) throw new HttpError(403, "Missing X-SHS header");
        String op = q.query.get("op");
        if ("mkdir".equals(op)) {
            if (!opt.canUpload()) throw new HttpError(403, "Uploads are off");
            Store.Entry dir = find(q.path);
            if (!dir.dir) throw new HttpError(409, "Not a folder");
            String name = Names.checkNew(q.query.get("name"), opt.hidden);
            synchronized (store) {
                if (!unused(dir, name).equals(name)) throw new HttpError(409, "That name is taken");
                store.createDir(dir, name);
            }
            r.empty(201);
        } else if ("rename".equals(op)) {
            if (!opt.canModify()) throw new HttpError(403, "Changes are off");
            if (q.path.isEmpty()) throw new HttpError(403, "Can't rename the shared folder");
            Store.Entry e = find(q.path), dir = find(q.path.subList(0, q.path.size() - 1));
            String name = Names.checkNew(q.query.get("name"), opt.hidden);
            synchronized (store) {
                if (!name.equalsIgnoreCase(e.name) && !unused(dir, name).equals(name)) throw new HttpError(409, "That name is taken");
                store.rename(e, name);
            }
            r.empty(204);
        } else {
            throw new HttpError(400, "Unknown action");
        }
    }

    private static SimpleDateFormat httpDate() {
        SimpleDateFormat f = new SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss 'GMT'", Locale.US);
        f.setTimeZone(TimeZone.getTimeZone("UTC"));
        return f;
    }

    private static long parseDate(String s) {
        try {
            return httpDate().parse(s).getTime();
        } catch (ParseException e) {
            return -1;
        }
    }
}
